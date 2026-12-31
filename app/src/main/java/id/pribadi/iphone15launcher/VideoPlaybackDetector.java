package id.pribadi.iphone15launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects real-time active video/media playback across installed apps using
 * MediaSessionManager (when Notification Access is granted) and the current
 * foreground package tracked by QuickAssistAccessibilityService.
 */
public final class VideoPlaybackDetector {

    private static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_AUTO_PIP_WATCH = "auto_pip_watch_enabled";

    private static final Set<String> KNOWN_BROWSER_KEYWORDS = new HashSet<>(Arrays.asList(
            "chrome", "brave", "firefox", "mozilla", "opera", "microsoft.emmx", "edge",
            "sbrowser", "samsung.android.app.sbrowser", "browser", "duckduckgo", "kiwi",
            "vivaldi", "yandex", "ucmobile", "uc.browser", "puffin", "aloha", "phoenix",
            "soul", "via", "mint", "maxthon", "jelly", "focus", "chromium", "webview",
            "heytap.browser", "coloros.browser", "oppo.browser", "mi.globalbrowser",
            "sec.android.app.sbrowser", "torproject"
    ));

    private static final Set<String> KNOWN_VIDEO_KEYWORDS = new HashSet<>(Arrays.asList(
            "youtube", "vlc", "mxtech", "netflix", "disney", "vidio", "twitch",
            "primevideo", "amazon.avod", "iqiyi", "wetv", "viu", "bilibili",
            "dailymotion", "tiktok", "musically", "instagram", "facebook",
            "twitter", "com.twitter", "x.android", "reddit", "vimeo", "rumble",
            "kick", "threads", "snapchat", "pinterest", "linkedin", "tumblr",
            "weibo", "crunchyroll", "peacock", "hulu", "tubi", "pluto",
            "paramount", "weverse", "viki", "loklok", "kodi", "mpv",
            "just.player", "nplayer", "bsplayer", "jellyfin", "plex", "emby",
            "gallery", "photos", "videoplayer", "video", "movie", "tv", "stream",
            "telegram", "whatsapp", "hbomax", "hotstar", "catchplay", "visionplus"
    ));

    private static final Set<String> KNOWN_AUDIO_ONLY_KEYWORDS = new HashSet<>(Arrays.asList(
            "spotify", "joox", "resso", "soundcloud", "deezer", "tidal",
            "apple.android.music", "music", "audio", "podcast", "radio", "voicerecorder",
            "recorder", "audiobook", "audible"
    ));

    private static final Set<String> cachedBrowserPackages = new HashSet<>();
    private static volatile long browserCacheTimeMs = 0L;
    private static final ConcurrentHashMap<String, String> appNameCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Boolean> videoPkgCache = new ConcurrentHashMap<>();
    private static volatile long videoCacheTimeMs = 0L;

    public static final class DetectedSession {
        public final String packageName;
        public final String appName;
        public final String title;
        public final boolean isPlaying;
        public final boolean isLikelyVideo;
        public final boolean fromMediaSession;
        public final Bitmap artwork;
        public final long positionMs;
        public final long durationMs;
        public final String mediaUri;

        public DetectedSession(
                String packageName,
                String appName,
                String title,
                boolean isPlaying,
                boolean isLikelyVideo,
                boolean fromMediaSession,
                Bitmap artwork,
                long positionMs,
                long durationMs) {
            this(packageName, appName, title, isPlaying, isLikelyVideo,
                    fromMediaSession, artwork, positionMs, durationMs, "");
        }

        public DetectedSession(
                String packageName,
                String appName,
                String title,
                boolean isPlaying,
                boolean isLikelyVideo,
                boolean fromMediaSession,
                Bitmap artwork,
                long positionMs,
                long durationMs,
                String mediaUri) {
            this.packageName = packageName;
            this.appName = appName;
            this.title = title;
            this.isPlaying = isPlaying;
            this.isLikelyVideo = isLikelyVideo;
            this.fromMediaSession = fromMediaSession;
            this.artwork = artwork;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.mediaUri = mediaUri != null ? mediaUri : "";
        }
    }

    private VideoPlaybackDetector() {}

    public static boolean isAutoPipWatchEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_PIP_WATCH, true);
    }

    public static void setAutoPipWatchEnabled(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_PIP_WATCH, enabled)
                .apply();
    }

    public static boolean hasNotificationAccess(Context ctx) {
        if (IosNotificationService.isConnected()) return true;
        try {
            String flat = Settings.Secure.getString(
                    ctx.getContentResolver(), "enabled_notification_listeners");
            if (TextUtils.isEmpty(flat)) return false;
            ComponentName cn = new ComponentName(ctx, IosNotificationService.class);
            return flat.contains(cn.flattenToString())
                    || flat.contains(cn.flattenToShortString());
        } catch (Exception e) {
            return false;
        }
    }

    public static String resolveAppName(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return "";
        String cached = appNameCache.get(pkg);
        if (cached != null) return cached;
        try {
            PackageManager pm = ctx.getPackageManager();
            String label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            if (!TextUtils.isEmpty(label)) {
                if (appNameCache.size() > 120) appNameCache.clear();
                appNameCache.put(pkg, label);
                return label;
            }
            return pkg;
        } catch (Exception e) {
            return pkg;
        }
    }

    public static boolean isAudioOnlyPackage(String pkg) {
        if (TextUtils.isEmpty(pkg)) return false;
        String lower = pkg.toLowerCase(Locale.ROOT);
        for (String kw : KNOWN_AUDIO_ONLY_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the package is a web browser (capable of playing videos on any website).
     * Combines known browser keywords with a cached HTTPS intent-handler lookup.
     */
    public static boolean isBrowserPackage(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg) || pkg.equals(ctx.getPackageName())) {
            return false;
        }
        String lower = pkg.toLowerCase(Locale.ROOT);
        for (String kw : KNOWN_BROWSER_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        long now = System.currentTimeMillis();
        synchronized (cachedBrowserPackages) {
            if (now - browserCacheTimeMs > 300_000L || cachedBrowserPackages.isEmpty()) {
                cachedBrowserPackages.clear();
                browserCacheTimeMs = now;
                try {
                    Intent browse = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
                    browse.addCategory(Intent.CATEGORY_BROWSABLE);
                    List<ResolveInfo> list = ctx.getPackageManager().queryIntentActivities(
                            browse, PackageManager.MATCH_DEFAULT_ONLY);
                    if (list != null) {
                        for (ResolveInfo ri : list) {
                            if (ri.activityInfo != null && !TextUtils.isEmpty(ri.activityInfo.packageName)) {
                                cachedBrowserPackages.add(ri.activityInfo.packageName);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            return cachedBrowserPackages.contains(pkg);
        }
    }

    public static boolean isLikelyVideoPackage(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg) || pkg.equals(ctx.getPackageName())) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - videoCacheTimeMs > 300_000L) {
            videoPkgCache.clear();
            videoCacheTimeMs = now;
        }
        Boolean cached = videoPkgCache.get(pkg);
        if (cached != null) {
            return cached;
        }
        boolean result = computeLikelyVideoPackage(ctx, pkg);
        if (videoPkgCache.size() > 150) videoPkgCache.clear();
        videoPkgCache.put(pkg, result);
        return result;
    }

    private static boolean computeLikelyVideoPackage(Context ctx, String pkg) {
        if (isBrowserPackage(ctx, pkg)) {
            return true;
        }
        String lower = pkg.toLowerCase(Locale.ROOT);
        for (String kw : KNOWN_VIDEO_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        if (isAudioOnlyPackage(pkg)) {
            return false;
        }
        // Fallback: check if package declares ability to view video/*
        try {
            Intent viewVideo = new Intent(Intent.ACTION_VIEW);
            viewVideo.setPackage(pkg);
            viewVideo.setDataAndType(Uri.parse("content://media/external/video/media"), "video/*");
            List<ResolveInfo> matches = ctx.getPackageManager().queryIntentActivities(viewVideo, 0);
            return matches != null && !matches.isEmpty();
        } catch (Exception ignored) {
            return false;
        }
    }

    public static List<MediaController> getActiveControllers(Context ctx) {
        List<MediaController> result = new ArrayList<>();
        try {
            MediaSessionManager msm =
                    (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return result;
            ComponentName listener = new ComponentName(ctx, IosNotificationService.class);
            List<MediaController> list = msm.getActiveSessions(listener);
            if (list != null) {
                result.addAll(list);
            }
        } catch (SecurityException ignored) {
            // Notification listener permission not yet enabled.
        } catch (Exception ignored) {
        }
        return result;
    }

    /**
     * Finds the best currently active video/media session.
     * Priority:
     * 1) Active playing video app from MediaSessionManager
     * 2) Active playing session in the current foreground app
     * 3) Paused video app session (only if nothing is actively playing)
     * 4) Foreground video-capable app tracked by AccessibilityService (fallback when
     *    Notification Access is not granted yet)
     */
    public static DetectedSession detectBestSession(Context ctx, String foregroundPkg) {
        List<MediaController> controllers = getActiveControllers(ctx);

        DetectedSession playingVideo = null;
        DetectedSession playingForeground = null;
        DetectedSession pausedVideo = null;
        DetectedSession playingAny = null;

        for (MediaController mc : controllers) {
            String pkg = mc.getPackageName();
            if (TextUtils.isEmpty(pkg) || pkg.equals(ctx.getPackageName())) continue;

            PlaybackState state = mc.getPlaybackState();
            int st = state != null ? state.getState() : PlaybackState.STATE_NONE;
            boolean playing = st == PlaybackState.STATE_PLAYING
                    || st == PlaybackState.STATE_BUFFERING
                    || st == PlaybackState.STATE_FAST_FORWARDING
                    || st == PlaybackState.STATE_REWINDING;
            boolean paused = st == PlaybackState.STATE_PAUSED;

            MediaMetadata meta = mc.getMetadata();
            String title = "";
            Bitmap artwork = null;
            long durationMs = 0L;
            if (meta != null) {
                CharSequence t = meta.getText(MediaMetadata.METADATA_KEY_TITLE);
                if (t == null) t = meta.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                if (t != null) title = t.toString();
                artwork = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (artwork == null) artwork = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (artwork == null) artwork = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                durationMs = Math.max(0L, meta.getLong(MediaMetadata.METADATA_KEY_DURATION));
            }
            long positionMs = state != null ? Math.max(0L, state.getPosition()) : 0L;

            boolean likelyVideo = isLikelyVideoPackage(ctx, pkg);
            String appName = resolveAppName(ctx, pkg);
            DetectedSession ds = new DetectedSession(
                    pkg, appName, title, playing, likelyVideo, true,
                    artwork, positionMs, durationMs);

            if (playing && likelyVideo && playingVideo == null) {
                playingVideo = ds;
            }
            if (playing && pkg.equals(foregroundPkg) && playingForeground == null) {
                playingForeground = ds;
            }
            if (playing && playingAny == null) {
                playingAny = ds;
            }
            if (paused && likelyVideo && pausedVideo == null) {
                pausedVideo = ds;
            }
        }

        if (playingVideo != null) return playingVideo;
        if (playingForeground != null) return playingForeground;
        if (pausedVideo != null) return pausedVideo;
        if (playingAny != null) return playingAny;

        // Fallback via AccessibilityService foreground app detection
        if (!TextUtils.isEmpty(foregroundPkg) && isLikelyVideoPackage(ctx, foregroundPkg)) {
            return new DetectedSession(
                    foregroundPkg,
                    resolveAppName(ctx, foregroundPkg),
                    "",
                    false,
                    true,
                    false,
                    null,
                    0L,
                    0L);
        }
        return null;
    }

    /**
     * Returns an actively playing MediaSession eligible for auto-PiP suggestion.
     * Works universally for ALL websites inside any browser and ANY non-audio-only app.
     * Never triggers on idle browser tabs or pure music/podcast players.
     */
    public static DetectedSession detectPlayingVideoSession(Context ctx, String foregroundPkg) {
        List<MediaController> controllers = getActiveControllers(ctx);
        DetectedSession playingBrowserOrVideo = null;
        DetectedSession playingForegroundNonAudio = null;
        DetectedSession playingAnyNonAudio = null;

        for (MediaController mc : controllers) {
            String pkg = mc.getPackageName();
            if (TextUtils.isEmpty(pkg) || pkg.equals(ctx.getPackageName())) continue;

            PlaybackState state = mc.getPlaybackState();
            int st = state != null ? state.getState() : PlaybackState.STATE_NONE;
            boolean playing = st == PlaybackState.STATE_PLAYING
                    || st == PlaybackState.STATE_FAST_FORWARDING
                    || st == PlaybackState.STATE_REWINDING;
            if (!playing) continue;

            boolean isBrowser = isBrowserPackage(ctx, pkg);
            boolean likelyVideo = isBrowser || isLikelyVideoPackage(ctx, pkg);
            boolean audioOnly = !isBrowser && isAudioOnlyPackage(pkg);
            if (audioOnly) continue;

            MediaMetadata meta = mc.getMetadata();
            String title = "";
            String mediaUri = "";
            long durationMs = 0L;
            if (meta != null) {
                CharSequence t = meta.getText(MediaMetadata.METADATA_KEY_TITLE);
                if (t == null) t = meta.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                if (t != null) title = t.toString();
                String rawUri = meta.getString(MediaMetadata.METADATA_KEY_MEDIA_URI);
                if (!TextUtils.isEmpty(rawUri)) {
                    mediaUri = rawUri.trim();
                }
                durationMs = Math.max(0L, meta.getLong(MediaMetadata.METADATA_KEY_DURATION));
            }
            long positionMs = state != null ? Math.max(0L, state.getPosition()) : 0L;
            DetectedSession ds = new DetectedSession(
                    pkg, resolveAppName(ctx, pkg), title, true, likelyVideo, true,
                    null, positionMs, durationMs, mediaUri);

            if (likelyVideo && playingBrowserOrVideo == null) {
                playingBrowserOrVideo = ds;
            }
            if (pkg.equals(foregroundPkg) && playingForegroundNonAudio == null) {
                playingForegroundNonAudio = ds;
            }
            if (playingAnyNonAudio == null) {
                playingAnyNonAudio = ds;
            }
        }

        if (playingBrowserOrVideo != null) return playingBrowserOrVideo;
        if (playingForegroundNonAudio != null) return playingForegroundNonAudio;
        return playingAnyNonAudio;
    }

    public static void resumePlaybackIfPaused(Context ctx, String targetPkg) {
        if (TextUtils.isEmpty(targetPkg)) return;
        for (MediaController mc : getActiveControllers(ctx)) {
            if (targetPkg.equals(mc.getPackageName())) {
                PlaybackState state = mc.getPlaybackState();
                int st = state != null ? state.getState() : PlaybackState.STATE_NONE;
                if (st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_STOPPED) {
                    try {
                        mc.getTransportControls().play();
                    } catch (Exception ignored) {
                    }
                }
                break;
            }
        }
    }

    public static boolean togglePlayPause(Context ctx, String targetPkg) {
        for (MediaController mc : getActiveControllers(ctx)) {
            if (TextUtils.isEmpty(targetPkg) || targetPkg.equals(mc.getPackageName())) {
                PlaybackState state = mc.getPlaybackState();
                int st = state != null ? state.getState() : PlaybackState.STATE_NONE;
                try {
                    if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                        mc.getTransportControls().pause();
                        return false;
                    } else {
                        mc.getTransportControls().play();
                        return true;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        return false;
    }

    public static void skipPrevious(Context ctx, String targetPkg) {
        for (MediaController mc : getActiveControllers(ctx)) {
            if (TextUtils.isEmpty(targetPkg) || targetPkg.equals(mc.getPackageName())) {
                try {
                    mc.getTransportControls().skipToPrevious();
                    return;
                } catch (Exception ignored) {
                }
            }
        }
        dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    public static void skipNext(Context ctx, String targetPkg) {
        for (MediaController mc : getActiveControllers(ctx)) {
            if (TextUtils.isEmpty(targetPkg) || targetPkg.equals(mc.getPackageName())) {
                try {
                    mc.getTransportControls().skipToNext();
                    return;
                } catch (Exception ignored) {
                }
            }
        }
        dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    private static void dispatchMediaKey(Context ctx, int keyCode) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            }
        } catch (Exception ignored) {
        }
    }
}
