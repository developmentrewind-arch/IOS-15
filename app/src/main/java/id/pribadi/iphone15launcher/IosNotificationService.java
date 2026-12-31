package id.pribadi.iphone15launcher;

import android.app.Notification;
import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class IosNotificationService extends NotificationListenerService {

    public static class NotifItem {
        public final String key;
        public final String packageName;
        public final String appName;
        public final String title;
        public final String text;
        public final long postTime;

        public NotifItem(String key, String packageName, String appName, String title, String text, long postTime) {
            this.key = key;
            this.packageName = packageName;
            this.appName = appName;
            this.title = title;
            this.text = text;
            this.postTime = postTime;
        }
    }

    public interface Listener {
        void onNotificationsUpdated();
    }

    private static final CopyOnWriteArrayList<NotifItem> activeItems = new CopyOnWriteArrayList<>();
    private static volatile Listener listener;
    private static volatile boolean connected = false;
    private static volatile IosNotificationService instance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<MediaController> watchedControllers = new ArrayList<>();
    private MediaSessionManager mediaSessionManager;
    private boolean sessionListenerRegistered = false;

    private final Runnable evaluatePipRunnable = new Runnable() {
        @Override
        public void run() {
            if (!connected) return;
            try {
                if (!AutoPipSuggestionNotifier.isEnabled(IosNotificationService.this)
                        || QuickAssistAccessibilityService.isPipOverlayShowing()) {
                    return;
                }
                String fg = QuickAssistAccessibilityService.getCurrentForegroundPackage();
                AutoPipSuggestionNotifier.evaluateAndNotify(IosNotificationService.this, fg);
            } catch (Exception ignored) {
            }
        }
    };

    private final Runnable refreshAllRunnable = new Runnable() {
        @Override
        public void run() {
            if (!connected) return;
            refreshAll();
        }
    };

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            schedulePipCheck(450L);
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            schedulePipCheck(600L);
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override
                public void onActiveSessionsChanged(List<MediaController> controllers) {
                    bindControllerCallbacks(controllers);
                    schedulePipCheck(500L);
                }
            };

    public static void setListener(Listener l) {
        listener = l;
    }

    public static boolean isConnected() {
        return connected;
    }

    public static List<NotifItem> getItems() {
        return new ArrayList<>(activeItems);
    }

    public static void clearAll() {
        try {
            if (instance != null) {
                instance.cancelAllNotifications();
            }
            activeItems.clear();
            if (listener != null) listener.onNotificationsUpdated();
        } catch (Exception ignored) {}
    }

    public static void requestPipReevaluation() {
        IosNotificationService svc = instance;
        if (svc != null && connected) {
            svc.schedulePipCheck(900L);
        }
    }

    @Override
    public void onListenerConnected() {
        instance = this;
        connected = true;
        registerMediaSessionWatcher();
        scheduleRefreshAll(150L);
        schedulePipCheck(1000L);
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        instance = null;
        mainHandler.removeCallbacksAndMessages(null);
        unregisterMediaSessionWatcher();
    }

    @Override
    public void onDestroy() {
        connected = false;
        if (instance == this) instance = null;
        mainHandler.removeCallbacksAndMessages(null);
        unregisterMediaSessionWatcher();
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (!connected) return;
        scheduleRefreshAll(350L);
        schedulePipCheck(650L);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (!connected) return;
        scheduleRefreshAll(350L);
        schedulePipCheck(750L);
    }

    private void scheduleRefreshAll(long delayMs) {
        mainHandler.removeCallbacks(refreshAllRunnable);
        mainHandler.postDelayed(refreshAllRunnable, delayMs);
    }

    private void schedulePipCheck(long delayMs) {
        mainHandler.removeCallbacks(evaluatePipRunnable);
        mainHandler.postDelayed(evaluatePipRunnable, delayMs);
    }

    private void registerMediaSessionWatcher() {
        try {
            mediaSessionManager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (mediaSessionManager == null) return;
            ComponentName cn = new ComponentName(this, IosNotificationService.class);
            if (!sessionListenerRegistered) {
                mediaSessionManager.addOnActiveSessionsChangedListener(sessionsListener, cn, mainHandler);
                sessionListenerRegistered = true;
            }
            bindControllerCallbacks(mediaSessionManager.getActiveSessions(cn));
        } catch (SecurityException ignored) {
        } catch (Exception ignored) {
        }
    }

    private void unregisterMediaSessionWatcher() {
        unbindControllerCallbacks();
        if (mediaSessionManager != null && sessionListenerRegistered) {
            try {
                mediaSessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Exception ignored) {
            }
            sessionListenerRegistered = false;
        }
    }

    private void bindControllerCallbacks(List<MediaController> controllers) {
        unbindControllerCallbacks();
        if (controllers == null) return;
        for (MediaController mc : controllers) {
            if (mc == null) continue;
            try {
                mc.registerCallback(controllerCallback, mainHandler);
                watchedControllers.add(mc);
            } catch (Exception ignored) {
            }
        }
    }

    private void unbindControllerCallbacks() {
        for (MediaController mc : watchedControllers) {
            try {
                mc.unregisterCallback(controllerCallback);
            } catch (Exception ignored) {
            }
        }
        watchedControllers.clear();
    }

    private String resolveAppName(String pkg) {
        return VideoPlaybackDetector.resolveAppName(this, pkg);
    }

    private void refreshAll() {
        if (listener == null) return;
        try {
            StatusBarNotification[] list = getActiveNotifications();
            activeItems.clear();
            if (list != null) {
                for (StatusBarNotification sbn : list) {
                    if (sbn.isOngoing()) continue;
                    Bundle extras = sbn.getNotification().extras;
                    CharSequence t = extras != null ? extras.getCharSequence(Notification.EXTRA_TITLE) : null;
                    CharSequence m = extras != null ? extras.getCharSequence(Notification.EXTRA_TEXT) : null;
                    String title = t != null ? t.toString() : "";
                    String text = m != null ? m.toString() : "";
                    if (title.isEmpty() && text.isEmpty()) continue;
                    activeItems.add(new NotifItem(
                            sbn.getKey(),
                            sbn.getPackageName(),
                            resolveAppName(sbn.getPackageName()),
                            title,
                            text,
                            sbn.getPostTime()
                    ));
                }
            }
            if (listener != null) {
                listener.onNotificationsUpdated();
            }
        } catch (Exception ignored) {
        }
    }
}
