package id.pribadi.iphone15launcher;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Posts a lightweight, silent Android notification suggesting Mini PiP / Split Screen
 * whenever ANY website (in any browser) or ANY non-audio app starts playing video.
 * Zero screen-content reading, zero touch-exploration flags, zero foreground service.
 */
final class AutoPipSuggestionNotifier {

    static final String CHANNEL_ID = "auto_pip_suggestions";
    static final int NOTIFICATION_ID = 4107;

    static final String ACTION_SMART_PIP = BuildConfig.APPLICATION_ID + ".ACTION_SUGGEST_SMART_PIP";
    static final String ACTION_OPEN_PIP = BuildConfig.APPLICATION_ID + ".ACTION_SUGGEST_OPEN_PIP";
    static final String ACTION_SPLIT_SCREEN = BuildConfig.APPLICATION_ID + ".ACTION_SUGGEST_SPLIT_SCREEN";
    static final String ACTION_MUTE_PKG = BuildConfig.APPLICATION_ID + ".ACTION_SUGGEST_MUTE_PKG";
    static final String EXTRA_PKG = "extra_pkg";
    static final String EXTRA_MEDIA_URI = "extra_media_uri";

    private static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_NOTIFY_ENABLED = "auto_pip_notify_enabled";
    private static final String KEY_MUTED_PKGS = "auto_pip_muted_pkgs";

    private static final long SAME_ITEM_COOLDOWN_MS = 180_000L; // 3 minutes
    private static final long GLOBAL_COOLDOWN_MS = 25_000L;     // 25 seconds
    private static final long AUTO_EXPIRE_MS = 45_000L;         // auto-dismiss after 45s

    private static volatile String lastNotifiedKey = "";
    private static volatile long lastNotifiedSameAtMs = 0L;
    private static volatile long lastGlobalNotifyAtMs = 0L;
    private static volatile boolean notificationActive = false;

    private AutoPipSuggestionNotifier() {}

    static boolean isEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_NOTIFY_ENABLED, true);
    }

    static void setEnabled(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIFY_ENABLED, enabled)
                .apply();
        if (!enabled) {
            cancel(ctx);
        }
    }

    static boolean canPostNotifications(Context ctx) {
        try {
            NotificationManager nm =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && !nm.areNotificationsEnabled()) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static Set<String> getMutedPackages(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> stored = sp.getStringSet(KEY_MUTED_PKGS, null);
        return stored == null ? new HashSet<String>() : new HashSet<>(stored);
    }

    static int getMutedPackageCount(Context ctx) {
        return getMutedPackages(ctx).size();
    }

    static boolean isPackageMuted(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return false;
        return getMutedPackages(ctx).contains(pkg);
    }

    static void mutePackage(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return;
        Set<String> set = getMutedPackages(ctx);
        set.add(pkg);
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_MUTED_PKGS, set)
                .apply();
        cancel(ctx);
    }

    static void clearMutedPackages(Context ctx) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_MUTED_PKGS)
                .apply();
    }

    static void cancel(Context ctx) {
        if (!notificationActive) return;
        notificationActive = false;
        try {
            NotificationManager nm =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFICATION_ID);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Checks active MediaSessions across ALL browsers (all websites) and non-audio apps,
     * and posts a single silent suggestion notification when a video begins playing.
     */
    static void evaluateAndNotify(Context ctx, String foregroundPkg) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();

        if (!isEnabled(appCtx) || !canPostNotifications(appCtx)) {
            return;
        }
        if (QuickAssistAccessibilityService.isPipOverlayShowing()) {
            cancel(appCtx);
            return;
        }

        VideoPlaybackDetector.DetectedSession session =
                VideoPlaybackDetector.detectPlayingVideoSession(appCtx, foregroundPkg);
        if (session == null || TextUtils.isEmpty(session.packageName)) {
            // No active playing video anymore — dismiss stale suggestion quietly.
            cancel(appCtx);
            return;
        }
        if (isPackageMuted(appCtx, session.packageName)) {
            return;
        }

        String normTitle = TextUtils.isEmpty(session.title)
                ? ""
                : session.title.trim().toLowerCase(Locale.ROOT);
        String key = session.packageName + "|" + normTitle;
        long now = System.currentTimeMillis();

        if (key.equals(lastNotifiedKey) && (now - lastNotifiedSameAtMs) < SAME_ITEM_COOLDOWN_MS) {
            return;
        }
        if ((now - lastGlobalNotifyAtMs) < GLOBAL_COOLDOWN_MS) {
            return;
        }

        lastNotifiedKey = key;
        lastNotifiedSameAtMs = now;
        lastGlobalNotifyAtMs = now;

        postNotification(appCtx, session);
    }

    private static void postNotification(Context ctx, VideoPlaybackDetector.DetectedSession s) {
        try {
            NotificationManager nm =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            ensureChannel(nm);

            String appLabel = TextUtils.isEmpty(s.appName) ? "Browser" : s.appName;
            String title = "Video terdeteksi · " + appLabel;
            String body;
            if (!TextUtils.isEmpty(s.title)) {
                body = s.title + " — Ketuk \"PiP Otomatis\" untuk langsung mengecilkan video.";
            } else {
                body = "Video sedang diputar di " + appLabel + ". Ketuk \"PiP Otomatis\" tanpa perlu salin link.";
            }

            PendingIntent smartPi = QuickAssistAccessibilityService.isConnected()
                    ? makeSmartPipBroadcastPi(ctx, 1, s.packageName, s.mediaUri)
                    : makeActivityPi(ctx, 1);

            PendingIntent splitPi = makeBroadcastPi(ctx, 3, ACTION_SPLIT_SCREEN, s.packageName);
            PendingIntent mutePi = makeBroadcastPi(ctx, 4, ACTION_MUTE_PKG, s.packageName);

            Notification.Builder b = new Notification.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setContentIntent(smartPi)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(Notification.CATEGORY_RECOMMENDATION)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setTimeoutAfter(AUTO_EXPIRE_MS)
                    .addAction(new Notification.Action.Builder(
                            null, "PiP Otomatis", smartPi).build());
            if (QuickAssistAccessibilityService.isConnected()) {
                b.addAction(new Notification.Action.Builder(
                        null, "Layar Belah", splitPi).build());
            }
            b.addAction(new Notification.Action.Builder(
                    null, "Jangan Lagi", mutePi).build());

            nm.notify(NOTIFICATION_ID, b.build());
            notificationActive = true;
        } catch (SecurityException ignored) {
        } catch (Exception ignored) {
        }
    }

    private static void ensureChannel(NotificationManager nm) {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Saran Mini PiP Otomatis",
                NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Menyarankan mode Mini PiP atau Layar Belah saat video mulai diputar di situs web atau aplikasi.");
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(ch);
    }

    private static PendingIntent makeSmartPipBroadcastPi(
            Context ctx, int reqCode, String pkg, String mediaUri) {
        Intent i = new Intent(ctx, AutoPipActionReceiver.class);
        i.setAction(ACTION_SMART_PIP);
        if (!TextUtils.isEmpty(pkg)) {
            i.putExtra(EXTRA_PKG, pkg);
        }
        if (!TextUtils.isEmpty(mediaUri)) {
            i.putExtra(EXTRA_MEDIA_URI, mediaUri);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, reqCode, i, flags);
    }

    private static PendingIntent makeBroadcastPi(Context ctx, int reqCode, String action, String pkg) {
        Intent i = new Intent(ctx, AutoPipActionReceiver.class);
        i.setAction(action);
        if (!TextUtils.isEmpty(pkg)) {
            i.putExtra(EXTRA_PKG, pkg);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, reqCode, i, flags);
    }

    private static PendingIntent makeActivityPi(Context ctx, int reqCode) {
        Intent i = new Intent(ctx, MiniVideoPipActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(ctx, reqCode, i, flags);
    }
}
