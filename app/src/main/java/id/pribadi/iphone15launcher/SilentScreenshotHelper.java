package id.pribadi.iphone15launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Display;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Silent background screenshot capture helper.
 * Uses AccessibilityService.takeScreenshot() on Android 11+ (API 30+) with zero
 * shutter sound, zero notifications, zero flash, and zero toasts.
 * Persists only non-sensitive capture counters and timestamps.
 */
public final class SilentScreenshotHelper {

    public static final String PREFS_NAME = "iphone15_launcher_prefs";
    public static final String KEY_GESTURE_3F_GLOBAL = "ss_gesture_3f_global";
    private static final String KEY_CAPTURE_COUNT = "ss_silent_count";
    private static final String KEY_LAST_TIME_MS = "ss_last_time_ms";
    private static final String KEY_LAST_STATUS = "ss_last_status";
    private static final String KEY_LAST_FILE = "ss_last_file";

    private static final long MIN_CAPTURE_INTERVAL_MS = 900L;
    private static final String RELATIVE_SCREENSHOT_DIR =
            Environment.DIRECTORY_PICTURES + "/Screenshots";

    public interface CaptureListener {
        void onCaptureFinished(boolean success, String statusMessage);
    }

    private final AccessibilityService service;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean capturing = new AtomicBoolean(false);
    private volatile long lastAttemptMs = 0L;

    public SilentScreenshotHelper(AccessibilityService service) {
        this.service = service;
        this.prefs = service.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isSilentApiSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
    }

    public static boolean isThreeFingerGlobalEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_GESTURE_3F_GLOBAL, false);
    }

    public static void setThreeFingerGlobalEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_GESTURE_3F_GLOBAL, enabled)
                .apply();
    }

    public static int getCaptureCount(Context context) {
        if (context == null) return 0;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CAPTURE_COUNT, 0);
    }

    public static long getLastCaptureTimeMs(Context context) {
        if (context == null) return 0L;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_TIME_MS, 0L);
    }

    public static String getLastStatus(Context context) {
        if (context == null) return "Siap mengambil tangkapan layar senyap.";
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_STATUS, "Siap mengambil tangkapan layar senyap.");
    }

    public static String getLastFileName(Context context) {
        if (context == null) return "";
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_FILE, "");
    }

    /**
     * Triggers a completely silent screenshot without sound, toast, or notification.
     *
     * @param hideOverlaysRunnable Optional UI callback run on main thread before capture.
     * @param restoreOverlaysRunnable Optional UI callback always run on main thread after capture.
     * @param listener Optional callback for UI status updates (never displays a toast/notification).
     */
    public void captureSilently(
            final Runnable hideOverlaysRunnable,
            final Runnable restoreOverlaysRunnable,
            final CaptureListener listener) {

        long now = System.currentTimeMillis();
        if (now - lastAttemptMs < MIN_CAPTURE_INTERVAL_MS || !capturing.compareAndSet(false, true)) {
            if (listener != null) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        listener.onCaptureFinished(false, "Tunggu sebentar sebelum tangkapan layar berikutnya.");
                    }
                });
            }
            return;
        }
        lastAttemptMs = now;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (hideOverlaysRunnable != null) {
                mainHandler.post(hideOverlaysRunnable);
            }
            // Wait briefly so the compositor drops our floating overlay before capture
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    executeApi30TakeScreenshot(restoreOverlaysRunnable, listener);
                }
            }, hideOverlaysRunnable != null ? 70L : 0L);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Legacy fallback (Android 9-10); uses system global screenshot action
            if (hideOverlaysRunnable != null) {
                mainHandler.post(hideOverlaysRunnable);
            }
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    boolean ok = false;
                    try {
                        ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);
                    } catch (Exception ignored) {
                    }
                    String msg = ok
                            ? "Fallback screenshot sistem dipanggil (Android < 11)."
                            : "Gagal memanggil screenshot sistem.";
                    recordStatus(ok, "", msg);
                    finishCapture(ok, msg, restoreOverlaysRunnable, listener);
                }
            }, hideOverlaysRunnable != null ? 70L : 0L);
        } else {
            String msg = "Screenshot aksesibilitas memerlukan Android 9+ (senyap penuh Android 11+).";
            recordStatus(false, "", msg);
            finishCapture(false, msg, restoreOverlaysRunnable, listener);
        }
    }

    private void executeApi30TakeScreenshot(
            final Runnable restoreOverlaysRunnable,
            final CaptureListener listener) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            finishCapture(false, "API tidak didukung.", restoreOverlaysRunnable, listener);
            return;
        }
        Api30ScreenshotRunner.run(this, restoreOverlaysRunnable, listener);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.R)
    private static final class Api30ScreenshotRunner {
        private Api30ScreenshotRunner() {}

        static void run(
                final SilentScreenshotHelper helper,
                final Runnable restoreOverlaysRunnable,
                final CaptureListener listener) {
            // Safety restore so overlays can never stay invisible if ROM drops callback
            final Runnable safetyRestore = new Runnable() {
                @Override
                public void run() {
                    if (restoreOverlaysRunnable != null) {
                        restoreOverlaysRunnable.run();
                    }
                }
            };
            helper.mainHandler.postDelayed(safetyRestore, 800L);

            try {
                helper.service.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        helper.ioExecutor,
                        new AccessibilityService.TakeScreenshotCallback() {
                            @Override
                            public void onSuccess(AccessibilityService.ScreenshotResult result) {
                                helper.mainHandler.removeCallbacks(safetyRestore);
                                // Restore overlays immediately once the frame has been captured
                                if (restoreOverlaysRunnable != null) {
                                    helper.mainHandler.post(restoreOverlaysRunnable);
                                }

                                Bitmap softwareBitmap = null;
                                HardwareBuffer buffer = null;
                                try {
                                    buffer = result.getHardwareBuffer();
                                    ColorSpace colorSpace = result.getColorSpace();
                                    if (buffer == null) {
                                        String msg = "Buffer gambar kosong dari sistem.";
                                        helper.recordStatus(false, "", msg);
                                        helper.finishCapture(false, msg, null, listener);
                                        return;
                                    }
                                    Bitmap wrapped = Bitmap.wrapHardwareBuffer(buffer, colorSpace);
                                    if (wrapped == null) {
                                        String msg = "Gagal membaca tampilan layar.";
                                        helper.recordStatus(false, "", msg);
                                        helper.finishCapture(false, msg, null, listener);
                                        return;
                                    }
                                    try {
                                        softwareBitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                                    } finally {
                                        wrapped.recycle();
                                    }
                                } catch (Exception e) {
                                    String msg = "Gagal mengonversi tangkapan layar.";
                                    helper.recordStatus(false, "", msg);
                                    helper.finishCapture(false, msg, null, listener);
                                    return;
                                } finally {
                                    if (buffer != null) {
                                        try {
                                            buffer.close();
                                        } catch (Exception ignored) {
                                        }
                                    }
                                }

                                if (softwareBitmap == null) {
                                    String msg = "Salinan bitmap gagal dibuat.";
                                    helper.recordStatus(false, "", msg);
                                    helper.finishCapture(false, msg, null, listener);
                                    return;
                                }

                                try {
                                    String fileName = helper.savePngToMediaStore(softwareBitmap);
                                    if (fileName != null) {
                                        String msg = "Tersimpan senyap di Pictures/Screenshots";
                                        helper.recordStatus(true, fileName, msg);
                                        helper.finishCapture(true, msg, null, listener);
                                    } else {
                                        String msg = "Gagal menyimpan gambar ke MediaStore.";
                                        helper.recordStatus(false, "", msg);
                                        helper.finishCapture(false, msg, null, listener);
                                    }
                                } finally {
                                    softwareBitmap.recycle();
                                }
                            }

                            @Override
                            public void onFailure(int errorCode) {
                                helper.mainHandler.removeCallbacks(safetyRestore);
                                String msg = helper.describeError(errorCode);
                                helper.recordStatus(false, "", msg);
                                helper.finishCapture(false, msg, restoreOverlaysRunnable, listener);
                            }
                        });
            } catch (Exception e) {
                helper.mainHandler.removeCallbacks(safetyRestore);
                String msg = "Layanan belum memiliki izin screenshot (aktifkan ulang Aksesibilitas).";
                helper.recordStatus(false, "", msg);
                helper.finishCapture(false, msg, restoreOverlaysRunnable, listener);
            }
        }
    }

    private String savePngToMediaStore(Bitmap bitmap) {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        String displayName = "Screenshot_" + stamp + ".png";

        ContentResolver resolver = service.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_SCREENSHOT_DIR);
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }

        Uri uri = null;
        try {
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return null;

            OutputStream out = null;
            try {
                out = resolver.openOutputStream(uri);
                if (out == null) {
                    resolver.delete(uri, null, null);
                    return null;
                }
                boolean compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                out.flush();
                if (!compressed) {
                    resolver.delete(uri, null, null);
                    return null;
                }
            } finally {
                if (out != null) {
                    try {
                        out.close();
                    } catch (Exception ignored) {
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
            }
            return displayName;
        } catch (Exception e) {
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            return null;
        }
    }

    private void recordStatus(boolean success, String fileName, String statusMessage) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putString(KEY_LAST_STATUS, statusMessage);
        if (success) {
            int nextCount = prefs.getInt(KEY_CAPTURE_COUNT, 0) + 1;
            ed.putInt(KEY_CAPTURE_COUNT, nextCount);
            ed.putLong(KEY_LAST_TIME_MS, System.currentTimeMillis());
            if (fileName != null && !fileName.isEmpty()) {
                ed.putString(KEY_LAST_FILE, fileName);
            }
        }
        ed.apply();
    }

    private void finishCapture(
            final boolean success,
            final String msg,
            final Runnable restoreOverlaysRunnable,
            final CaptureListener listener) {
        capturing.set(false);
        if (restoreOverlaysRunnable != null) {
            mainHandler.post(restoreOverlaysRunnable);
        }
        if (listener != null) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    listener.onCaptureFinished(success, msg);
                }
            });
        }
    }

    private String describeError(int errorCode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                return "Terlalu cepat; beri jeda singkat antar screenshot.";
            }
            if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR) {
                return "Error internal sistem saat mengambil screenshot.";
            }
            if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) {
                return "Akses screenshot belum aktif. Matikan lalu aktifkan ulang Aksesibilitas.";
            }
            if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY) {
                return "Layar tampilan tidak valid.";
            }
            if (errorCode == 5) { // ERROR_TAKE_SCREENSHOT_INVALID_WINDOW (API 34+)
                return "Jendela saat ini tidak dapat ditangkap.";
            }
            if (errorCode == 6) { // ERROR_TAKE_SCREENSHOT_SECURE_WINDOW (API 34+)
                return "Diblokir oleh aplikasi yang dilindungi (FLAG_SECURE).";
            }
        }
        return "Gagal mengambil screenshot (kode " + errorCode + ").";
    }

    public void shutdown() {
        mainHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdown();
    }
}
