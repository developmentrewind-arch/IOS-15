package id.pribadi.iphone15launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Handles 1-tap actions inside the auto-PiP suggestion notification without
 * requiring URL typing, Share menus, or triggering background activity errors.
 */
public class AutoPipActionReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (action == null) return;

        AutoPipSuggestionNotifier.cancel(context);

        if (AutoPipSuggestionNotifier.ACTION_SMART_PIP.equals(action)) {
            String pkg = intent.getStringExtra(AutoPipSuggestionNotifier.EXTRA_PKG);
            String mediaUri = intent.getStringExtra(AutoPipSuggestionNotifier.EXTRA_MEDIA_URI);
            SmartAutoPipEngine.launch(context, pkg, mediaUri, true);
        } else if (AutoPipSuggestionNotifier.ACTION_OPEN_PIP.equals(action)) {
            if (!QuickAssistAccessibilityService.showPipOverlayIfRunning()) {
                Toast.makeText(context,
                        "Aktifkan Layanan Aksesibilitas untuk menampilkan Kontrol Mini.",
                        Toast.LENGTH_SHORT).show();
            }
        } else if (AutoPipSuggestionNotifier.ACTION_SPLIT_SCREEN.equals(action)) {
            if (!QuickAssistAccessibilityService.triggerSplitScreenIfRunning()) {
                Toast.makeText(context,
                        "Layar Belah tidak tersedia untuk aplikasi ini.",
                        Toast.LENGTH_SHORT).show();
            }
        } else if (AutoPipSuggestionNotifier.ACTION_MUTE_PKG.equals(action)) {
            String pkg = intent.getStringExtra(AutoPipSuggestionNotifier.EXTRA_PKG);
            if (pkg != null && !pkg.isEmpty()) {
                AutoPipSuggestionNotifier.mutePackage(context, pkg);
                String name = VideoPlaybackDetector.resolveAppName(context, pkg);
                Toast.makeText(context,
                        "Saran PiP dimatikan untuk " + name + " (bisa direset di Hub).",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }
}
