package id.pribadi.iphone15launcher;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import com.google.firebase.ai.FirebaseAI;
import com.google.firebase.ai.GenerativeModel;
import com.google.firebase.ai.java.ChatFutures;
import com.google.firebase.ai.java.GenerativeModelFutures;
import com.google.firebase.ai.type.Content;
import com.google.firebase.ai.type.GenerateContentResponse;
import com.google.firebase.ai.type.GenerationConfig;
import com.google.firebase.ai.type.QuotaExceededException;
import com.google.firebase.ai.type.RequestTimeoutException;
import com.google.firebase.ai.type.ServerException;
import com.google.firebase.ai.type.ThinkingConfig;
import com.google.firebase.ai.type.ThinkingLevel;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Firebase AI Logic (Gemini API) client for Java.
 * Uses App Check attestation (no client-side API key) with lazy model initialization,
 * explicit ThinkingLevel config, streaming responses, and split-timeout transient failover
 * from gemini-4-hydrogen (LOW) to gemini-3.5-flash-lite (MINIMAL).
 */
public final class GeminiAiClient {

    private static final String TAG = "GeminiAiClient";
    private static final String PRIMARY_MODEL = "gemini-4-hydrogen";
    private static final String FALLBACK_MODEL = "gemini-3.5-flash-lite";
    private static final long PRIMARY_TIMEOUT_MS = 25_000L;
    private static final long FALLBACK_TIMEOUT_MS = 35_000L;

    private static final Pattern TRANSIENT_HTTP = Pattern.compile("\\b(?:429|503|504)\\b");
    private static final Pattern NON_TRANSIENT_HTTP = Pattern.compile("\\b(?:400|401|403)\\b");
    private static final String[] TRANSIENT_PHRASES = new String[]{
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
    };

    private static final String SYSTEM_PROMPT =
            "Anda adalah asisten AI pribadi yang ringan, ramah, dan membantu di dalam aplikasi "
                    + "iPhone 15 Launcher Pribadi (Android). Jawab dalam Bahasa Indonesia yang ringkas, jelas, dan akurat.";

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static GenerativeModelFutures primaryModel;
    private static GenerativeModelFutures fallbackModel;

    public interface StreamCallback {
        void onChunk(String accumulatedText);
        void onSuccess(String fullText);
        void onError(String message);
    }

    public static final class Cancellable {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private volatile Subscription activeSub;

        void attach(Subscription sub) {
            this.activeSub = sub;
            if (cancelled.get() && sub != null) {
                try { sub.cancel(); } catch (Exception ignored) {}
            }
        }

        public void cancel() {
            cancelled.set(true);
            Subscription s = activeSub;
            if (s != null) {
                try { s.cancel(); } catch (Exception ignored) {}
            }
        }

        public boolean isCancelled() {
            return cancelled.get();
        }
    }

    private GeminiAiClient() {}

    private static GenerativeModelFutures createModel(String modelName, ThinkingLevel level) {
        ThinkingConfig thinking = new ThinkingConfig.Builder()
                .setThinkingLevel(level)
                .build();
        GenerationConfig config = new GenerationConfig.Builder()
                .setThinkingConfig(thinking)
                .build();
        Content systemInstruction = new Content.Builder()
                .setRole("system")
                .addText(SYSTEM_PROMPT)
                .build();
        GenerativeModel model = FirebaseAI.getInstance().generativeModel(
                modelName,
                config,
                Collections.emptyList(),
                Collections.emptyList(),
                null,
                systemInstruction);
        return GenerativeModelFutures.from(model);
    }

    private static synchronized GenerativeModelFutures getPrimaryModel() {
        if (primaryModel == null) {
            // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400.
            primaryModel = createModel(PRIMARY_MODEL, ThinkingLevel.LOW);
        }
        return primaryModel;
    }

    private static synchronized GenerativeModelFutures getFallbackModel() {
        if (fallbackModel == null) {
            fallbackModel = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL);
        }
        return fallbackModel;
    }

    private static boolean isTransientFailure(Throwable t) {
        if (t == null) return false;
        if (t instanceof RequestTimeoutException || t instanceof QuotaExceededException) {
            return true;
        }
        if (t instanceof ServerException) {
            String msg = t.getMessage() == null ? "" : t.getMessage().toLowerCase(Locale.ROOT);
            if (msg.contains("app check") || NON_TRANSIENT_HTTP.matcher(msg).find()) {
                return false;
            }
            if (TRANSIENT_HTTP.matcher(msg).find()) return true;
            for (String p : TRANSIENT_PHRASES) {
                if (msg.contains(p)) return true;
            }
        }
        return false;
    }

    public static Cancellable generateSingleTurn(String promptText, StreamCallback callback) {
        return sendWithHistory(Collections.emptyList(), promptText, callback);
    }

    public static Cancellable sendWithHistory(
            List<Content> history,
            String userMessage,
            StreamCallback callback) {
        final Cancellable handle = new Cancellable();
        final String trimmed = userMessage == null ? "" : userMessage.trim();
        if (trimmed.isEmpty()) {
            mainHandler.post(new Runnable() {
                @Override public void run() { callback.onError("Masukkan pertanyaan terlebih dahulu."); }
            });
            return handle;
        }
        final List<Content> safeHistory = history == null
                ? Collections.emptyList()
                : new ArrayList<>(history);
        attemptStream(safeHistory, trimmed, false, handle, callback);
        return handle;
    }

    private static void attemptStream(
            final List<Content> history,
            final String userMessage,
            final boolean isFallback,
            final Cancellable handle,
            final StreamCallback callback) {
        if (handle.isCancelled()) return;

        final long timeoutMs = isFallback ? FALLBACK_TIMEOUT_MS : PRIMARY_TIMEOUT_MS;
        final String modelLabel = isFallback ? FALLBACK_MODEL : PRIMARY_MODEL;
        final AtomicBoolean finished = new AtomicBoolean(false);
        final StringBuilder accumulated = new StringBuilder();
        final Subscription[] subRef = new Subscription[1];

        final Runnable timeoutTask = new Runnable() {
            @Override
            public void run() {
                if (finished.compareAndSet(false, true)) {
                    Subscription s = subRef[0];
                    if (s != null) {
                        try { s.cancel(); } catch (Exception ignored) {}
                    }
                    if (!isFallback && !handle.isCancelled()) {
                        Log.w(TAG, "Primary model timed out after " + timeoutMs + "ms; falling back to " + FALLBACK_MODEL);
                        attemptStream(history, userMessage, true, handle, callback);
                    } else if (!handle.isCancelled()) {
                        Log.e(TAG, "Fallback model timed out after " + timeoutMs + "ms");
                        callback.onError("Permintaan Gemini kehabisan waktu (timeout). Silakan coba lagi.");
                    }
                }
            }
        };

        Publisher<GenerateContentResponse> publisher;
        try {
            if (com.google.firebase.FirebaseApp.getApps(
                    com.google.firebase.FirebaseApp.getInstance().getApplicationContext()).isEmpty()) {
                throw new IllegalStateException("Firebase belum terkonfigurasi.");
            }
            GenerativeModelFutures model = isFallback ? getFallbackModel() : getPrimaryModel();
            Content userContent = new Content.Builder()
                    .setRole("user")
                    .addText(userMessage)
                    .build();
            if (history.isEmpty()) {
                publisher = model.generateContentStream(userContent);
            } else {
                ChatFutures chat = model.startChat(history);
                publisher = chat.sendMessageStream(userContent);
            }
        } catch (IllegalStateException ise) {
            Log.w(TAG, "Firebase AI Logic unavailable on this build", ise);
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (!handle.isCancelled()) {
                        callback.onError("Fitur Gemini AI belum aktif di build ini karena google-services.json belum tersedia.");
                    }
                }
            });
            return;
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Gemini request on " + modelLabel, e);
            if (!isFallback && isTransientFailure(e) && !handle.isCancelled()) {
                attemptStream(history, userMessage, true, handle, callback);
                return;
            }
            final String msg = formatError(e);
            mainHandler.post(new Runnable() {
                @Override public void run() { if (!handle.isCancelled()) callback.onError(msg); }
            });
            return;
        }

        mainHandler.postDelayed(timeoutTask, timeoutMs);

        publisher.subscribe(new Subscriber<GenerateContentResponse>() {
            @Override
            public void onSubscribe(Subscription s) {
                subRef[0] = s;
                handle.attach(s);
                if (!handle.isCancelled() && !finished.get()) {
                    s.request(Long.MAX_VALUE);
                } else {
                    s.cancel();
                }
            }

            @Override
            public void onNext(GenerateContentResponse response) {
                if (handle.isCancelled() || finished.get()) return;
                String delta = response != null ? response.getText() : null;
                if (!TextUtils.isEmpty(delta)) {
                    accumulated.append(delta);
                    final String snap = accumulated.toString();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!handle.isCancelled() && !finished.get()) {
                                callback.onChunk(snap);
                            }
                        }
                    });
                }
            }

            @Override
            public void onError(Throwable t) {
                mainHandler.removeCallbacks(timeoutTask);
                if (!finished.compareAndSet(false, true)) return;
                if (handle.isCancelled()) return;

                if (!isFallback && isTransientFailure(t)) {
                    Log.w(TAG, "Primary model hit transient failure; falling back to " + FALLBACK_MODEL, t);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            attemptStream(history, userMessage, true, handle, callback);
                        }
                    });
                    return;
                }

                Log.e(TAG, "Gemini streaming failed on " + modelLabel, t);
                final String msg = formatError(t);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!handle.isCancelled()) callback.onError(msg);
                    }
                });
            }

            @Override
            public void onComplete() {
                mainHandler.removeCallbacks(timeoutTask);
                if (!finished.compareAndSet(false, true)) return;
                if (handle.isCancelled()) return;
                final String finalText = accumulated.toString().trim();
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (handle.isCancelled()) return;
                        if (finalText.isEmpty()) {
                            callback.onError("Model mengembalikan respons kosong.");
                        } else {
                            callback.onSuccess(finalText);
                        }
                    }
                });
            }
        });
    }

    private static String formatError(Throwable t) {
        if (t == null) return "Terjadi kesalahan saat menghubungi Gemini.";
        String msg = t.getLocalizedMessage();
        if (TextUtils.isEmpty(msg)) {
            msg = t.getMessage();
        }
        if (TextUtils.isEmpty(msg)) {
            return "Gagal menghubungi Gemini (" + t.getClass().getSimpleName() + ").";
        }
        return msg;
    }

    public static Content makeUserContent(String text) {
        return new Content.Builder().setRole("user").addText(text).build();
    }

    public static Content makeModelContent(String text) {
        return new Content.Builder().setRole("model").addText(text).build();
    }
}
