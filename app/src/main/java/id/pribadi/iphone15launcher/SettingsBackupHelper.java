package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Zero-permission local JSON backup & restore using Android Storage Access Framework (SAF).
 * Preserves Fake GPS favorites/history, OS Box Ruang Virtual pinned/web/recent entries,
 * floating bubble appearance, Auto-PiP preferences, and updater toggles.
 */
final class SettingsBackupHelper {

    private static final int BACKUP_SCHEMA_VERSION = 1;
    private static final int MAX_BACKUP_BYTES = 512 * 1024;
    private static final String PREFS_NAME = "iphone15_launcher_prefs";

    private SettingsBackupHelper() {}

    static Intent createExportIntent(Context ctx) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        String ver = GitHubAutoUpdater.getInstalledVersionName(ctx).replaceAll("[^0-9A-Za-z._-]", "");
        if (ver.isEmpty()) ver = "1.0";
        intent.putExtra(Intent.EXTRA_TITLE, "iphone15-hub-backup-v" + ver + ".json");
        return intent;
    }

    static Intent createImportIntent() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
        return intent;
    }

    static String exportToUri(Context ctx, Uri uri) throws Exception {
        if (ctx == null || uri == null) {
            throw new Exception("Lokasi file cadangan tidak valid.");
        }
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        JSONObject root = new JSONObject();
        root.put("backup_version", BACKUP_SCHEMA_VERSION);
        root.put("app_package", ctx.getPackageName());
        root.put("app_version", GitHubAutoUpdater.getInstalledVersionName(ctx));
        root.put("installed_sha1", GitHubAutoUpdater.getInstalledSigningSha1(ctx));
        root.put("created_at_ms", System.currentTimeMillis());

        JSONObject gps = new JSONObject();
        gps.put("label", sp.getString("fake_gps_label", ""));
        gps.put("lat", sp.getString("fake_gps_lat", ""));
        gps.put("lng", sp.getString("fake_gps_lng", ""));
        gps.put("favorites_json", safeJsonArrayString(sp.getString("fake_gps_favorites_json", "[]")));
        gps.put("history_json", safeJsonArrayString(sp.getString("fake_gps_history_json", "[]")));
        root.put("fake_gps", gps);

        JSONObject osbox = new JSONObject();
        osbox.put("theme_id", sp.getString("osbox_theme_id", ""));
        osbox.put("anim_enabled", sp.getBoolean("osbox_anim_enabled", true));
        osbox.put("notes_json", safeJsonArrayString(sp.getString("osbox_notes_json", "[]")));
        osbox.put("pinned_apps_json", safeJsonArrayString(sp.getString("osbox_pinned_apps_json", "[]")));
        osbox.put("web_apps_json", safeJsonArrayString(sp.getString("osbox_web_apps_json", "[]")));
        osbox.put("recent_apps_json", safeJsonArrayString(sp.getString("osbox_recent_apps_json", "[]")));
        osbox.put("launch_mode", sp.getString("osbox_launch_mode", ""));
        root.put("osbox", osbox);

        JSONObject bubble = new JSONObject();
        bubble.put("size_dp", QuickAssistAccessibilityService.getBubbleSizeDp(ctx));
        bubble.put("alpha_pct", QuickAssistAccessibilityService.getBubbleAlphaPct(ctx));
        root.put("bubble", bubble);

        JSONObject pip = new JSONObject();
        pip.put("notify_enabled", sp.getBoolean("auto_pip_notify_enabled", true));
        JSONArray mutedArr = new JSONArray();
        Set<String> muted = sp.getStringSet("auto_pip_muted_pkgs", null);
        if (muted != null) {
            for (String pkg : muted) {
                if (!TextUtils.isEmpty(pkg)) mutedArr.put(pkg);
            }
        }
        pip.put("muted_pkgs", mutedArr);
        root.put("pip", pip);

        JSONObject updater = new JSONObject();
        updater.put("auto_enabled", sp.getBoolean("upd_auto_enabled", true));
        updater.put("wifi_only", sp.getBoolean("upd_wifi_only", true));
        root.put("updater", updater);

        byte[] payload = root.toString(2).getBytes(StandardCharsets.UTF_8);
        OutputStream out = ctx.getContentResolver().openOutputStream(uri, "wt");
        if (out == null) {
            throw new Exception("Gagal membuka file tujuan untuk menyimpan cadangan.");
        }
        try {
            out.write(payload);
            out.flush();
        } finally {
            try { out.close(); } catch (Exception ignored) {}
        }
        return "Cadangan pengaturan berhasil disimpan.";
    }

    static String importFromUri(Context ctx, Uri uri) throws Exception {
        if (ctx == null || uri == null) {
            throw new Exception("File cadangan tidak valid.");
        }
        String raw = readBoundedText(ctx, uri);
        JSONObject root = new JSONObject(raw);
        int version = root.optInt("backup_version", 0);
        if (version != BACKUP_SCHEMA_VERSION) {
            throw new Exception("Format file cadangan tidak dikenali.");
        }
        String pkg = root.optString("app_package", ctx.getPackageName());
        if (!TextUtils.isEmpty(pkg) && !ctx.getPackageName().equals(pkg)) {
            throw new Exception("File cadangan bukan untuk aplikasi ini.");
        }

        SharedPreferences.Editor ed = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit();
        int restoredSections = 0;

        JSONObject gps = root.optJSONObject("fake_gps");
        if (gps != null) {
            String label = gps.optString("label", "").trim();
            String latStr = gps.optString("lat", "").trim();
            String lngStr = gps.optString("lng", "").trim();
            if (!label.isEmpty() && isValidLatLng(latStr, lngStr)) {
                ed.putString("fake_gps_label", label);
                ed.putString("fake_gps_lat", latStr);
                ed.putString("fake_gps_lng", lngStr);
            }
            JSONArray favs = gps.optJSONArray("favorites_json");
            if (favs != null) ed.putString("fake_gps_favorites_json", favs.toString());
            JSONArray hist = gps.optJSONArray("history_json");
            if (hist != null) ed.putString("fake_gps_history_json", hist.toString());
            restoredSections++;
        }

        JSONObject osbox = root.optJSONObject("osbox");
        if (osbox != null) {
            String theme = osbox.optString("theme_id", "").trim();
            if (!theme.isEmpty()) ed.putString("osbox_theme_id", theme);
            if (osbox.has("anim_enabled")) ed.putBoolean("osbox_anim_enabled", osbox.optBoolean("anim_enabled", true));
            JSONArray notes = osbox.optJSONArray("notes_json");
            if (notes != null) ed.putString("osbox_notes_json", notes.toString());
            JSONArray pinned = osbox.optJSONArray("pinned_apps_json");
            if (pinned != null) ed.putString("osbox_pinned_apps_json", pinned.toString());
            JSONArray webApps = osbox.optJSONArray("web_apps_json");
            if (webApps != null) ed.putString("osbox_web_apps_json", webApps.toString());
            JSONArray recent = osbox.optJSONArray("recent_apps_json");
            if (recent != null) ed.putString("osbox_recent_apps_json", recent.toString());
            String mode = osbox.optString("launch_mode", "").trim();
            if (!mode.isEmpty()) ed.putString("osbox_launch_mode", mode);
            restoredSections++;
        }

        JSONObject bubble = root.optJSONObject("bubble");
        if (bubble != null) {
            if (bubble.has("size_dp")) {
                int size = clamp(bubble.optInt("size_dp", QuickAssistAccessibilityService.DEFAULT_BUBBLE_SIZE_DP),
                        QuickAssistAccessibilityService.MIN_BUBBLE_SIZE_DP,
                        QuickAssistAccessibilityService.MAX_BUBBLE_SIZE_DP);
                ed.putInt("assist_bubble_size_dp", size);
            }
            if (bubble.has("alpha_pct")) {
                int alpha = clamp(bubble.optInt("alpha_pct", QuickAssistAccessibilityService.DEFAULT_BUBBLE_ALPHA_PCT),
                        QuickAssistAccessibilityService.MIN_BUBBLE_ALPHA_PCT,
                        QuickAssistAccessibilityService.MAX_BUBBLE_ALPHA_PCT);
                ed.putInt("assist_bubble_alpha_pct", alpha);
            }
            restoredSections++;
        }

        JSONObject pip = root.optJSONObject("pip");
        if (pip != null) {
            if (pip.has("notify_enabled")) {
                ed.putBoolean("auto_pip_notify_enabled", pip.optBoolean("notify_enabled", true));
            }
            JSONArray mutedArr = pip.optJSONArray("muted_pkgs");
            if (mutedArr != null) {
                Set<String> set = new HashSet<>();
                for (int i = 0; i < mutedArr.length(); i++) {
                    String p = mutedArr.optString(i, "").trim();
                    if (!p.isEmpty()) set.add(p);
                }
                ed.putStringSet("auto_pip_muted_pkgs", set);
            }
            restoredSections++;
        }

        JSONObject updater = root.optJSONObject("updater");
        if (updater != null) {
            if (updater.has("auto_enabled")) {
                ed.putBoolean("upd_auto_enabled", updater.optBoolean("auto_enabled", true));
            }
            if (updater.has("wifi_only")) {
                ed.putBoolean("upd_wifi_only", updater.optBoolean("wifi_only", true));
            }
            restoredSections++;
        }

        if (restoredSections == 0) {
            throw new Exception("File cadangan tidak berisi data yang dapat dipulihkan.");
        }
        ed.apply();

        // Sync live services immediately
        if (GitHubAutoUpdater.isAutoUpdateEnabled(ctx)) {
            UpdateCheckJobService.schedule(ctx);
        } else {
            UpdateCheckJobService.cancel(ctx);
        }
        return "Data berhasil dipulihkan (" + restoredSections + " bagian pengaturan).";
    }

    private static JSONArray safeJsonArrayString(String raw) {
        if (TextUtils.isEmpty(raw)) return new JSONArray();
        try {
            return new JSONArray(raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static boolean isValidLatLng(String latStr, String lngStr) {
        try {
            double lat = Double.parseDouble(latStr);
            double lng = Double.parseDouble(lngStr);
            return !Double.isNaN(lat) && !Double.isNaN(lng)
                    && lat >= -90.0 && lat <= 90.0
                    && lng >= -180.0 && lng <= 180.0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String readBoundedText(Context ctx, Uri uri) throws Exception {
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new Exception("Gagal membuka file cadangan.");
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        try {
            char[] buf = new char[2048];
            int total = 0;
            int n;
            while ((n = br.read(buf)) != -1) {
                total += n;
                if (total > MAX_BACKUP_BYTES) {
                    throw new Exception("Ukuran file cadangan terlalu besar (maks. 512 KB).");
                }
                sb.append(buf, 0, n);
            }
        } finally {
            try { br.close(); } catch (Exception ignored) {}
            try { in.close(); } catch (Exception ignored) {}
        }
        return sb.toString();
    }
}
