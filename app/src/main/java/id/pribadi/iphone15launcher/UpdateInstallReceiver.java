package id.pribadi.iphone15launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

/**
 * Receives PackageInstaller session commit results for GitHub self-updates.
 * Launches the system confirmation dialog only when Android requires user confirmation,
 * and cleans up cached APK files after installation completes.
 */
public class UpdateInstallReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if (!GitHubAutoUpdater.isHubInForeground()) {
                GitHubAutoUpdater.handleDeferredUserAction(context);
                return;
            }
            Intent confirmIntent = getConfirmIntentCompat(intent);
            if (confirmIntent != null) {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirmIntent);
                } catch (Exception e) {
                    GitHubAutoUpdater.handleDeferredUserAction(context);
                }
            } else {
                GitHubAutoUpdater.handleDeferredUserAction(context);
            }
            return;
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            GitHubAutoUpdater.handleInstallResult(
                    context, true, "Pembaruan berhasil dipasang.");
            Toast.makeText(context, "Aplikasi berhasil diperbarui.", Toast.LENGTH_SHORT).show();
            return;
        }

        String readable;
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                readable = "Pemasangan dibatalkan.";
                break;
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                readable = "Pemasangan diblokir oleh sistem.";
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                readable = "Tanda tangan APK berbeda dengan versi lama. Hapus aplikasi lama sekali lalu pasang APK rilis terbaru agar update berikutnya otomatis cocok.";
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                readable = "APK tidak kompatibel dengan perangkat ini.";
                break;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                readable = "File APK pembaruan rusak atau tidak valid.";
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                readable = "Ruang penyimpanan tidak cukup untuk memasang update.";
                break;
            default:
                readable = (msg != null && !msg.isEmpty())
                        ? "Gagal memasang update: " + msg
                        : "Gagal memasang update.";
                break;
        }
        GitHubAutoUpdater.handleInstallResult(context, false, readable);
    }

    private Intent getConfirmIntentCompat(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            }
            return getLegacyConfirmIntent(intent);
        } catch (Exception ignored) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private Intent getLegacyConfirmIntent(Intent intent) {
        return intent.getParcelableExtra(Intent.EXTRA_INTENT);
    }
}
