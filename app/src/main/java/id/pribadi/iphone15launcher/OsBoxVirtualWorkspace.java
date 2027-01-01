package id.pribadi.iphone15launcher;

import android.annotation.SuppressLint;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * OS Box Virtual App Workspace & Embedded Web App Container.
 * Note: Android without root cannot run raw third-party APK binaries inside a private Linux VM;
 * this workspace provides isolated multi-task / adjacent-window launching for installed apps
 * plus an embedded sandboxed WebView container that runs web apps directly inside OS Box windows.
 */
final class OsBoxVirtualWorkspace {

    static final String MODE_ISOLATED = "isolated";
    static final String MODE_ADJACENT = "adjacent";
    static final String MODE_NORMAL = "normal";

    private static final String KEY_PINNED_APPS = "osbox_pinned_apps_json";
    private static final String KEY_WEB_APPS = "osbox_web_apps_json";
    private static final String KEY_RECENT_SESSIONS = "osbox_recent_apps_json";
    private static final String KEY_LAUNCH_MODE = "osbox_launch_mode";

    private static final int MAX_RECENT = 10;
    private static final long CACHE_TTL_MS = 5L * 60L * 1000L;

    private static volatile List<AppEntry> cachedApps;
    private static volatile long cachedAtMs = 0L;

    static final class AppEntry {
        final String label;
        final String pkg;
        final Drawable icon;

        AppEntry(String label, String pkg, Drawable icon) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
        }
    }

    static final class WebAppEntry {
        final String name;
        final String url;

        WebAppEntry(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    static final class RecentEntry {
        final String label;
        final String target;
        final String type; // "app" or "web"
        final String mode;

        RecentEntry(String label, String target, String type, String mode) {
            this.label = label;
            this.target = target;
            this.type = type;
            this.mode = mode;
        }
    }

    private OsBoxVirtualWorkspace() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(OsBoxModels.PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static JSONArray loadArray(Context ctx, String key) {
        try {
            String raw = prefs(ctx).getString(key, "[]");
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    private static void saveArray(Context ctx, String key, JSONArray arr) {
        prefs(ctx).edit().putString(key, arr.toString()).apply();
    }

    static String getLaunchMode(Context ctx) {
        String mode = prefs(ctx).getString(KEY_LAUNCH_MODE, MODE_ISOLATED);
        if (MODE_ADJACENT.equals(mode) || MODE_NORMAL.equals(mode)) {
            return mode;
        }
        return MODE_ISOLATED;
    }

    static void setLaunchMode(Context ctx, String mode) {
        if (!MODE_ISOLATED.equals(mode) && !MODE_ADJACENT.equals(mode) && !MODE_NORMAL.equals(mode)) {
            mode = MODE_ISOLATED;
        }
        prefs(ctx).edit().putString(KEY_LAUNCH_MODE, mode).apply();
    }

    static String modeLabel(String mode) {
        if (MODE_ADJACENT.equals(mode)) return "Berdampingan";
        if (MODE_NORMAL.equals(mode)) return "Normal";
        return "Terpisah";
    }

    // ---- PINNED APPS ----
    static List<String> getPinnedPackages(Context ctx) {
        JSONArray arr = loadArray(ctx, KEY_PINNED_APPS);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String pkg = arr.optString(i, "");
            if (!TextUtils.isEmpty(pkg) && !out.contains(pkg)) {
                out.add(pkg);
            }
        }
        return out;
    }

    static boolean isPinned(Context ctx, String pkg) {
        return !TextUtils.isEmpty(pkg) && getPinnedPackages(ctx).contains(pkg);
    }

    static void pinApp(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return;
        List<String> cur = getPinnedPackages(ctx);
        if (!cur.contains(pkg)) {
            cur.add(0, pkg);
        }
        JSONArray arr = new JSONArray();
        for (String p : cur) arr.put(p);
        saveArray(ctx, KEY_PINNED_APPS, arr);
    }

    static void unpinApp(Context ctx, String pkg) {
        if (TextUtils.isEmpty(pkg)) return;
        List<String> cur = getPinnedPackages(ctx);
        JSONArray arr = new JSONArray();
        for (String p : cur) {
            if (!pkg.equals(p)) arr.put(p);
        }
        saveArray(ctx, KEY_PINNED_APPS, arr);
    }

    // ---- WEB APPS ----
    static String normalizeSafeUrl(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("file:") || lower.startsWith("content:")
                || lower.startsWith("javascript:") || lower.startsWith("data:")) {
            return null;
        }
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            trimmed = "https://" + trimmed;
        }
        try {
            Uri uri = Uri.parse(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.trim().isEmpty()) return null;
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) return null;
            return uri.toString();
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<WebAppEntry> getWebApps(Context ctx) {
        JSONArray arr = loadArray(ctx, KEY_WEB_APPS);
        List<WebAppEntry> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            String name = obj.optString("name", "").trim();
            String url = normalizeSafeUrl(obj.optString("url", ""));
            if (url != null) {
                if (name.isEmpty()) {
                    try {
                        name = Uri.parse(url).getHost();
                    } catch (Exception ignored) {
                        name = "Web App";
                    }
                }
                out.add(new WebAppEntry(name, url));
            }
        }
        return out;
    }

    static boolean addWebApp(Context ctx, String name, String rawUrl) {
        String safeUrl = normalizeSafeUrl(rawUrl);
        if (safeUrl == null) return false;
        String safeName = name == null ? "" : name.trim();
        if (safeName.isEmpty()) {
            String host = Uri.parse(safeUrl).getHost();
            safeName = host != null ? host.replaceFirst("^www\\.", "") : "Web App";
        }
        JSONArray arr = loadArray(ctx, KEY_WEB_APPS);
        JSONArray next = new JSONArray();
        try {
            JSONObject item = new JSONObject();
            item.put("name", safeName);
            item.put("url", safeUrl);
            next.put(item);
        } catch (Exception ignored) {
            return false;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject existing = arr.optJSONObject(i);
            if (existing == null) continue;
            if (!safeUrl.equalsIgnoreCase(existing.optString("url", ""))) {
                next.put(existing);
            }
        }
        saveArray(ctx, KEY_WEB_APPS, next);
        return true;
    }

    static void removeWebApp(Context ctx, String url) {
        if (TextUtils.isEmpty(url)) return;
        JSONArray arr = loadArray(ctx, KEY_WEB_APPS);
        JSONArray next = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject existing = arr.optJSONObject(i);
            if (existing == null) continue;
            if (!url.equalsIgnoreCase(existing.optString("url", ""))) {
                next.put(existing);
            }
        }
        saveArray(ctx, KEY_WEB_APPS, next);
    }

    // ---- RECENT SESSIONS ----
    static List<RecentEntry> getRecentSessions(Context ctx) {
        JSONArray arr = loadArray(ctx, KEY_RECENT_SESSIONS);
        List<RecentEntry> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            String label = obj.optString("label", "");
            String target = obj.optString("target", "");
            String type = obj.optString("type", "app");
            String mode = obj.optString("mode", MODE_ISOLATED);
            if (!TextUtils.isEmpty(target)) {
                out.add(new RecentEntry(TextUtils.isEmpty(label) ? target : label, target, type, mode));
            }
        }
        return out;
    }

    static void recordRecent(Context ctx, String label, String target, String type, String mode) {
        if (TextUtils.isEmpty(target)) return;
        JSONArray arr = loadArray(ctx, KEY_RECENT_SESSIONS);
        JSONArray next = new JSONArray();
        try {
            JSONObject item = new JSONObject();
            item.put("label", TextUtils.isEmpty(label) ? target : label);
            item.put("target", target);
            item.put("type", type);
            item.put("mode", mode);
            next.put(item);
        } catch (Exception ignored) {
            return;
        }
        for (int i = 0; i < arr.length() && next.length() < MAX_RECENT; i++) {
            JSONObject existing = arr.optJSONObject(i);
            if (existing == null) continue;
            if (!target.equalsIgnoreCase(existing.optString("target", ""))) {
                next.put(existing);
            }
        }
        saveArray(ctx, KEY_RECENT_SESSIONS, next);
    }

    static void clearRecentSessions(Context ctx) {
        saveArray(ctx, KEY_RECENT_SESSIONS, new JSONArray());
    }

    // ---- INSTALLED APP CACHE ----
    static List<AppEntry> loadInstalledAppsSync(Context ctx, boolean forceRefresh) {
        long now = System.currentTimeMillis();
        List<AppEntry> snap = cachedApps;
        if (!forceRefresh && snap != null && (now - cachedAtMs) < CACHE_TTL_MS) {
            return new ArrayList<>(snap);
        }
        List<AppEntry> loaded = new ArrayList<>();
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(main, 0);
            String self = ctx.getPackageName();
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri == null || ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (TextUtils.isEmpty(pkg) || self.equals(pkg)) continue;
                    try {
                        String label = String.valueOf(ri.loadLabel(pm));
                        Drawable icon = ri.loadIcon(pm);
                        loaded.add(new AppEntry(label, pkg, icon));
                    } catch (Exception ignored) {
                    }
                }
            }
            Collections.sort(loaded, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return a.label.compareToIgnoreCase(b.label);
                }
            });
            cachedApps = loaded;
            cachedAtMs = now;
        } catch (Exception ignored) {
        }
        return new ArrayList<>(loaded);
    }

    static AppEntry findAppByQuery(Context ctx, String query) {
        if (TextUtils.isEmpty(query)) return null;
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<AppEntry> apps = loadInstalledAppsSync(ctx, false);
        for (AppEntry e : apps) {
            if (e.pkg.equalsIgnoreCase(q) || e.label.equalsIgnoreCase(q)) return e;
        }
        for (AppEntry e : apps) {
            if (e.label.toLowerCase(Locale.ROOT).startsWith(q)) return e;
        }
        for (AppEntry e : apps) {
            if (e.label.toLowerCase(Locale.ROOT).contains(q)
                    || e.pkg.toLowerCase(Locale.ROOT).contains(q)) return e;
        }
        return null;
    }

    // ---- LAUNCHING ----
    static boolean launchApp(Context ctx, String pkg, String mode) {
        if (ctx == null || TextUtils.isEmpty(pkg)) return false;
        String effectiveMode = TextUtils.isEmpty(mode) ? getLaunchMode(ctx) : mode;
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) {
                Toast.makeText(ctx, "Aplikasi tidak memiliki layar utama.", Toast.LENGTH_SHORT).show();
                return false;
            }
            int flags = Intent.FLAG_ACTIVITY_NEW_TASK;
            if (MODE_ISOLATED.equals(effectiveMode)) {
                flags |= Intent.FLAG_ACTIVITY_MULTIPLE_TASK | Intent.FLAG_ACTIVITY_NEW_DOCUMENT;
            } else if (MODE_ADJACENT.equals(effectiveMode)) {
                flags |= Intent.FLAG_ACTIVITY_MULTIPLE_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT;
            }
            launch.addFlags(flags);

            String label = pkg;
            try {
                label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            } catch (Exception ignored) {
            }

            boolean started = false;
            if (MODE_ISOLATED.equals(effectiveMode)
                    && pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) {
                try {
                    DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                    int left = Math.round(dm.widthPixels * 0.08f);
                    int top = Math.round(dm.heightPixels * 0.14f);
                    int right = Math.round(dm.widthPixels * 0.92f);
                    int bottom = Math.round(dm.heightPixels * 0.80f);
                    ActivityOptions opts = ActivityOptions.makeBasic();
                    opts.setLaunchBounds(new Rect(left, top, right, bottom));
                    ctx.startActivity(launch, opts.toBundle());
                    started = true;
                } catch (Exception ignored) {
                }
            }
            if (!started) {
                ctx.startActivity(launch);
            }
            recordRecent(ctx, label, pkg, "app", effectiveMode);
            return true;
        } catch (Exception e) {
            // Safe fallback to plain NEW_TASK
            try {
                Intent fallback = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (fallback != null) {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(fallback);
                    recordRecent(ctx, pkg, pkg, "app", MODE_NORMAL);
                    return true;
                }
            } catch (Exception ignored) {
            }
            Toast.makeText(ctx, "Tidak dapat membuka aplikasi.", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    // ---- EMBEDDED SAFE WEB APP CONTAINER INSIDE OS BOX ----
    @SuppressLint("SetJavaScriptEnabled")
    static boolean openWebContainer(final Context act, final OsBoxAppFactory.OsBoxHost host,
                                    String title, String rawUrl, View originView) {
        final String safeUrl = normalizeSafeUrl(rawUrl);
        if (safeUrl == null) {
            Toast.makeText(act, "URL tidak valid (hanya http/https).", Toast.LENGTH_SHORT).show();
            return false;
        }
        final String label;
        if (!TextUtils.isEmpty(title)) {
            label = title.trim();
        } else {
            String h = Uri.parse(safeUrl).getHost();
            label = h != null ? h.replaceFirst("^www\\.", "") : "Web App";
        }
        recordRecent(act, label, safeUrl, "web", MODE_ISOLATED);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0F1C);

        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4));
        bar.setBackgroundColor(0xFF111A2E);

        final TextView urlTv = new TextView(act);
        urlTv.setTypeface(OsBoxModels.fontRegular());
        urlTv.setText(safeUrl);
        urlTv.setTextColor(0xCCFFFFFF);
        urlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        urlTv.setSingleLine(true);
        urlTv.setEllipsize(TextUtils.TruncateAt.END);
        urlTv.setPadding(OsBoxModels.dp(act, 6), 0, OsBoxModels.dp(act, 6), 0);

        final ProgressBar progress = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.VISIBLE);

        final WebView webView = new WebView(act);
        final boolean[] destroyed = new boolean[]{false};

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            ws.setAllowFileAccessFromFileURLs(false);
            ws.setAllowUniversalAccessFromFileURLs(false);
        }
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return true;
                String scheme = request.getUrl().getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    urlTv.setText(request.getUrl().toString());
                    return false;
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (url != null) urlTv.setText(url);
                progress.setVisibility(View.GONE);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        bar.addView(makeMiniBtn(act, "‹", new View.OnClickListener() {
            @Override public void onClick(View v) { if (!destroyed[0] && webView.canGoBack()) webView.goBack(); }
        }));
        bar.addView(makeMiniBtn(act, "↻", new View.OnClickListener() {
            @Override public void onClick(View v) { if (!destroyed[0]) webView.reload(); }
        }));
        bar.addView(urlTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(makeMiniBtn(act, "↗", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String current = destroyed[0] ? safeUrl : (webView.getUrl() != null ? webView.getUrl() : safeUrl);
                String valid = normalizeSafeUrl(current);
                if (valid != null) {
                    Intent ext = new Intent(Intent.ACTION_VIEW, Uri.parse(valid));
                    ext.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    OsBoxAppFactory.safeStart(act, ext);
                }
            }
        }));
        bar.addView(makeMiniBtn(act, "Apps", new View.OnClickListener() {
            @Override public void onClick(View v) { host.streamApp(OsBoxModels.APP_ANDROID_APPS, v); }
        }));

        root.addView(bar);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, OsBoxModels.dp(act, 3)));
        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Clean up WebView safely whenever the OS Box window is closed or switched
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override
            public void onViewDetachedFromWindow(View v) {
                if (destroyed[0]) return;
                destroyed[0] = true;
                try {
                    webView.stopLoading();
                    webView.setWebChromeClient(null);
                    webView.setWebViewClient(new WebViewClient());
                    webView.loadUrl("about:blank");
                    webView.removeAllViews();
                    webView.destroy();
                } catch (Exception ignored) {
                }
            }
        });

        host.streamCustomWindow(label, OsBoxModels.APP_ANDROID_APPS, 0xFF0284C7, 0xFF38BDF8, root, originView);
        webView.loadUrl(safeUrl);
        return true;
    }

    private static TextView makeMiniBtn(Context act, String text, View.OnClickListener click) {
        TextView tv = new TextView(act);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumWidth(OsBoxModels.dp(act, 34));
        tv.setMinimumHeight(OsBoxModels.dp(act, 32));
        tv.setPadding(OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4),
                OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4));
        tv.setBackground(OsBoxModels.roundRect(act, 0x26FFFFFF, 8, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = OsBoxModels.dp(act, 4);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(click);
        return tv;
    }

    // ---- FULL VIRTUAL WORKSPACE UI ----
    static View buildWorkspace(final Context act, final OsBoxAppFactory.OsBoxHost host,
                               final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 10));

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);

        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);

        // Header + honest non-root note
        TextView hdr = OsBoxAppFactory.makeHeader(act, "Ruang Virtual · OS Box");
        body.addView(hdr);
        TextView note = OsBoxAppFactory.makeMuted(act,
                "Mode tugas terpisah (Multi-Task) untuk app Android & WebView sandbox di dalam jendela OS Box. Tanpa root (bukan emulator APK).");
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = OsBoxModels.dp(act, 2);
        nl.bottomMargin = OsBoxModels.dp(act, 8);
        body.addView(note, nl);

        // Mode Selector Row
        final LinearLayout modeRow = new LinearLayout(act);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.bottomMargin = OsBoxModels.dp(act, 10);
        body.addView(modeRow, mrLp);

        // Pinned Virtual Dock Section
        final TextView pinnedLabel = OsBoxAppFactory.makeMuted(act, "Dock Virtual Tersemat (ketuk panjang untuk lepas)");
        body.addView(pinnedLabel);
        final HorizontalScrollView pinnedScroll = new HorizontalScrollView(act);
        pinnedScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout pinnedRow = new LinearLayout(act);
        pinnedRow.setOrientation(LinearLayout.HORIZONTAL);
        pinnedRow.setPadding(0, OsBoxModels.dp(act, 4), 0, OsBoxModels.dp(act, 8));
        pinnedScroll.addView(pinnedRow);
        body.addView(pinnedScroll);

        // Web App Container Section
        TextView webHdr = OsBoxAppFactory.makeMuted(act, "Web App di Dalam OS Box (http/https)");
        body.addView(webHdr);
        LinearLayout webForm = new LinearLayout(act);
        webForm.setOrientation(LinearLayout.HORIZONTAL);
        webForm.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wfLp.topMargin = OsBoxModels.dp(act, 4);
        wfLp.bottomMargin = OsBoxModels.dp(act, 6);

        final EditText webNameIn = new EditText(act);
        webNameIn.setHint("Nama");
        webNameIn.setHintTextColor(0x66FFFFFF);
        webNameIn.setTextColor(Color.WHITE);
        webNameIn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        webNameIn.setSingleLine(true);
        webNameIn.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
        webNameIn.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams wnLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.36f);
        wnLp.rightMargin = OsBoxModels.dp(act, 4);
        webForm.addView(webNameIn, wnLp);

        final EditText webUrlIn = new EditText(act);
        webUrlIn.setHint("https://...");
        webUrlIn.setHintTextColor(0x66FFFFFF);
        webUrlIn.setTextColor(Color.WHITE);
        webUrlIn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        webUrlIn.setSingleLine(true);
        webUrlIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        webUrlIn.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
        webUrlIn.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams wuLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.64f);
        wuLp.rightMargin = OsBoxModels.dp(act, 4);
        webForm.addView(webUrlIn, wuLp);

        final LinearLayout webList = new LinearLayout(act);
        webList.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout recentList = new LinearLayout(act);
        recentList.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout allAppsList = new LinearLayout(act);
        allAppsList.setOrientation(LinearLayout.VERTICAL);

        final EditText search = new EditText(act);
        search.setHint("Cari aplikasi terpasang...");
        search.setHintTextColor(0x66FFFFFF);
        search.setTextColor(Color.WHITE);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        search.setSingleLine(true);
        search.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 7),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 7));
        search.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));

        final List<AppEntry> allEntries = new ArrayList<>();

        final Runnable[] renderAllRef = new Runnable[1];
        final Runnable renderModes = new Runnable() {
            @Override
            public void run() {
                modeRow.removeAllViews();
                String active = getLaunchMode(act);
                String[][] modes = new String[][]{
                        {MODE_ISOLATED, "Terpisah"},
                        {MODE_ADJACENT, "Dampingan"},
                        {MODE_NORMAL, "Normal"}
                };
                for (int i = 0; i < modes.length; i++) {
                    final String mKey = modes[i][0];
                    boolean isSel = mKey.equals(active);
                    TextView chip = new TextView(act);
                    chip.setTypeface(OsBoxModels.fontBold());
                    chip.setText(modes[i][1]);
                    chip.setTextColor(Color.WHITE);
                    chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    chip.setGravity(Gravity.CENTER);
                    chip.setMinimumHeight(OsBoxModels.dp(act, 36));
                    chip.setBackground(OsBoxModels.roundRect(
                            act, isSel ? 0xFF2563EB : 0xFF152238, 10, isSel ? 0xFF38BDF8 : 0x22FFFFFF, 1));
                    final Runnable self = this;
                    chip.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            setLaunchMode(act, mKey);
                            self.run();
                        }
                    });
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (i < modes.length - 1) clp.rightMargin = OsBoxModels.dp(act, 4);
                    modeRow.addView(chip, clp);
                }
            }
        };

        final Runnable renderWebAndRecent = new Runnable() {
            @Override
            public void run() {
                webList.removeAllViews();
                List<WebAppEntry> webs = getWebApps(act);
                if (webs.isEmpty()) {
                    webList.addView(OsBoxAppFactory.makeMuted(act,
                            "Belum ada Web App tersimpan. Tambahkan URL di atas untuk dibuka di jendela OS Box."));
                } else {
                    for (final WebAppEntry w : webs) {
                        LinearLayout row = new LinearLayout(act);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
                        row.setBackground(OsBoxModels.roundRect(act, 0xFF102A2E, 10, 0x332DD4BF, 1));

                        LinearLayout txtCol = new LinearLayout(act);
                        txtCol.setOrientation(LinearLayout.VERTICAL);
                        TextView nt = new TextView(act);
                        nt.setTypeface(OsBoxModels.fontBold());
                        nt.setText("🌐 " + w.name);
                        nt.setTextColor(Color.WHITE);
                        nt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                        nt.setSingleLine(true);
                        nt.setEllipsize(TextUtils.TruncateAt.END);
                        txtCol.addView(nt);
                        TextView ut = OsBoxAppFactory.makeMuted(act, w.url);
                        ut.setSingleLine(true);
                        ut.setEllipsize(TextUtils.TruncateAt.END);
                        txtCol.addView(ut);
                        row.addView(txtCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        TextView del = makeMiniBtn(act, "×", new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                removeWebApp(act, w.url);
                                if (renderAllRef[0] != null) renderAllRef[0].run();
                            }
                        });
                        del.setTextColor(0xFFF87171);
                        row.addView(del);

                        row.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openWebContainer(act, host, w.name, w.url, v);
                            }
                        });
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rlp.bottomMargin = OsBoxModels.dp(act, 4);
                        webList.addView(row, rlp);
                    }
                }

                recentList.removeAllViews();
                List<RecentEntry> recents = getRecentSessions(act);
                if (!recents.isEmpty()) {
                    LinearLayout rHdr = new LinearLayout(act);
                    rHdr.setGravity(Gravity.CENTER_VERTICAL);
                    rHdr.addView(OsBoxAppFactory.makeMuted(act, "Sesi Terbaru (" + recents.size() + ")"),
                            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    TextView clr = new TextView(act);
                    clr.setTypeface(OsBoxModels.fontBold());
                    clr.setText("Bersihkan");
                    clr.setTextColor(0xFF7DD3FC);
                    clr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                    clr.setPadding(OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 4),
                            OsBoxModels.dp(act, 2), OsBoxModels.dp(act, 4));
                    clr.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            clearRecentSessions(act);
                            if (renderAllRef[0] != null) renderAllRef[0].run();
                        }
                    });
                    rHdr.addView(clr);
                    recentList.addView(rHdr);

                    HorizontalScrollView hs = new HorizontalScrollView(act);
                    hs.setHorizontalScrollBarEnabled(false);
                    LinearLayout hRow = new LinearLayout(act);
                    hRow.setOrientation(LinearLayout.HORIZONTAL);
                    hRow.setPadding(0, OsBoxModels.dp(act, 4), 0, OsBoxModels.dp(act, 6));
                    for (final RecentEntry re : recents) {
                        TextView chip = new TextView(act);
                        chip.setTypeface(OsBoxModels.fontMedium());
                        chip.setText(("web".equals(re.type) ? "🌐 " : "") + re.label);
                        chip.setTextColor(Color.WHITE);
                        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                        chip.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 6),
                                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 6));
                        chip.setBackground(OsBoxModels.roundRect(act, 0xFF1E293B, 10, 0x3338BDF8, 1));
                        chip.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if ("web".equals(re.type)) {
                                    openWebContainer(act, host, re.label, re.target, v);
                                } else {
                                    launchApp(act, re.target, getLaunchMode(act));
                                }
                            }
                        });
                        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        clp.rightMargin = OsBoxModels.dp(act, 5);
                        hRow.addView(chip, clp);
                    }
                    hs.addView(hRow);
                    recentList.addView(hs);
                }
            }
        };

        final Runnable renderAppsAndPinned = new Runnable() {
            @Override
            public void run() {
                List<String> pinned = getPinnedPackages(act);
                pinnedRow.removeAllViews();
                if (pinned.isEmpty()) {
                    pinnedLabel.setText("Dock Virtual: ketuk ★ pada app untuk menyematkan");
                    pinnedScroll.setVisibility(View.GONE);
                } else {
                    pinnedLabel.setText("Dock Virtual (" + pinned.size() + " · tahan untuk lepas)");
                    pinnedScroll.setVisibility(View.VISIBLE);
                    for (final String pkg : pinned) {
                        AppEntry matched = null;
                        for (AppEntry e : allEntries) {
                            if (pkg.equals(e.pkg)) { matched = e; break; }
                        }
                        if (matched == null) continue;
                        final AppEntry item = matched;
                        LinearLayout tile = new LinearLayout(act);
                        tile.setOrientation(LinearLayout.VERTICAL);
                        tile.setGravity(Gravity.CENTER_HORIZONTAL);
                        tile.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                                OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
                        tile.setBackground(OsBoxModels.roundRect(act, 0xFF1A2540, 12, 0x4438BDF8, 1));
                        ImageView iv = new ImageView(act);
                        iv.setImageDrawable(item.icon);
                        tile.addView(iv, new LinearLayout.LayoutParams(
                                OsBoxModels.dp(act, 30), OsBoxModels.dp(act, 30)));
                        TextView tv = new TextView(act);
                        tv.setTypeface(OsBoxModels.fontMedium());
                        tv.setText(item.label);
                        tv.setTextColor(Color.WHITE);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
                        tv.setSingleLine(true);
                        tv.setEllipsize(TextUtils.TruncateAt.END);
                        tv.setMaxWidth(OsBoxModels.dp(act, 56));
                        tv.setGravity(Gravity.CENTER);
                        tile.addView(tv);
                        tile.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                launchApp(act, item.pkg, getLaunchMode(act));
                                renderWebAndRecent.run();
                            }
                        });
                        tile.setOnLongClickListener(new View.OnLongClickListener() {
                            @Override
                            public boolean onLongClick(View v) {
                                unpinApp(act, item.pkg);
                                Toast.makeText(act, item.label + " dilepas dari Dock.", Toast.LENGTH_SHORT).show();
                                if (renderAllRef[0] != null) renderAllRef[0].run();
                                return true;
                            }
                        });
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        tlp.rightMargin = OsBoxModels.dp(act, 6);
                        pinnedRow.addView(tile, tlp);
                    }
                }

                String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                allAppsList.removeAllViews();
                if (allEntries.isEmpty()) {
                    allAppsList.addView(OsBoxAppFactory.makeMuted(act, "Memuat aplikasi terpasang..."));
                    return;
                }
                int shown = 0;
                for (final AppEntry e : allEntries) {
                    if (!q.isEmpty()
                            && !e.label.toLowerCase(Locale.ROOT).contains(q)
                            && !e.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                        continue;
                    }
                    final boolean isPin = pinned.contains(e.pkg);
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                            OsBoxModels.dp(act, 6), OsBoxModels.dp(act, 6));
                    row.setBackground(OsBoxModels.roundRect(act, 0xFF132036, 10,
                            isPin ? 0x55FBBF24 : 0x1AFFFFFF, 1));

                    ImageView iv = new ImageView(act);
                    iv.setImageDrawable(e.icon);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                            OsBoxModels.dp(act, 28), OsBoxModels.dp(act, 28));
                    ilp.rightMargin = OsBoxModels.dp(act, 8);
                    row.addView(iv, ilp);

                    LinearLayout col = new LinearLayout(act);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView tv = new TextView(act);
                    tv.setTypeface(OsBoxModels.fontMedium());
                    tv.setText(e.label);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(tv);
                    TextView pkgTv = OsBoxAppFactory.makeMuted(act, e.pkg);
                    pkgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
                    pkgTv.setSingleLine(true);
                    pkgTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(pkgTv);
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    TextView star = makeMiniBtn(act, isPin ? "★" : "☆", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (isPin) unpinApp(act, e.pkg);
                            else pinApp(act, e.pkg);
                            if (renderAllRef[0] != null) renderAllRef[0].run();
                        }
                    });
                    star.setTextColor(isPin ? 0xFFFBBF24 : 0xAAFFFFFF);
                    row.addView(star);

                    row.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            launchApp(act, e.pkg, getLaunchMode(act));
                            renderWebAndRecent.run();
                        }
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = OsBoxModels.dp(act, 4);
                    allAppsList.addView(row, rlp);
                    shown++;
                    if (shown >= 60) break;
                }
                if (shown == 0) {
                    allAppsList.addView(OsBoxAppFactory.makeMuted(act, "Tidak ada aplikasi cocok."));
                }
            }
        };

        renderAllRef[0] = new Runnable() {
            @Override
            public void run() {
                renderModes.run();
                renderWebAndRecent.run();
                renderAppsAndPinned.run();
            }
        };

        webForm.addView(makeMiniBtn(act, "Buka", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = webUrlIn.getText().toString().trim();
                String name = webNameIn.getText().toString().trim();
                if (addWebApp(act, name, url)) {
                    webNameIn.setText("");
                    webUrlIn.setText("");
                    openWebContainer(act, host, name, url, v);
                } else {
                    Toast.makeText(act, "Masukkan URL http/https yang valid.", Toast.LENGTH_SHORT).show();
                }
            }
        }));
        body.addView(webForm, wfLp);

        LinearLayout.LayoutParams wlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlLp.bottomMargin = OsBoxModels.dp(act, 8);
        body.addView(webList, wlLp);

        LinearLayout.LayoutParams rlSectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlSectionLp.bottomMargin = OsBoxModels.dp(act, 8);
        body.addView(recentList, rlSectionLp);

        TextView appsHdr = OsBoxAppFactory.makeMuted(act, "Semua Aplikasi Android");
        body.addView(appsHdr);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = OsBoxModels.dp(act, 4);
        slp.bottomMargin = OsBoxModels.dp(act, 6);
        body.addView(search, slp);
        body.addView(allAppsList);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { renderAppsAndPinned.run(); }
        });

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        renderAllRef[0].run();

        final Handler mainHandler = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> loaded = loadInstalledAppsSync(act, false);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            allEntries.clear();
                            allEntries.addAll(loaded);
                            renderAppsAndPinned.run();
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }).start();

        return root;
    }
}
