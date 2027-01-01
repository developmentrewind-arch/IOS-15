package id.pribadi.iphone15launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

final class OsBoxModels {

    static final String PREFS_NAME = "iphone15_launcher_prefs";
    static final String KEY_THEME = "osbox_theme_id";
    static final String KEY_ANIM = "osbox_anim_enabled";
    static final String KEY_NOTES_JSON = "osbox_notes_json";
    static final String KEY_FILES_JSON = "osbox_custom_files_json";

    static final String APP_OS_HUB = "os_hub";
    static final String APP_FILES = "files";
    static final String APP_TERMINAL = "terminal";
    static final String APP_CALC = "calculator";
    static final String APP_NOTES = "notes";
    static final String APP_MONITOR = "monitor";
    static final String APP_SETTINGS = "settings";
    static final String APP_ANDROID_APPS = "android_apps";
    static final String APP_MEDIA = "media";
    static final String APP_CLOCK = "clock";
    static final String APP_NETWORK = "network";
    static final String APP_GPS = "gps";
    static final String APP_AI = "gemini_ai";

    static final class DesktopApp {
        final String id;
        final String title;
        final String subtitle;
        final String category;
        final int colorStart;
        final int colorEnd;
        final boolean pinnedInDock;

        DesktopApp(String id, String title, String subtitle, String category,
                   int colorStart, int colorEnd, boolean pinnedInDock) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.category = category;
            this.colorStart = colorStart;
            this.colorEnd = colorEnd;
            this.pinnedInDock = pinnedInDock;
        }
    }

    static final class DesktopTheme {
        final String id;
        final String name;
        final int bgTop;
        final int bgBottom;
        final int orbA;
        final int orbB;
        final int accent;

        DesktopTheme(String id, String name, int bgTop, int bgBottom, int orbA, int orbB, int accent) {
            this.id = id;
            this.name = name;
            this.bgTop = bgTop;
            this.bgBottom = bgBottom;
            this.orbA = orbA;
            this.orbB = orbB;
            this.accent = accent;
        }
    }

    private static final List<DesktopTheme> THEMES = new ArrayList<>();
    private static final List<DesktopApp> APPS = new ArrayList<>();

    static {
        THEMES.add(new DesktopTheme(
                "midnight", "Midnight",
                0xFF060B18, 0xFF0F1D3A, 0x553B82F6, 0x4406B6D4, 0xFF38BDF8));
        THEMES.add(new DesktopTheme(
                "aurora", "Aurora",
                0xFF071A1C, 0xFF0D2B2F, 0x5510B981, 0x446366F1, 0xFF34D399));
        THEMES.add(new DesktopTheme(
                "ember", "Ember",
                0xFF1A0D14, 0xFF2B1422, 0x55F97316, 0x44EC4899, 0xFFFB923C));
        THEMES.add(new DesktopTheme(
                "graphite", "Graphite",
                0xFF0C0D12, 0xFF1B1F29, 0x4494A3B8, 0x3364748B, 0xFFE2E8F0));

        APPS.add(new DesktopApp(APP_OS_HUB, "OS Box", "Alirkan UI & Modul", "Sistem",
                0xFF2563EB, 0xFF06B6D4, true));
        APPS.add(new DesktopApp(APP_FILES, "Berkas", "Manajer File Mini", "Sistem",
                0xFF0284C7, 0xFF38BDF8, true));
        APPS.add(new DesktopApp(APP_TERMINAL, "Terminal", "Shell Perintah OS", "Alat",
                0xFF1E293B, 0xFF334155, true));
        APPS.add(new DesktopApp(APP_NOTES, "Catatan", "Teks & Ide Tersimpan", "Produktif",
                0xFFF59E0B, 0xFFD97706, true));
        APPS.add(new DesktopApp(APP_CALC, "Kalkulator", "Hitung Cepat & Riwayat", "Alat",
                0xFF374151, 0xFF111827, false));
        APPS.add(new DesktopApp(APP_MONITOR, "Monitor", "RAM · Baterai · CPU", "Sistem",
                0xFF059669, 0xFF10B981, false));
        APPS.add(new DesktopApp(APP_MEDIA, "Media", "Kontrol & Mini PiP", "Media",
                0xFFE11D48, 0xFFFB7185, false));
        APPS.add(new DesktopApp(APP_NETWORK, "Jaringan", "Wi-Fi & Panel MiFi", "Koneksi",
                0xFF0D9488, 0xFF2DD4BF, false));
        APPS.add(new DesktopApp(APP_GPS, "Fake GPS", "Lokasi Simulasi", "Koneksi",
                0xFF16A34A, 0xFF4ADE80, false));
        APPS.add(new DesktopApp(APP_CLOCK, "Jam", "Stopwatch & Timer", "Alat",
                0xFF4F46E5, 0xFF818CF8, false));
        APPS.add(new DesktopApp(APP_ANDROID_APPS, "Ruang Virtual", "App & Web Container", "Sistem",
                0xFF7C3AED, 0xFFC084FC, true));
        APPS.add(new DesktopApp(APP_AI, "Asisten AI", "Tanya Gemini Live", "AI",
                0xFF4F46E5, 0xFF06B6D4, true));
        APPS.add(new DesktopApp(APP_SETTINGS, "Pengaturan", "Tema & Kontrol OS", "Sistem",
                0xFF475569, 0xFF64748B, false));
    }

    static List<DesktopTheme> getThemes() {
        return THEMES;
    }

    static DesktopTheme getThemeById(String id) {
        for (DesktopTheme t : THEMES) {
            if (t.id.equals(id)) return t;
        }
        return THEMES.get(0);
    }

    static List<DesktopApp> getApps() {
        return APPS;
    }

    static DesktopApp getAppById(String id) {
        for (DesktopApp app : APPS) {
            if (app.id.equals(id)) return app;
        }
        return null;
    }

    static int dp(Context ctx, int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, ctx.getResources().getDisplayMetrics()));
    }

    static GradientDrawable roundRect(Context ctx, int fillColor, int radiusDp, int strokeColor, int strokePx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokePx > 0) {
            gd.setStroke(strokePx, strokeColor);
        }
        return gd;
    }

    static GradientDrawable gradientRect(Context ctx, int startColor, int endColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{startColor, endColor});
        gd.setCornerRadius(dp(ctx, radiusDp));
        return gd;
    }

    static Typeface fontRegular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    static Typeface fontMedium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    static Typeface fontBold() {
        return Typeface.create("sans-serif-medium", Typeface.BOLD);
    }

    static Typeface fontMono() {
        return Typeface.create("monospace", Typeface.NORMAL);
    }

    /**
     * Returns an iOS icon pack drawable when available in res/drawable-nodpi/,
     * falling back to the crisp vector OsIconView for OS-specific tools.
     */
    static View createAppIcon(Context ctx, String appId, int startColor, int endColor) {
        int resId = 0;
        if (APP_FILES.equals(appId)) resId = R.drawable.ic_files;
        else if (APP_NOTES.equals(appId)) resId = R.drawable.ic_notes;
        else if (APP_CALC.equals(appId)) resId = R.drawable.ic_calculator;
        else if (APP_CLOCK.equals(appId)) resId = R.drawable.ic_clock;
        else if (APP_SETTINGS.equals(appId)) resId = R.drawable.ic_settings;
        else if (APP_MEDIA.equals(appId)) resId = R.drawable.ic_music;
        else if (APP_GPS.equals(appId)) resId = R.drawable.ic_maps;
        else if (APP_ANDROID_APPS.equals(appId)) resId = R.drawable.ic_appstore;
        if (resId != 0) {
            android.widget.ImageView iv = new android.widget.ImageView(ctx);
            iv.setImageResource(resId);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            return iv;
        }
        return new OsIconView(ctx, appId, startColor, endColor);
    }

    /** Lightweight custom Canvas wallpaper with subtle grid & atmospheric glow orbs. */
    static final class DesktopWallpaperView extends View {
        private DesktopTheme theme = THEMES.get(0);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastW = -1;
        private int lastH = -1;

        DesktopWallpaperView(Context ctx) {
            super(ctx);
            gridPaint.setColor(0x0CFFFFFF);
            gridPaint.setStrokeWidth(1f);
        }

        void setTheme(DesktopTheme t) {
            this.theme = t;
            this.lastW = -1;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                bgPaint.setShader(new LinearGradient(
                        0, 0, w, h, theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, w, h, bgPaint);

            float rA = Math.max(w, h) * 0.56f;
            orbPaint.setShader(new RadialGradient(
                    w * 0.16f, h * 0.18f, rA,
                    new int[]{theme.orbA, 0x00000000}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(w * 0.16f, h * 0.18f, rA, orbPaint);

            float rB = Math.max(w, h) * 0.52f;
            orbPaint.setShader(new RadialGradient(
                    w * 0.88f, h * 0.72f, rB,
                    new int[]{theme.orbB, 0x00000000}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(w * 0.88f, h * 0.72f, rB, orbPaint);

            float step = dp(getContext(), 34);
            for (float x = step; x < w; x += step) {
                canvas.drawLine(x, 0, x, h, gridPaint);
            }
            for (float y = step; y < h; y += step) {
                canvas.drawLine(0, y, w, y, gridPaint);
            }
        }
    }

    /** Crisp vector squircle app icon rendered on Canvas (no bitmap bloat). */
    static final class OsIconView extends View {
        private final String kind;
        private final int startColor;
        private final int endColor;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private int lastW = -1;

        OsIconView(Context ctx, String kind, int startColor, int endColor) {
            super(ctx);
            this.kind = kind;
            this.startColor = startColor;
            this.endColor = endColor;
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setColor(0x38FFFFFF);
            borderPaint.setStrokeWidth(Math.max(1f, dp(ctx, 1)));
            glyphPaint.setColor(Color.WHITE);
            glyphPaint.setStrokeCap(Paint.Cap.ROUND);
            glyphPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float size = Math.min(w, h);
            float rad = size * 0.27f;

            if (lastW != (int) size) {
                lastW = (int) size;
                bgPaint.setShader(new LinearGradient(
                        0, 0, w, h, startColor, endColor, Shader.TileMode.CLAMP));
            }
            rect.set(1f, 1f, w - 1f, h - 1f);
            canvas.drawRoundRect(rect, rad, rad, bgPaint);
            canvas.drawRoundRect(rect, rad, rad, borderPaint);

            float cx = w / 2f;
            float cy = h / 2f;
            float r = size * 0.24f;
            float stroke = Math.max(2f, size * 0.055f);
            glyphPaint.setStrokeWidth(stroke);
            glyphPaint.setColor(Color.WHITE);

            if (APP_OS_HUB.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.FILL);
                float g = r * 0.18f;
                float b = r * 0.72f;
                rect.set(cx - b - g, cy - b - g, cx - g, cy - g);
                canvas.drawRoundRect(rect, r * 0.2f, r * 0.2f, glyphPaint);
                rect.set(cx + g, cy - b - g, cx + b + g, cy - g);
                canvas.drawRoundRect(rect, r * 0.2f, r * 0.2f, glyphPaint);
                rect.set(cx - b - g, cy + g, cx - g, cy + b + g);
                canvas.drawRoundRect(rect, r * 0.2f, r * 0.2f, glyphPaint);
                glyphPaint.setStyle(Paint.Style.STROKE);
                rect.set(cx + g, cy + g, cx + b + g, cy + b + g);
                canvas.drawRoundRect(rect, r * 0.2f, r * 0.2f, glyphPaint);
            } else if (APP_FILES.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - r * 0.9f, cy - r * 0.55f);
                path.lineTo(cx - r * 0.25f, cy - r * 0.55f);
                path.lineTo(cx - r * 0.02f, cy - r * 0.28f);
                path.lineTo(cx + r * 0.9f, cy - r * 0.28f);
                path.lineTo(cx + r * 0.9f, cy + r * 0.65f);
                path.lineTo(cx - r * 0.9f, cy + r * 0.65f);
                path.close();
                canvas.drawPath(path, glyphPaint);
            } else if (APP_TERMINAL.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                path.reset();
                path.moveTo(cx - r * 0.75f, cy - r * 0.45f);
                path.lineTo(cx - r * 0.15f, cy);
                path.lineTo(cx - r * 0.75f, cy + r * 0.45f);
                canvas.drawPath(path, glyphPaint);
                canvas.drawLine(cx + r * 0.08f, cy + r * 0.45f, cx + r * 0.75f, cy + r * 0.45f, glyphPaint);
            } else if (APP_NOTES.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                rect.set(cx - r * 0.72f, cy - r * 0.82f, cx + r * 0.72f, cy + r * 0.82f);
                canvas.drawRoundRect(rect, r * 0.22f, r * 0.22f, glyphPaint);
                canvas.drawLine(cx - r * 0.4f, cy - r * 0.35f, cx + r * 0.4f, cy - r * 0.35f, glyphPaint);
                canvas.drawLine(cx - r * 0.4f, cy, cx + r * 0.4f, cy, glyphPaint);
                canvas.drawLine(cx - r * 0.4f, cy + r * 0.35f, cx + r * 0.15f, cy + r * 0.35f, glyphPaint);
            } else if (APP_CALC.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                rect.set(cx - r * 0.72f, cy - r * 0.82f, cx + r * 0.72f, cy + r * 0.82f);
                canvas.drawRoundRect(rect, r * 0.22f, r * 0.22f, glyphPaint);
                glyphPaint.setStyle(Paint.Style.FILL);
                rect.set(cx - r * 0.45f, cy - r * 0.55f, cx + r * 0.45f, cy - r * 0.22f);
                canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, glyphPaint);
                float d = r * 0.14f;
                canvas.drawCircle(cx - r * 0.3f, cy + r * 0.12f, d, glyphPaint);
                canvas.drawCircle(cx + r * 0.3f, cy + r * 0.12f, d, glyphPaint);
                canvas.drawCircle(cx - r * 0.3f, cy + r * 0.48f, d, glyphPaint);
                canvas.drawCircle(cx + r * 0.3f, cy + r * 0.48f, d, glyphPaint);
            } else if (APP_MONITOR.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                path.reset();
                path.moveTo(cx - r * 0.9f, cy + r * 0.1f);
                path.lineTo(cx - r * 0.45f, cy + r * 0.1f);
                path.lineTo(cx - r * 0.15f, cy - r * 0.65f);
                path.lineTo(cx + r * 0.2f, cy + r * 0.65f);
                path.lineTo(cx + r * 0.5f, cy + r * 0.1f);
                path.lineTo(cx + r * 0.9f, cy + r * 0.1f);
                canvas.drawPath(path, glyphPaint);
            } else if (APP_MEDIA.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - r * 0.42f, cy - r * 0.62f);
                path.lineTo(cx + r * 0.66f, cy);
                path.lineTo(cx - r * 0.42f, cy + r * 0.62f);
                path.close();
                canvas.drawPath(path, glyphPaint);
            } else if (APP_NETWORK.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                float base = cy + r * 0.55f;
                float r1 = r * 1.15f;
                rect.set(cx - r1, base - r1, cx + r1, base + r1);
                canvas.drawArc(rect, 225f, 90f, false, glyphPaint);
                float r2 = r * 0.72f;
                rect.set(cx - r2, base - r2, cx + r2, base + r2);
                canvas.drawArc(rect, 225f, 90f, false, glyphPaint);
                glyphPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, base - r * 0.08f, stroke * 0.75f, glyphPaint);
            } else if (APP_GPS.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy - r * 0.22f, r * 0.52f, glyphPaint);
                path.reset();
                path.moveTo(cx - r * 0.46f, cy - r * 0.04f);
                path.lineTo(cx + r * 0.46f, cy - r * 0.04f);
                path.lineTo(cx, cy + r * 0.85f);
                path.close();
                canvas.drawPath(path, glyphPaint);
                glyphPaint.setColor(startColor);
                canvas.drawCircle(cx, cy - r * 0.22f, r * 0.2f, glyphPaint);
            } else if (APP_CLOCK.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(cx, cy, r * 0.8f, glyphPaint);
                canvas.drawLine(cx, cy, cx, cy - r * 0.48f, glyphPaint);
                canvas.drawLine(cx, cy, cx + r * 0.36f, cy + r * 0.14f, glyphPaint);
            } else if (APP_ANDROID_APPS.equals(kind)) {
                glyphPaint.setStyle(Paint.Style.FILL);
                float sp = r * 0.58f;
                float d = r * 0.18f;
                for (int row = -1; row <= 1; row++) {
                    for (int col = -1; col <= 1; col++) {
                        canvas.drawCircle(cx + col * sp, cy + row * sp, d, glyphPaint);
                    }
                }
            } else {
                // Settings gear
                glyphPaint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(cx, cy, r * 0.42f, glyphPaint);
                for (int i = 0; i < 6; i++) {
                    double ang = Math.toRadians(i * 60.0);
                    float x1 = cx + (float) Math.cos(ang) * r * 0.55f;
                    float y1 = cy + (float) Math.sin(ang) * r * 0.55f;
                    float x2 = cx + (float) Math.cos(ang) * r * 0.86f;
                    float y2 = cy + (float) Math.sin(ang) * r * 0.86f;
                    canvas.drawLine(x1, y1, x2, y2, glyphPaint);
                }
            }
        }
    }
}
