package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;
import java.util.Locale;

/**
 * Zero-input Smart Auto-PiP orchestrator.
 * Automatically picks the smartest real-video mini-window strategy without
 * asking the user to copy/paste URLs or navigate a Share menu:
 *  1) If active MediaMetadata exposes a direct playable video URI (http/https),
 *     open it directly inside RealVideoPipActivity with auto-enter PiP.
 *  2) Otherwise, trigger Android's native Picture-in-Picture (real moving video)
 *     for the currently active video/browser app via Accessibility GLOBAL_ACTION_HOME.
 *  3) If the app refuses native PiP (e.g. inline non-fullscreen web video), guide
 *     the user concisely to use fullscreen or 1-tap Layar Belah.
 */
final class SmartAutoPipEngine {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private SmartAutoPipEngine() {}

    static boolean isDirectPlayableUrl(String uri) {
        if (TextUtils.isEmpty(uri)) return false;
        String lower = uri.trim().toLowerCase(Locale.ROOT);
        if (!(lower.startsWith("https://") || lower.startsWith("http://"))) {
            return false;
        }
        int q = lower.indexOf('?');
        String path = q >= 0 ? lower.substring(0, q) : lower;
        return path.endsWith(".mp4")
                || path.endsWith(".m3u8")
                || path.endsWith(".webm")
                || path.endsWith(".mov")
                || path.endsWith(".mkv")
                || path.endsWith(".3gp");
    }

    /**
     * One-tap smart PiP launch called from notification actions, FloatingPipOverlay,
     * Hub, or MiniVideoPipActivity. Never forces URL typing or Share sheets.
     */
    static void launch(final Context ctx, String hintPkg, String hintMediaUri, boolean fromNotification) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        AutoPipSuggestionNotifier.cancel(appCtx);

        // Refresh latest session if caller didn't supply package or media URI
        String fgPkg = QuickAssistAccessibilityService.getCurrentForegroundPackage();
        VideoPlaybackDetector.DetectedSession live =
                VideoPlaybackDetector.detectPlayingVideoSession(appCtx, fgPkg);

        final String pkg = !TextUtils.isEmpty(hintPkg)
                ? hintPkg
                : (live != null ? live.packageName : fgPkg);
        final String mediaUri = !TextUtils.isEmpty(hintMediaUri)
                ? hintMediaUri
                : (live != null ? live.mediaUri : "");

        // Strategy 1: Active session already exposes a direct video stream URL -> auto-open RealVideoPipActivity in PiP!
        if (isDirectPlayableUrl(mediaUri)) {
            try {
                Intent i = new Intent(appCtx, RealVideoPipActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                i.putExtra(RealVideoPipActivity.EXTRA_URL, mediaUri);
                i.putExtra(RealVideoPipActivity.EXTRA_AUTO_ENTER_PIP, true);
                appCtx.startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }

        // Strategy 2: Trigger real Android Native PiP via AccessibilityService
        if (!QuickAssistAccessibilityService.isConnected()) {
            try {
                Intent i = new Intent(appCtx, MiniVideoPipActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                appCtx.startActivity(i);
            } catch (Exception ignored) {
            }
            Toast.makeText(appCtx,
                    "Aktifkan Aksesibilitas agar PiP Otomatis bisa mengecilkan video langsung.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        long delayMs = fromNotification ? 380L : 80L;
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (TextUtils.isEmpty(pkg)) {
                    Toast.makeText(appCtx,
                            "Putar video terlebih dahulu, lalu ketuk PiP Otomatis.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = QuickAssistAccessibilityService.triggerNativePipSmart(pkg);
                if (!ok) {
                    boolean splitOk = QuickAssistAccessibilityService.triggerSplitScreenIfRunning();
                    if (!splitOk) {
                        Toast.makeText(appCtx,
                                "Video belum mendukung PiP langsung. Putar layar penuh atau gunakan Layar Belah.",
                                Toast.LENGTH_LONG).show();
                    }
                }
            }
        }, delayMs);
    }
}
