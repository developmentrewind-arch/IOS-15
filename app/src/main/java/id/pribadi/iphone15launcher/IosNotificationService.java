package id.pribadi.iphone15launcher;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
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

    @Override
    public void onListenerConnected() {
        instance = this;
        connected = true;
        refreshAll();
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        instance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refreshAll();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        refreshAll();
    }

    private String resolveAppName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private void refreshAll() {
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
