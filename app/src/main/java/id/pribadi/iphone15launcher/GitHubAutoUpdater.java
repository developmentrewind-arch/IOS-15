package id.pribadi.iphone15launcher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Self-contained GitHub Releases auto-updater using Android's native PackageInstaller.
 * Checks https://api.github.com/repos/developmentrewind-arch/IOS-15/releases/latest,
 * verifies downloaded APK integrity (trusted HTTPS host, size, ZIP header, SHA-256 if
 * provided, and matching package name), and installs directly without opening a browser.
 */
final class GitHubAutoUpdater {

    static final String REPO_OWNER = "developmentrewind-arch";
    static final String REPO_NAME = "IOS-15";
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";

    static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_AUTO_ENABLED = "upd_auto_enabled";
    private static final String KEY_WIFI_ONLY = "upd_wifi_only";
    private static final String KEY_LAST_CHECK_MS = "upd_last_check_ms";
    private static final String KEY_LATEST_TAG = "upd_latest_tag";
    private static final String KEY_LATEST_TITLE = "upd_latest_title";
    private static final String KEY_LATEST_NOTES = "upd_latest_notes";
    private static final String KEY_LATEST_URL = "upd_latest_url";
    private static final String KEY_LATEST_NAME = "upd_latest_name";
    private static final String KEY_LATEST_SIZE = "upd_latest_size";
    private static final String KEY_LATEST_SHA256 = "upd_latest_sha256";
    private static final String KEY_READY_APK_PATH = "upd_ready_apk_path";
    private static final String KEY_READY_APK_TAG = "upd_ready_apk_tag";
    private static final String KEY_LAST_STATUS = "upd_last_status";
    private static final String KEY_SIG_STATUS = "upd_sig_status";
    private static final String KEY_REMOTE_SHA1 = "upd_remote_sha1";

    private static final long AUTO_CHECK_THROTTLE_MS = 30L * 60L * 1000L; // 30 minutes
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 25000;
    private static final int MAX_REDIRECTS = 5;
    private static final long MIN_APK_BYTES = 100L * 1024L;

    enum State {
        IDLE,
        CHECKING,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        DOWNLOADING,
        READY_TO_INSTALL,
        INSTALLING,
        NEEDS_PERMISSION,
        ERROR
    }

    enum SignatureStatus {
        UNKNOWN,
        MATCH,
        MISMATCH
    }

    static final class ReleaseInfo {
        final String tagName;
        final String title;
        final String notes;
        final String apkUrl;
        final String apkName;
        final long expectedSize;
        final String expectedSha256;

        ReleaseInfo(String tagName, String title, String notes, String apkUrl,
                    String apkName, long expectedSize, String expectedSha256) {
            this.tagName = tagName;
            this.title = title;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.apkName = apkName;
            this.expectedSize = expectedSize;
            this.expectedSha256 = expectedSha256;
        }
    }

    static final class Snapshot {
        final State state;
        final String statusMessage;
        final int progressPct;
        final String latestTag;
        final String latestNotes;
        final boolean hasReadyApk;
        final SignatureStatus signatureStatus;
        final String installedSha1;
        final String remoteApkSha1;

        Snapshot(State state, String statusMessage, int progressPct,
                 String latestTag, String latestNotes, boolean hasReadyApk,
                 SignatureStatus signatureStatus, String installedSha1, String remoteApkSha1) {
            this.state = state;
            this.statusMessage = statusMessage;
            this.progressPct = progressPct;
            this.latestTag = latestTag;
            this.latestNotes = latestNotes;
            this.hasReadyApk = hasReadyApk;
            this.signatureStatus = signatureStatus;
            this.installedSha1 = installedSha1;
            this.remoteApkSha1 = remoteApkSha1;
        }
    }

    interface Listener {
        void onUpdateStateChanged(Snapshot snapshot);
    }

    interface JobDoneCallback {
        void onDone();
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private static final AtomicBoolean busy = new AtomicBoolean(false);

    private static volatile State currentState = State.IDLE;
    private static volatile String currentMessage = "";
    private static volatile int currentProgress = 0;
    private static volatile boolean hubInForeground = false;

    private GitHubAutoUpdater() {}

    static void setHubInForeground(boolean inForeground) {
        hubInForeground = inForeground;
    }

    static boolean isHubInForeground() {
        return hubInForeground;
    }

    static void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    static void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static boolean isAutoUpdateEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_ENABLED, true);
    }

    static void setAutoUpdateEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_ENABLED, enabled).apply();
        if (enabled) {
            UpdateCheckJobService.schedule(ctx);
        } else {
            UpdateCheckJobService.cancel(ctx);
        }
    }

    static boolean isWifiOnly(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WIFI_ONLY, true);
    }

    static void setWifiOnly(Context ctx, boolean wifiOnly) {
        prefs(ctx).edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply();
        if (isAutoUpdateEnabled(ctx)) {
            UpdateCheckJobService.schedule(ctx);
        }
    }

    static long getLastCheckMs(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_CHECK_MS, 0L);
    }

    static String getInstalledVersionName(Context ctx) {
        try {
            PackageInfo pi = getPackageInfoCompat(ctx);
            return pi != null && pi.versionName != null ? pi.versionName : "1.0";
        } catch (Exception ignored) {
            return "1.0";
        }
    }

    static long getInstalledVersionCode(Context ctx) {
        try {
            PackageInfo pi = getPackageInfoCompat(ctx);
            if (pi == null) return 1L;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return pi.getLongVersionCode();
            }
            return readLegacyVersionCode(pi);
        } catch (Exception ignored) {
            return 1L;
        }
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getPackageInfoCompat(Context ctx) throws PackageManager.NameNotFoundException {
        return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
    }

    @SuppressWarnings("deprecation")
    private static long readLegacyVersionCode(PackageInfo pi) {
        return pi.versionCode;
    }

    static boolean canInstallPackages(Context ctx) {
        try {
            return ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Exception ignored) {
            return false;
        }
    }

    static Intent createInstallPermissionIntent(Context ctx) {
        return new Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + ctx.getPackageName()));
    }

    static Snapshot getSnapshot(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        String latestTag = sp.getString(KEY_LATEST_TAG, "");
        String latestNotes = sp.getString(KEY_LATEST_NOTES, "");
        String readyPath = sp.getString(KEY_READY_APK_PATH, "");
        String readyTag = sp.getString(KEY_READY_APK_TAG, "");
        boolean hasReady = !TextUtils.isEmpty(readyPath)
                && !TextUtils.isEmpty(readyTag)
                && new File(readyPath).isFile()
                && isRemoteTagNewer(ctx, readyTag);

        State st = currentState;
        String msg = currentMessage;
        if (st == State.IDLE) {
            if (hasReady) {
                st = canInstallPackages(ctx) ? State.READY_TO_INSTALL : State.NEEDS_PERMISSION;
                msg = canInstallPackages(ctx)
                        ? "Update " + readyTag + " sudah diunduh & siap dipasang."
                        : "Update " + readyTag + " siap. Izinkan pemasangan aplikasi terlebih dahulu.";
            } else if (!TextUtils.isEmpty(latestTag) && isRemoteTagNewer(ctx, latestTag)) {
                st = State.UPDATE_AVAILABLE;
                msg = "Versi baru " + latestTag + " tersedia di GitHub Releases.";
            } else {
                String saved = sp.getString(KEY_LAST_STATUS, "");
                msg = TextUtils.isEmpty(saved) ? "Siap mengecek release terbaru dari GitHub." : saved;
            }
        }
        SignatureStatus sigStatus = parseSignatureStatus(sp.getString(KEY_SIG_STATUS, ""));
        String installedSha1 = getInstalledSigningSha1(ctx);
        String remoteSha1 = sp.getString(KEY_REMOTE_SHA1, "");
        return new Snapshot(st, msg, currentProgress, latestTag, latestNotes, hasReady,
                sigStatus, installedSha1, remoteSha1);
    }

    private static SignatureStatus parseSignatureStatus(String raw) {
        if ("MATCH".equals(raw)) return SignatureStatus.MATCH;
        if ("MISMATCH".equals(raw)) return SignatureStatus.MISMATCH;
        return SignatureStatus.UNKNOWN;
    }

    static String getInstalledSigningSha1(Context ctx) {
        try {
            PackageInfo pi = getInstalledSigningPackageInfo(ctx);
            return extractPrimarySha1(pi);
        } catch (Exception ignored) {
            return "";
        }
    }

    static String getArchiveSigningSha1(Context ctx, String apkPath) {
        if (TextUtils.isEmpty(apkPath)) return "";
        try {
            PackageInfo pi = getArchiveSigningPackageInfo(ctx, apkPath);
            return extractPrimarySha1(pi);
        } catch (Exception ignored) {
            return "";
        }
    }

    static SignatureStatus verifyApkSignature(Context ctx, File apkFile) {
        if (ctx == null || apkFile == null || !apkFile.isFile()) {
            return SignatureStatus.UNKNOWN;
        }
        try {
            PackageInfo installed = getInstalledSigningPackageInfo(ctx);
            PackageInfo archive = getArchiveSigningPackageInfo(ctx, apkFile.getAbsolutePath());
            String installedSha1 = extractPrimarySha1(installed);
            String remoteSha1 = extractPrimarySha1(archive);
            if (TextUtils.isEmpty(installedSha1) || TextUtils.isEmpty(remoteSha1)) {
                saveSignatureDiagnostics(ctx, SignatureStatus.UNKNOWN, remoteSha1);
                return SignatureStatus.UNKNOWN;
            }
            boolean match = hasMatchingSigner(installed, archive);
            SignatureStatus result = match ? SignatureStatus.MATCH : SignatureStatus.MISMATCH;
            saveSignatureDiagnostics(ctx, result, remoteSha1);
            return result;
        } catch (Exception ignored) {
            return SignatureStatus.UNKNOWN;
        }
    }

    static String getDiagnosticSummary(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        String ver = "v" + getInstalledVersionName(ctx) + " (Build " + getInstalledVersionCode(ctx) + ")";
        String installed = getInstalledSigningSha1(ctx);
        String remote = sp.getString(KEY_REMOTE_SHA1, "");
        String tag = sp.getString(KEY_LATEST_TAG, "");
        StringBuilder sb = new StringBuilder();
        sb.append("Paket: ").append(ctx.getPackageName()).append('\n');
        sb.append("Terpasang: ").append(ver).append('\n');
        sb.append("SHA-1 Terpasang: ").append(TextUtils.isEmpty(installed) ? "-" : installed);
        if (!TextUtils.isEmpty(remote)) {
            sb.append('\n');
            sb.append("SHA-1 Rilis");
            if (!TextUtils.isEmpty(tag)) sb.append(" (").append(tag).append(")");
            sb.append(": ").append(remote);
        }
        return sb.toString();
    }

    private static void saveSignatureDiagnostics(Context ctx, SignatureStatus status, String remoteSha1) {
        prefs(ctx).edit()
                .putString(KEY_SIG_STATUS, status.name())
                .putString(KEY_REMOTE_SHA1, remoteSha1 == null ? "" : remoteSha1)
                .apply();
    }

    private static void clearSignatureDiagnostics(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_SIG_STATUS)
                .remove(KEY_REMOTE_SHA1)
                .apply();
    }

    private static PackageInfo getInstalledSigningPackageInfo(Context ctx)
            throws PackageManager.NameNotFoundException {
        PackageManager pm = ctx.getPackageManager();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        }
        return getLegacyInstalledSigningInfo(pm, ctx.getPackageName());
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getLegacyInstalledSigningInfo(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        return pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
    }

    private static PackageInfo getArchiveSigningPackageInfo(Context ctx, String apkPath) {
        PackageManager pm = ctx.getPackageManager();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES);
        }
        return getLegacyArchiveSigningInfo(pm, apkPath);
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getLegacyArchiveSigningInfo(PackageManager pm, String apkPath) {
        return pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES);
    }

    private static Signature[] getSigningCertificatesCompat(PackageInfo pi) {
        if (pi == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SigningInfo si = pi.signingInfo;
            if (si == null) return null;
            return si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
        }
        return getLegacySignatures(pi);
    }

    @SuppressWarnings("deprecation")
    private static Signature[] getLegacySignatures(PackageInfo pi) {
        return pi.signatures;
    }

    private static boolean hasMatchingSigner(PackageInfo installed, PackageInfo archive) {
        Signature[] instSigs = getSigningCertificatesCompat(installed);
        Signature[] archSigs = getSigningCertificatesCompat(archive);
        if (instSigs == null || instSigs.length == 0 || archSigs == null || archSigs.length == 0) {
            return false;
        }
        for (Signature a : archSigs) {
            if (a == null) continue;
            String aSha = computeSha1Colon(a.toByteArray());
            if (TextUtils.isEmpty(aSha)) continue;
            for (Signature i : instSigs) {
                if (i == null) continue;
                if (aSha.equalsIgnoreCase(computeSha1Colon(i.toByteArray()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String extractPrimarySha1(PackageInfo pi) {
        Signature[] sigs = getSigningCertificatesCompat(pi);
        if (sigs == null || sigs.length == 0 || sigs[0] == null) return "";
        return computeSha1Colon(sigs[0].toByteArray());
    }

    private static String computeSha1Colon(byte[] certBytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(certBytes);
            StringBuilder sb = new StringBuilder(digest.length * 3);
            for (int i = 0; i < digest.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format(Locale.US, "%02X", digest[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void emit(final Context ctx, State state, String message, int progressPct) {
        currentState = state;
        currentMessage = message;
        currentProgress = progressPct;
        if (state == State.UP_TO_DATE || state == State.UPDATE_AVAILABLE
                || state == State.READY_TO_INSTALL || state == State.ERROR
                || state == State.NEEDS_PERMISSION) {
            prefs(ctx).edit().putString(KEY_LAST_STATUS, message).apply();
        }
        final Snapshot snap = getSnapshot(ctx);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    try {
                        l.onUpdateStateChanged(snap);
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    static void checkAutomaticallyIfDue(Context ctx) {
        if (!isAutoUpdateEnabled(ctx)) return;
        long now = System.currentTimeMillis();
        long last = getLastCheckMs(ctx);
        if (now - last < AUTO_CHECK_THROTTLE_MS) return;
        if (!hasNetwork(ctx)) return;
        boolean onWifi = isWifiConnected(ctx);
        boolean autoDownload = !isWifiOnly(ctx) || onWifi;
        checkAndUpdate(ctx, false, autoDownload, false, null);
    }

    static void checkAndUpdate(
            Context ctx,
            final boolean userInitiated,
            final boolean downloadIfNewer,
            final boolean installWhenReady,
            final JobDoneCallback jobDone) {
        final Context appCtx = ctx.getApplicationContext();
        if (!busy.compareAndSet(false, true)) {
            if (jobDone != null) jobDone.onDone();
            return;
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!hasNetwork(appCtx)) {
                        if (userInitiated) {
                            emit(appCtx, State.ERROR, "Tidak ada koneksi internet untuk mengecek update.", 0);
                        }
                        return;
                    }

                    emit(appCtx, State.CHECKING, "Mengecek release terbaru di GitHub...", 0);
                    ReleaseInfo info = fetchLatestRelease();
                    prefs(appCtx).edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply();

                    if (info == null || TextUtils.isEmpty(info.tagName)) {
                        emit(appCtx, State.ERROR, "Gagal membaca informasi release GitHub.", 0);
                        return;
                    }

                    if (!isRemoteTagNewer(appCtx, info.tagName)) {
                        clearCachedApk(appCtx);
                        clearSignatureDiagnostics(appCtx);
                        prefs(appCtx).edit()
                                .putString(KEY_LATEST_TAG, info.tagName)
                                .putString(KEY_LATEST_TITLE, info.title)
                                .putString(KEY_LATEST_NOTES, info.notes)
                                .apply();
                        emit(appCtx, State.UP_TO_DATE,
                                "Aplikasi sudah versi terbaru (v" + getInstalledVersionName(appCtx) + ").", 100);
                        return;
                    }

                    saveReleaseMeta(appCtx, info);
                    if (TextUtils.isEmpty(info.apkUrl) || !isTrustedGithubHttpsUrl(info.apkUrl)) {
                        emit(appCtx, State.ERROR,
                                "Release " + info.tagName + " tidak memiliki file APK HTTPS yang valid.", 0);
                        return;
                    }

                    // Reuse already downloaded verified APK for this exact release tag
                    File ready = getExistingReadyApk(appCtx, info.tagName);
                    if (ready == null && downloadIfNewer) {
                        ready = downloadAndVerifyApk(appCtx, info);
                        if (ready == null) {
                            return; // Error state already emitted
                        }
                    }

                    if (ready != null) {
                        if (installWhenReady) {
                            installVerifiedApk(appCtx, ready, info.tagName);
                        } else if (canInstallPackages(appCtx)) {
                            emit(appCtx, State.READY_TO_INSTALL,
                                    "Update " + info.tagName + " siap dipasang.", 100);
                        } else {
                            emit(appCtx, State.NEEDS_PERMISSION,
                                    "Update " + info.tagName + " sudah diunduh. Izinkan pemasangan aplikasi.", 100);
                        }
                    } else {
                        emit(appCtx, State.UPDATE_AVAILABLE,
                                "Versi baru " + info.tagName + " tersedia.", 0);
                    }
                } catch (Exception e) {
                    String errMsg = e.getMessage();
                    if (TextUtils.isEmpty(errMsg)) {
                        errMsg = "Gagal mengecek pembaruan GitHub.";
                    }
                    emit(appCtx, State.ERROR, errMsg, 0);
                } finally {
                    busy.set(false);
                    if (jobDone != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                jobDone.onDone();
                            }
                        });
                    }
                }
            }
        });
    }

    static void downloadAndInstallSavedUpdate(Context ctx) {
        final Context appCtx = ctx.getApplicationContext();
        SharedPreferences sp = prefs(appCtx);
        String readyPath = sp.getString(KEY_READY_APK_PATH, "");
        String readyTag = sp.getString(KEY_READY_APK_TAG, "");
        if (!TextUtils.isEmpty(readyPath) && !TextUtils.isEmpty(readyTag)
                && new File(readyPath).isFile() && isRemoteTagNewer(appCtx, readyTag)) {
            if (!canInstallPackages(appCtx)) {
                emit(appCtx, State.NEEDS_PERMISSION,
                        "Izinkan pemasangan aplikasi agar update " + readyTag + " dapat dipasang.", 100);
                return;
            }
            if (!busy.compareAndSet(false, true)) return;
            final File apkFile = new File(readyPath);
            final String tag = readyTag;
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        installVerifiedApk(appCtx, apkFile, tag);
                    } finally {
                        busy.set(false);
                    }
                }
            });
            return;
        }
        // Otherwise check latest, download, and install right away
        checkAndUpdate(appCtx, true, true, true, null);
    }

    static void handleInstallResult(Context ctx, boolean success, String message) {
        Context appCtx = ctx.getApplicationContext();
        if (success) {
            clearCachedApk(appCtx);
            clearSignatureDiagnostics(appCtx);
            emit(appCtx, State.UP_TO_DATE, message, 100);
        } else {
            emit(appCtx, State.ERROR, message, 0);
        }
    }

    static void handleDeferredUserAction(Context ctx) {
        Context appCtx = ctx.getApplicationContext();
        String tag = prefs(appCtx).getString(KEY_READY_APK_TAG, "");
        emit(appCtx, State.READY_TO_INSTALL,
                "Update " + (TextUtils.isEmpty(tag) ? "baru" : tag)
                        + " siap. Ketuk Pasang Update untuk konfirmasi.",
                100);
    }

    private static ReleaseInfo fetchLatestRelease() throws Exception {
        HttpURLConnection conn = openTrustedHttps(LATEST_RELEASE_API, "application/vnd.github+json");
        try {
            int code = conn.getResponseCode();
            if (code == 404) {
                throw new Exception("Belum ada release terbit di repositori GitHub.");
            }
            if (code < 200 || code >= 300) {
                throw new Exception("GitHub API mengembalikan status " + code + ".");
            }
            String json = readTextStream(conn.getInputStream());
            JSONObject obj = new JSONObject(json);
            String tag = obj.optString("tag_name", "").trim();
            String title = obj.optString("name", tag).trim();
            String notes = obj.optString("body", "").trim();
            if (notes.length() > 260) {
                notes = notes.substring(0, 260).trim() + "…";
            }

            JSONArray assets = obj.optJSONArray("assets");
            String apkUrl = "";
            String apkName = "";
            long apkSize = -1L;
            String sha256 = "";

            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String name = a.optString("name", "");
                    if (name.toLowerCase(Locale.US).endsWith(".apk")) {
                        apkName = name;
                        apkUrl = a.optString("browser_download_url", "");
                        apkSize = a.optLong("size", -1L);
                        String digest = a.optString("digest", "");
                        if (digest.toLowerCase(Locale.US).startsWith("sha256:")) {
                            sha256 = digest.substring("sha256:".length()).trim().toLowerCase(Locale.US);
                        }
                        break;
                    }
                }
            }
            return new ReleaseInfo(tag, title, notes, apkUrl, apkName, apkSize, sha256);
        } finally {
            conn.disconnect();
        }
    }

    private static File downloadAndVerifyApk(Context ctx, ReleaseInfo info) {
        File dir = new File(ctx.getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) {
            emit(ctx, State.ERROR, "Tidak dapat membuat folder cache update.", 0);
            return null;
        }
        long requiredBytes = info.expectedSize > 0
                ? Math.max(25L * 1024L * 1024L, info.expectedSize * 2L)
                : 35L * 1024L * 1024L;
        if (dir.getUsableSpace() < requiredBytes) {
            emit(ctx, State.ERROR, "Ruang penyimpanan internal hampir penuh untuk mengunduh update.", 0);
            return null;
        }
        File tempFile = new File(dir, "update_download.apk.tmp");
        File targetFile = new File(dir, "update_ready.apk");
        if (tempFile.exists()) tempFile.delete();

        HttpURLConnection conn = null;
        try {
            emit(ctx, State.DOWNLOADING, "Mengunduh " + info.tagName + "…", 0);
            conn = openTrustedHttps(info.apkUrl, "application/octet-stream");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                emit(ctx, State.ERROR, "Unduhan gagal (HTTP " + code + ").", 0);
                return null;
            }
            long totalBytes = info.expectedSize > 0 ? info.expectedSize : conn.getContentLengthLong();
            MessageDigest shaDigest = !TextUtils.isEmpty(info.expectedSha256)
                    ? MessageDigest.getInstance("SHA-256") : null;

            long downloaded = 0L;
            int lastReportedPct = -1;
            InputStream in = new BufferedInputStream(conn.getInputStream());
            FileOutputStream out = new FileOutputStream(tempFile);
            try {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    if (shaDigest != null) {
                        shaDigest.update(buf, 0, n);
                    }
                    downloaded += n;
                    if (totalBytes > 0) {
                        int pct = (int) Math.min(100L, (downloaded * 100L) / totalBytes);
                        if (pct >= lastReportedPct + 5 || pct == 100) {
                            lastReportedPct = pct;
                            emit(ctx, State.DOWNLOADING,
                                    "Mengunduh " + info.tagName + " (" + pct + "%)", pct);
                        }
                    }
                }
                out.flush();
            } finally {
                try { out.close(); } catch (Exception ignored) {}
                try { in.close(); } catch (Exception ignored) {}
            }

            if (downloaded < MIN_APK_BYTES) {
                tempFile.delete();
                emit(ctx, State.ERROR, "File APK terlalu kecil atau tidak lengkap.", 0);
                return null;
            }
            if (info.expectedSize > 0 && downloaded != info.expectedSize) {
                tempFile.delete();
                emit(ctx, State.ERROR, "Ukuran file APK tidak sesuai metadata release.", 0);
                return null;
            }
            if (!hasZipMagicHeader(tempFile)) {
                tempFile.delete();
                emit(ctx, State.ERROR, "File yang diunduh bukan paket APK valid.", 0);
                return null;
            }
            if (shaDigest != null) {
                String actualHex = toHexLower(shaDigest.digest());
                if (!info.expectedSha256.equalsIgnoreCase(actualHex)) {
                    tempFile.delete();
                    emit(ctx, State.ERROR, "Verifikasi checksum SHA-256 APK gagal.", 0);
                    return null;
                }
            }

            PackageInfo archiveInfo = ctx.getPackageManager()
                    .getPackageArchiveInfo(tempFile.getAbsolutePath(), 0);
            if (archiveInfo == null || !ctx.getPackageName().equals(archiveInfo.packageName)) {
                tempFile.delete();
                emit(ctx, State.ERROR, "Paket APK tidak cocok dengan aplikasi ini.", 0);
                return null;
            }
            long archiveCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? archiveInfo.getLongVersionCode()
                    : readLegacyVersionCode(archiveInfo);
            if (archiveCode < getInstalledVersionCode(ctx)) {
                tempFile.delete();
                emit(ctx, State.ERROR, "APK di release lebih lama dari versi terpasang (dibatalkan).", 0);
                return null;
            }

            SignatureStatus sigStatus = verifyApkSignature(ctx, tempFile);
            if (sigStatus == SignatureStatus.MISMATCH) {
                tempFile.delete();
                clearCachedApk(ctx);
                emit(ctx, State.ERROR,
                        "Tanda tangan APK " + info.tagName + " tidak cocok dengan versi terpasang. "
                                + "Android memblokir update langsung tanpa kunci asli yang sama.",
                        0);
                return null;
            }

            if (targetFile.exists()) targetFile.delete();
            if (!tempFile.renameTo(targetFile)) {
                tempFile.delete();
                emit(ctx, State.ERROR, "Gagal menyiapkan file APK untuk dipasang.", 0);
                return null;
            }

            prefs(ctx).edit()
                    .putString(KEY_READY_APK_PATH, targetFile.getAbsolutePath())
                    .putString(KEY_READY_APK_TAG, info.tagName)
                    .apply();
            return targetFile;
        } catch (Exception e) {
            if (tempFile.exists()) tempFile.delete();
            emit(ctx, State.ERROR, "Gagal mengunduh update: koneksi terputus.", 0);
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void installVerifiedApk(Context ctx, File apkFile, String tagName) {
        if (!canInstallPackages(ctx)) {
            emit(ctx, State.NEEDS_PERMISSION,
                    "Update " + tagName + " siap. Izinkan pemasangan aplikasi terlebih dahulu.", 100);
            return;
        }
        if (apkFile == null || !apkFile.isFile()) {
            emit(ctx, State.ERROR, "File update tidak ditemukan. Coba unduh ulang.", 0);
            return;
        }

        SignatureStatus sigStatus = verifyApkSignature(ctx, apkFile);
        if (sigStatus == SignatureStatus.MISMATCH) {
            clearCachedApk(ctx);
            emit(ctx, State.ERROR,
                    "Tanda tangan APK " + tagName + " tidak cocok dengan versi terpasang. "
                            + "Bandingkan SHA-1 di bawah sebelum memasang ulang.",
                    0);
            return;
        }

        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.Session session = null;
        int sessionId = -1;
        try {
            emit(ctx, State.INSTALLING, "Memasang pembaruan " + tagName + "…", 100);

            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(ctx.getPackageName());
            params.setSize(apkFile.length());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            }

            sessionId = installer.createSession(params);
            session = installer.openSession(sessionId);

            InputStream in = new FileInputStream(apkFile);
            OutputStream out = session.openWrite("iphone15_update.apk", 0, apkFile.length());
            try {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            } finally {
                try { out.close(); } catch (Exception ignored) {}
                try { in.close(); } catch (Exception ignored) {}
            }

            Intent intent = new Intent(ctx, UpdateInstallReceiver.class);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                piFlags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pending = PendingIntent.getBroadcast(ctx, sessionId, intent, piFlags);
            session.commit(pending.getIntentSender());
        } catch (Exception e) {
            if (session != null) {
                try { session.abandon(); } catch (Exception ignored) {}
            }
            if (sessionId >= 0) {
                try { installer.abandonSession(sessionId); } catch (Exception ignored) {}
            }
            emit(ctx, State.ERROR, "Gagal memulai pemasangan APK update.", 0);
        } finally {
            if (session != null) {
                try { session.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static HttpURLConnection openTrustedHttps(String initialUrl, String accept) throws Exception {
        String currentUrl = initialUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!isTrustedGithubHttpsUrl(currentUrl)) {
                throw new Exception("URL unduhan tidak berasal dari domain GitHub tepercaya.");
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "iPhone15LauncherPribadi/1.0");
            conn.setRequestProperty("Accept", accept);

            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (TextUtils.isEmpty(location)) {
                    throw new Exception("Redirect unduhan GitHub tidak valid.");
                }
                currentUrl = new URL(new URL(currentUrl), location).toString();
                continue;
            }
            return conn;
        }
        throw new Exception("Terlalu banyak redirect saat mengunduh update.");
    }

    private static boolean isTrustedGithubHttpsUrl(String urlStr) {
        try {
            URL u = new URL(urlStr);
            if (!"https".equalsIgnoreCase(u.getProtocol())) return false;
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.US);
            return host.equals("github.com")
                    || host.equals("api.github.com")
                    || host.equals("objects.githubusercontent.com")
                    || host.equals("release-assets.githubusercontent.com")
                    || host.equals("github-releases.githubusercontent.com");
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasZipMagicHeader(File f) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            byte[] magic = new byte[4];
            if (fis.read(magic) != 4) return false;
            return magic[0] == 0x50 && magic[1] == 0x4B && magic[2] == 0x03 && magic[3] == 0x04;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static String toHexLower(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String readTextStream(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        } finally {
            try { br.close(); } catch (Exception ignored) {}
            try { is.close(); } catch (Exception ignored) {}
        }
        return sb.toString();
    }

    static boolean isRemoteTagNewer(Context ctx, String remoteTag) {
        if (TextUtils.isEmpty(remoteTag)) return false;
        String localName = getInstalledVersionName(ctx);
        int[] remote = parseVersionParts(remoteTag);
        int[] local = parseVersionParts(localName);
        int maxLen = Math.max(remote.length, local.length);
        for (int i = 0; i < maxLen; i++) {
            int r = i < remote.length ? remote[i] : 0;
            int l = i < local.length ? local[i] : 0;
            if (r > l) return true;
            if (r < l) return false;
        }
        return false;
    }

    private static int[] parseVersionParts(String raw) {
        String cleaned = raw == null ? "" : raw.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1);
        }
        int dash = cleaned.indexOf('-');
        if (dash > 0) {
            cleaned = cleaned.substring(0, dash);
        }
        String[] tokens = cleaned.split("\\.");
        int[] out = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            String num = tokens[i].replaceAll("[^0-9]", "");
            try {
                out[i] = num.isEmpty() ? 0 : Integer.parseInt(num);
            } catch (NumberFormatException ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static void saveReleaseMeta(Context ctx, ReleaseInfo info) {
        prefs(ctx).edit()
                .putString(KEY_LATEST_TAG, info.tagName)
                .putString(KEY_LATEST_TITLE, info.title)
                .putString(KEY_LATEST_NOTES, info.notes)
                .putString(KEY_LATEST_URL, info.apkUrl)
                .putString(KEY_LATEST_NAME, info.apkName)
                .putLong(KEY_LATEST_SIZE, info.expectedSize)
                .putString(KEY_LATEST_SHA256, info.expectedSha256)
                .apply();
    }

    private static File getExistingReadyApk(Context ctx, String expectedTag) {
        SharedPreferences sp = prefs(ctx);
        String readyPath = sp.getString(KEY_READY_APK_PATH, "");
        String readyTag = sp.getString(KEY_READY_APK_TAG, "");
        if (!TextUtils.isEmpty(readyPath) && expectedTag.equals(readyTag)) {
            File f = new File(readyPath);
            if (f.isFile() && f.length() >= MIN_APK_BYTES) {
                return f;
            }
        }
        return null;
    }

    private static void clearCachedApk(Context ctx) {
        File dir = new File(ctx.getCacheDir(), "updates");
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    try { f.delete(); } catch (Exception ignored) {}
                }
            }
        }
        prefs(ctx).edit()
                .remove(KEY_READY_APK_PATH)
                .remove(KEY_READY_APK_TAG)
                .apply();
    }

    private static boolean hasNetwork(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isWifiConnected(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception ignored) {
            return false;
        }
    }
}
