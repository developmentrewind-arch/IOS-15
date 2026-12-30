package id.pribadi.iphone15launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LauncherActivity extends Activity {

    private static final int ACCENT_COLOR = 0xFF3B82F6;
    private static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_DOCK_PKGS = "dock_packages";

    private static class AppItem {
        String label;
        String packageName;
        String category;
        Bitmap iconBitmap;
    }

    private static class TileHolder {
        ImageView iconView;
        TextView labelView;
    }

    // iOS 4-bar Cellular Signal Indicator
    private static class IosSignalView extends View {
        private static final float[] BAR_RATIOS = new float[] { 0.36f, 0.56f, 0.78f, 1.0f };
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();

        public IosSignalView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float gap = Math.max(2f, w * 0.11f);
            float bw = (w - gap * 3f) / 4f;
            for (int i = 0; i < 4; i++) {
                paint.setColor(i < 3 ? 0xFFFFFFFF : 0x66FFFFFF);
                float bh = h * BAR_RATIOS[i];
                float x = i * (bw + gap);
                bar.set(x, h - bh, x + bw, h);
                canvas.drawRoundRect(bar, bw * 0.4f, bw * 0.4f, paint);
            }
        }
    }

    // iOS Wi-Fi Signal Arcs
    private static class IosWifiView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        public IosWifiView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setColor(0xFFFFFFFF);
            dotPaint.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h * 0.86f;
            arcPaint.setStrokeWidth(Math.max(2.2f, h * 0.13f));

            float r1 = h * 0.72f;
            oval.set(cx - r1, cy - r1, cx + r1, cy + r1);
            canvas.drawArc(oval, 225f, 90f, false, arcPaint);

            float r2 = h * 0.45f;
            oval.set(cx - r2, cy - r2, cx + r2, cy + r2);
            canvas.drawArc(oval, 225f, 90f, false, arcPaint);

            canvas.drawCircle(cx, cy - h * 0.08f, Math.max(2f, h * 0.11f), dotPaint);
        }
    }

    // iOS Horizontal Battery Capsule with Dual-Contrast Percentage
    private static class IosBatteryView extends View {
        private int level = 100;
        private boolean charging = false;
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bodyRect = new RectF();
        private final RectF fillRect = new RectF();
        private final RectF nubRect = new RectF();

        public IosBatteryView(Context context) {
            super(context);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setColor(0xBBFFFFFF);
            borderPaint.setStrokeWidth(2.2f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }

        public void updateBattery(int pct, boolean isCharging) {
            this.level = Math.max(0, Math.min(100, pct));
            this.charging = isCharging;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float nubW = Math.max(3f, w * 0.08f);
            float bodyW = w - nubW - 2f;
            float r = h * 0.30f;

            bodyRect.set(1.5f, 1.5f, bodyW, h - 1.5f);
            fillPaint.setColor(0x44000000);
            canvas.drawRoundRect(bodyRect, r, r, fillPaint);
            canvas.drawRoundRect(bodyRect, r, r, borderPaint);

            nubRect.set(bodyW + 1.5f, h * 0.30f, bodyW + 1.5f + nubW, h * 0.70f);
            fillPaint.setColor(0xAAFFFFFF);
            canvas.drawRoundRect(nubRect, 2f, 2f, fillPaint);

            float pad = 3.0f;
            float maxFill = Math.max(0f, bodyW - pad * 2f);
            float curFill = maxFill * (level / 100f);
            float fillEnd = pad + 0.5f + curFill;
            if (charging) {
                fillPaint.setColor(0xFF34C759);
            } else if (level <= 20) {
                fillPaint.setColor(0xFFFF3B30);
            } else {
                fillPaint.setColor(0xFFFFFFFF);
            }
            fillRect.set(pad + 0.5f, pad + 0.5f, fillEnd, h - pad - 0.5f);
            canvas.drawRoundRect(fillRect, r * 0.65f, r * 0.65f, fillPaint);

            String pctStr = String.valueOf(level);
            textPaint.setTextSize(h * 0.58f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float cy = (h / 2f) - ((fm.ascent + fm.descent) / 2f);
            float tx = bodyW / 2f + 0.5f;

            canvas.save();
            canvas.clipRect(0f, 0f, fillEnd, h);
            textPaint.setColor(0xFF0F172A);
            canvas.drawText(pctStr, tx, cy, textPaint);
            canvas.restore();

            canvas.save();
            canvas.clipRect(fillEnd, 0f, bodyW, h);
            textPaint.setColor(0xFFFFFFFF);
            canvas.drawText(pctStr, tx, cy, textPaint);
            canvas.restore();
        }
    }

    // Crisp Vector Control Center iOS Icons (No generic text boxes)
    private static class CcGlyphView extends View {
        private static final float[] WIFI_ARC_FACTORS = new float[] { 1.1f, 0.72f };
        private final String kind;
        private int glyphColor;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF oval = new RectF();

        public CcGlyphView(Context context, String kind, int color) {
            super(context);
            this.kind = kind;
            this.glyphColor = color;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setGlyphColor(int color) {
            this.glyphColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) * 0.28f;
            p.setColor(glyphColor);

            if ("wifi".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.26f);
                float base = cy + r * 0.55f;
                for (float f : WIFI_ARC_FACTORS) {
                    float rad = r * f;
                    oval.set(cx - rad, base - rad, cx + rad, base + rad);
                    canvas.drawArc(oval, 225f, 90f, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, base - r * 0.1f, r * 0.16f, p);
            } else if ("bluetooth".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.22f);
                path.reset();
                path.moveTo(cx - r * 0.38f, cy - r * 0.38f);
                path.lineTo(cx + r * 0.38f, cy + r * 0.35f);
                path.lineTo(cx, cy + r * 0.78f);
                path.lineTo(cx, cy - r * 0.78f);
                path.lineTo(cx + r * 0.38f, cy - r * 0.35f);
                path.lineTo(cx - r * 0.38f, cy + r * 0.38f);
                canvas.drawPath(path, p);
            } else if ("airplane".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.24f);
                canvas.drawLine(cx - r * 0.75f, cy, cx + r * 0.75f, cy, p);
                canvas.drawLine(cx - r * 0.15f, cy - r * 0.72f, cx + r * 0.22f, cy, p);
                canvas.drawLine(cx - r * 0.15f, cy + r * 0.72f, cx + r * 0.22f, cy, p);
                canvas.drawLine(cx - r * 0.75f, cy - r * 0.3f, cx - r * 0.55f, cy, p);
            } else if ("cellular".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy - r * 0.32f, r * 0.2f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.22f);
                canvas.drawLine(cx, cy - r * 0.15f, cx, cy + r * 0.72f, p);
                oval.set(cx - r * 0.6f, cy - r * 0.9f, cx + r * 0.6f, cy + r * 0.3f);
                canvas.drawArc(oval, 150f, 60f, false, p);
                canvas.drawArc(oval, -30f, 60f, false, p);
            } else if ("torch".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                canvas.drawRect(cx - r * 0.36f, cy - r * 0.65f, cx + r * 0.36f, cy - r * 0.28f, p);
                canvas.drawRect(cx - r * 0.2f, cy - r * 0.25f, cx + r * 0.2f, cy + r * 0.72f, p);
            } else if ("alarm".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.22f);
                canvas.drawCircle(cx, cy + r * 0.05f, r * 0.66f, p);
                canvas.drawLine(cx, cy + r * 0.05f, cx, cy - r * 0.34f, p);
                canvas.drawLine(cx, cy + r * 0.05f, cx + r * 0.3f, cy + r * 0.05f, p);
            } else if ("camera".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.2f);
                oval.set(cx - r * 0.72f, cy - r * 0.45f, cx + r * 0.72f, cy + r * 0.55f);
                canvas.drawRoundRect(oval, r * 0.2f, r * 0.2f, p);
                canvas.drawCircle(cx, cy + r * 0.05f, r * 0.28f, p);
            } else if ("sun".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, r * 0.36f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.16f);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4.0;
                    canvas.drawLine(
                            cx + (float) Math.cos(a) * r * 0.52f,
                            cy + (float) Math.sin(a) * r * 0.52f,
                            cx + (float) Math.cos(a) * r * 0.76f,
                            cy + (float) Math.sin(a) * r * 0.76f, p);
                }
            } else if ("volume".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - r * 0.55f, cy - r * 0.25f);
                path.lineTo(cx - r * 0.2f, cy - r * 0.25f);
                path.lineTo(cx + r * 0.25f, cy - r * 0.6f);
                path.lineTo(cx + r * 0.25f, cy + r * 0.6f);
                path.lineTo(cx - r * 0.2f, cy + r * 0.25f);
                path.lineTo(cx - r * 0.55f, cy + r * 0.25f);
                path.close();
                canvas.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.18f);
                oval.set(cx + r * 0.05f, cy - r * 0.48f, cx + r * 0.68f, cy + r * 0.48f);
                canvas.drawArc(oval, -50f, 100f, false, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.24f);
                canvas.drawCircle(cx, cy, r * 0.52f, p);
                canvas.drawCircle(cx, cy, r * 0.2f, p);
            }
        }
    }

    private final List<AppItem> allInstalled = new ArrayList<>();
    private final List<AppItem> page1Apps = new ArrayList<>();
    private final List<AppItem> page2Apps = new ArrayList<>();
    private final List<AppItem> filteredApps = new ArrayList<>();
    private final List<AppItem> dockList = new ArrayList<>();
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final PathInterpolator iosEase = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private final Typeface iosFontRegular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface iosFontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface iosFontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private PackageManager pm;
    private AudioManager audioManager;
    private SharedPreferences prefs;
    private LinearLayout rootContent;
    private HorizontalScrollView pagerScroll;
    private LinearLayout pagesRow;
    private LinearLayout page1Container;
    private LinearLayout page2Container;
    private LinearLayout appLibraryPage;
    private LinearLayout appLibraryContent;
    private GridView page1Grid;
    private GridView page2Grid;
    private BaseAdapter page1Adapter;
    private BaseAdapter page2Adapter;
    private BaseAdapter searchAdapter;
    private LinearLayout dockContainer;
    private View dot0;
    private View dot1;
    private View dot2;
    private int currentPage = 0;

    // Smart Stack Widget state
    private LinearLayout smartStackCard;
    private TextView smartTopView;
    private TextView smartBigView;
    private TextView smartSubView;
    private int smartStackIdx = 0;
    private int batteryPctCached = 86;

    // Status bar & Dynamic Island
    private TextView statusClockView;
    private TextView widgetCalDayView;
    private TextView widgetCalDateView;
    private IosBatteryView iosBatteryView;
    private LinearLayout dynamicIslandPill;
    private TextView islandTextView;
    private boolean islandExpanded = false;

    // Floating Banner & Sheets
    private LinearLayout notifBanner;
    private TextView notifTitleView;
    private TextView notifBodyView;
    private LinearLayout controlCenterSheet;
    private LinearLayout notifCoverSheet;
    private LinearLayout notifStackContainer;
    private TextView coverClockView;
    private TextView coverDateView;
    private LinearLayout spotlightSheet;
    private EditText searchInput;
    private FrameLayout contextMenuOverlay;
    private LinearLayout contextMenuCard;
    private View brightnessFillView;
    private View volumeFillView;
    private CcGlyphView torchGlyphView;
    private View torchBtnContainer;
    private TextView ccAssistBtn;
    private TextView ccFakeGpsBtn;
    private final FakeGpsManager.StatusListener fakeGpsUiListener = new FakeGpsManager.StatusListener() {
        @Override
        public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
            refreshQuickAssistButtons();
        }
    };
    private int brightnessPct = 75;
    private int volumePct = 60;
    private boolean torchActive = false;
    private GestureDetector verticalGestureDetector;

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadAppsAsync();
        }
    };

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_TIME_TICK.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)) {
                updateClockLabels();
            } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                applyBatteryIntent(intent);
            }
        }
    };

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private int getCutoutSafeTopPadding() {
        int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int sb = resId > 0 ? getResources().getDimensionPixelSize(resId) : dp(28);
        return Math.max(dp(12), sb / 2);
    }

    private void applyBatteryIntent(Intent intent) {
        if (intent == null || iosBatteryView == null) return;
        int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean chg = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = scale > 0 ? Math.round((lvl * 100f) / scale) : lvl;
        batteryPctCached = pct;
        iosBatteryView.updateBattery(pct, chg);
        renderSmartStack();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        pm = getPackageManager();
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) {
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            volumePct = max > 0 ? Math.round((cur * 100f) / max) : 60;
        }

        FrameLayout frame = new FrameLayout(this);

        rootContent = new LinearLayout(this);
        rootContent.setOrientation(LinearLayout.VERTICAL);
        rootContent.setPadding(0, getCutoutSafeTopPadding(), 0, dp(10));

        // 1. iPhone 15 Status Bar
        LinearLayout statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setPadding(dp(18), 0, dp(18), dp(8));

        statusClockView = new TextView(this);
        statusClockView.setTypeface(iosFontBold);
        statusClockView.setLetterSpacing(-0.03f);
        statusClockView.setTextColor(Color.WHITE);
        statusClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusClockView.setShadowLayer(3f, 0f, 1f, 0x88000000);
        statusBar.addView(statusClockView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        dynamicIslandPill = new LinearLayout(this);
        dynamicIslandPill.setOrientation(LinearLayout.HORIZONTAL);
        dynamicIslandPill.setGravity(Gravity.CENTER);
        dynamicIslandPill.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable islandBg = new GradientDrawable();
        islandBg.setColor(0xFF000000);
        islandBg.setCornerRadius(dp(20));
        islandBg.setStroke(1, 0x26FFFFFF);
        dynamicIslandPill.setBackground(islandBg);

        islandTextView = new TextView(this);
        islandTextView.setTypeface(iosFontMedium);
        islandTextView.setTextColor(Color.WHITE);
        islandTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        islandTextView.setText("iPhone 15");
        dynamicIslandPill.addView(islandTextView);

        dynamicIslandPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDynamicIsland();
            }
        });
        statusBar.addView(dynamicIslandPill, new LinearLayout.LayoutParams(dp(96), dp(26)));

        LinearLayout rightStatus = new LinearLayout(this);
        rightStatus.setOrientation(LinearLayout.HORIZONTAL);
        rightStatus.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        IosSignalView sigView = new IosSignalView(this);
        LinearLayout.LayoutParams sigLp = new LinearLayout.LayoutParams(dp(16), dp(11));
        sigLp.rightMargin = dp(5);
        rightStatus.addView(sigView, sigLp);

        IosWifiView wifiView = new IosWifiView(this);
        LinearLayout.LayoutParams wifiLp = new LinearLayout.LayoutParams(dp(14), dp(11));
        wifiLp.rightMargin = dp(5);
        rightStatus.addView(wifiView, wifiLp);

        iosBatteryView = new IosBatteryView(this);
        rightStatus.addView(iosBatteryView, new LinearLayout.LayoutParams(dp(30), dp(14)));
        statusBar.addView(rightStatus, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        rootContent.addView(statusBar);

        notifBanner = new LinearLayout(this);
        notifBanner.setOrientation(LinearLayout.VERTICAL);
        notifBanner.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(0xE8FFFFFF);
        bannerBg.setCornerRadius(dp(20));
        notifBanner.setBackground(bannerBg);

        notifTitleView = new TextView(this);
        notifTitleView.setTypeface(iosFontBold);
        notifTitleView.setTextColor(0xFF0F172A);
        notifTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        notifBodyView = new TextView(this);
        notifBodyView.setTypeface(iosFontRegular);
        notifBodyView.setTextColor(0xFF475569);
        notifBodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        notifBanner.addView(notifTitleView);
        notifBanner.addView(notifBodyView);

        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerParams.setMargins(dp(14), 0, dp(14), dp(6));
        rootContent.addView(notifBanner, bannerParams);

        notifBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!IosNotificationService.isConnected()) {
                    openSafePanel(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                } else {
                    toggleNotificationCover();
                }
            }
        });

        IosNotificationService.setListener(new IosNotificationService.Listener() {
            @Override
            public void onNotificationsUpdated() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refreshNotificationBanner();
                        refreshNotificationCoverList();
                    }
                });
            }
        });
        refreshNotificationBanner();

        // 2. Horizontal iPhone 15 Pager (Page 1 Widgets+Grid | Page 2 Grid | Page 3 App Library)
        final int screenWidth = getResources().getDisplayMetrics().widthPixels;
        pagerScroll = new HorizontalScrollView(this) {
            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (verticalGestureDetector != null) {
                    verticalGestureDetector.onTouchEvent(ev);
                }
                boolean handled = super.onTouchEvent(ev);
                if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                    snapToNearestPage(screenWidth);
                }
                return handled;
            }
        };
        pagerScroll.setHorizontalScrollBarEnabled(false);
        pagerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        pagesRow = new LinearLayout(this);
        pagesRow.setOrientation(LinearLayout.HORIZONTAL);

        // --- PAGE 1 ---
        page1Container = new LinearLayout(this);
        page1Container.setOrientation(LinearLayout.VERTICAL);
        page1Container.setPadding(dp(16), dp(6), dp(16), 0);

        LinearLayout widgetRow = new LinearLayout(this);
        widgetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams wrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrLp.bottomMargin = dp(14);

        // Interactive Smart Stack Widget (Cuaca -> Baterai -> Jam)
        smartStackCard = new LinearLayout(this);
        smartStackCard.setOrientation(LinearLayout.VERTICAL);
        smartStackCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable weatherBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] { 0xEB2B68B8, 0xEB5698E3 });
        weatherBg.setCornerRadius(dp(22));
        smartStackCard.setBackground(weatherBg);

        smartTopView = new TextView(this);
        smartTopView.setTypeface(iosFontMedium);
        smartTopView.setTextColor(0xEEFFFFFF);
        smartTopView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        smartStackCard.addView(smartTopView);

        smartBigView = new TextView(this);
        smartBigView.setTypeface(iosFontBold);
        smartBigView.setLetterSpacing(-0.04f);
        smartBigView.setTextColor(Color.WHITE);
        smartBigView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        smartStackCard.addView(smartBigView);

        smartSubView = new TextView(this);
        smartSubView.setTypeface(iosFontRegular);
        smartSubView.setTextColor(0xDDFFFFFF);
        smartSubView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        smartStackCard.addView(smartSubView);

        smartStackCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                smartStackIdx = (smartStackIdx + 1) % 3;
                renderSmartStack();
            }
        });

        LinearLayout.LayoutParams wCardLp = new LinearLayout.LayoutParams(0, dp(104), 1f);
        wCardLp.rightMargin = dp(8);
        widgetRow.addView(smartStackCard, wCardLp);

        // Right Widget: Apple Calendar Glass Card
        LinearLayout calCard = new LinearLayout(this);
        calCard.setOrientation(LinearLayout.VERTICAL);
        calCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable calBg = new GradientDrawable();
        calBg.setColor(0xECFFFFFF);
        calBg.setCornerRadius(dp(22));
        calCard.setBackground(calBg);

        widgetCalDayView = new TextView(this);
        widgetCalDayView.setTypeface(iosFontBold);
        widgetCalDayView.setTextColor(0xFFFF3B30);
        widgetCalDayView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        calCard.addView(widgetCalDayView);

        widgetCalDateView = new TextView(this);
        widgetCalDateView.setTypeface(iosFontBold);
        widgetCalDateView.setLetterSpacing(-0.04f);
        widgetCalDateView.setTextColor(0xFF0F172A);
        widgetCalDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        calCard.addView(widgetCalDateView);

        TextView calNote = new TextView(this);
        calNote.setTypeface(iosFontRegular);
        calNote.setTextColor(0xFF475569);
        calNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        calNote.setText("Ketuk Widget · Geser Halaman");
        calCard.addView(calNote);

        LinearLayout.LayoutParams cCardLp = new LinearLayout.LayoutParams(0, dp(104), 1f);
        cCardLp.leftMargin = dp(8);
        widgetRow.addView(calCard, cCardLp);

        page1Container.addView(widgetRow, wrLp);

        page1Grid = createAppGridView();
        page1Adapter = new BaseAdapter() {
            @Override
            public int getCount() { return page1Apps.size(); }
            @Override
            public Object getItem(int position) { return page1Apps.get(position); }
            @Override
            public long getItemId(int position) { return position; }
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return bindIconTile(page1Apps.get(position), convertView, true);
            }
        };
        page1Grid.setAdapter(page1Adapter);
        page1Container.addView(page1Grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pagesRow.addView(page1Container, new LinearLayout.LayoutParams(
                screenWidth, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- PAGE 2 ---
        page2Container = new LinearLayout(this);
        page2Container.setOrientation(LinearLayout.VERTICAL);
        page2Container.setPadding(dp(16), dp(6), dp(16), 0);
        page2Grid = createAppGridView();
        page2Adapter = new BaseAdapter() {
            @Override
            public int getCount() { return page2Apps.size(); }
            @Override
            public Object getItem(int position) { return page2Apps.get(position); }
            @Override
            public long getItemId(int position) { return position; }
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return bindIconTile(page2Apps.get(position), convertView, true);
            }
        };
        page2Grid.setAdapter(page2Adapter);
        page2Container.addView(page2Grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pagesRow.addView(page2Container, new LinearLayout.LayoutParams(
                screenWidth, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- PAGE 3: App Library ---
        appLibraryPage = new LinearLayout(this);
        appLibraryPage.setOrientation(LinearLayout.VERTICAL);
        appLibraryPage.setPadding(dp(16), dp(6), dp(16), 0);

        TextView libSearchBar = makeGlassChip("App Library · Ketuk untuk Cari", 0x38FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSpotlight();
            }
        });
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        lsLp.bottomMargin = dp(12);
        appLibraryPage.addView(libSearchBar, lsLp);

        ScrollView libScroll = new ScrollView(this);
        libScroll.setVerticalScrollBarEnabled(false);
        appLibraryContent = new LinearLayout(this);
        appLibraryContent.setOrientation(LinearLayout.VERTICAL);
        libScroll.addView(appLibraryContent);
        appLibraryPage.addView(libScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        pagesRow.addView(appLibraryPage, new LinearLayout.LayoutParams(
                screenWidth, ViewGroup.LayoutParams.MATCH_PARENT));

        pagerScroll.addView(pagesRow);
        rootContent.addView(pagerScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 3. Page Dots + "Cari" Pill
        LinearLayout pageControlsRow = new LinearLayout(this);
        pageControlsRow.setOrientation(LinearLayout.HORIZONTAL);
        pageControlsRow.setGravity(Gravity.CENTER);
        pageControlsRow.setPadding(dp(16), dp(6), dp(16), dp(8));

        dot0 = makePageDot(0);
        dot1 = makePageDot(1);
        dot2 = makePageDot(2);
        pageControlsRow.addView(dot0);
        pageControlsRow.addView(dot1);
        pageControlsRow.addView(dot2);

        TextView searchPill = makeGlassChip("Cari", 0x44FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSpotlight();
            }
        });
        searchPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        searchPill.setPadding(dp(14), dp(5), dp(14), dp(5));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.leftMargin = dp(10);
        pageControlsRow.addView(searchPill, spLp);
        rootContent.addView(pageControlsRow);

        // 4. Frosted Glass iPhone 15 Dock
        dockContainer = new LinearLayout(this);
        dockContainer.setOrientation(LinearLayout.HORIZONTAL);
        dockContainer.setGravity(Gravity.CENTER);
        dockContainer.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(0x5EFFFFFF);
        dockBg.setCornerRadius(dp(28));
        dockBg.setStroke(1, 0x45FFFFFF);
        dockContainer.setBackground(dockBg);

        LinearLayout.LayoutParams dockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockParams.setMargins(dp(12), 0, dp(12), 0);
        rootContent.addView(dockContainer, dockParams);

        // 5. Home Indicator Bar
        LinearLayout barWrap = new LinearLayout(this);
        barWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        barWrap.setPadding(0, dp(10), 0, dp(2));
        View homeBar = new View(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(0xDDFFFFFF);
        barBg.setCornerRadius(dp(4));
        homeBar.setBackground(barBg);
        barWrap.addView(homeBar, new LinearLayout.LayoutParams(dp(124), dp(4)));
        barWrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goToHomePage(0);
            }
        });
        rootContent.addView(barWrap);

        frame.addView(rootContent);
        buildControlCenterOverlay(frame);
        buildNotificationCoverOverlay(frame);
        buildSpotlightOverlay(frame);
        buildHapticContextMenu(frame);
        setContentView(frame);

        setupVerticalGestures();
        updatePageDots(0);
        updateClockLabels();

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addDataScheme("package");
        registerReceiver(packageReceiver, pkgFilter);

        IntentFilter sysFilter = new IntentFilter();
        sysFilter.addAction(Intent.ACTION_TIME_TICK);
        sysFilter.addAction(Intent.ACTION_TIME_CHANGED);
        sysFilter.addAction(Intent.ACTION_BATTERY_CHANGED);
        Intent stickyBattery = registerReceiver(statusReceiver, sysFilter);
        applyBatteryIntent(stickyBattery);

        loadAppsAsync();
    }

    // Real GPU frosted-glass blur on Android 12+ (ColorOS 12.1 OPPO A17)
    private void setBackdropBlur(boolean active) {
        if (rootContent == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (active) {
                rootContent.setRenderEffect(
                        RenderEffect.createBlurEffect(24f, 24f, Shader.TileMode.CLAMP));
            } else {
                rootContent.setRenderEffect(null);
            }
        }
    }

    private void renderSmartStack() {
        if (smartTopView == null || smartBigView == null || smartSubView == null) return;
        Date now = new Date();
        String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now);
        if (smartStackIdx == 0) {
            int hr = Integer.parseInt(new SimpleDateFormat("HH", Locale.getDefault()).format(now));
            smartTopView.setText(hr < 11 ? "Selamat Pagi" : hr < 15 ? "Selamat Siang" : hr < 18 ? "Selamat Sore" : "Selamat Malam");
            smartBigView.setText(timeStr);
            smartSubView.setText("Smart Stack · Ketuk untuk geser");
        } else if (smartStackIdx == 1) {
            smartTopView.setText("Baterai OPPO A17");
            smartBigView.setText(batteryPctCached + "%");
            smartSubView.setText(batteryPctCached <= 20 ? "Daya Rendah · Siaga" : "Status Normal · iOS Ring");
        } else {
            smartTopView.setText("Jakarta · WIB");
            smartBigView.setText(timeStr);
            smartSubView.setText("iPhone 15 Mode · Ringan");
        }
    }

    private View makePageDot(final int idx) {
        View dot = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Color.WHITE);
        dot.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(7), dp(7));
        lp.setMargins(dp(4), 0, dp(4), 0);
        dot.setLayoutParams(lp);
        dot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goToHomePage(idx);
            }
        });
        return dot;
    }

    private void updatePageDots(int active) {
        currentPage = active;
        if (dot0 != null) dot0.setAlpha(active == 0 ? 1f : 0.4f);
        if (dot1 != null) dot1.setAlpha(active == 1 ? 1f : 0.4f);
        if (dot2 != null) dot2.setAlpha(active == 2 ? 1f : 0.4f);
    }

    private void goToHomePage(final int pageIdx) {
        if (pagerScroll == null) return;
        final int pageW = getResources().getDisplayMetrics().widthPixels;
        pagerScroll.post(new Runnable() {
            @Override
            public void run() {
                pagerScroll.smoothScrollTo(pageIdx * pageW, 0);
                updatePageDots(pageIdx);
            }
        });
    }

    private void snapToNearestPage(int pageW) {
        if (pagerScroll == null || pageW <= 0) return;
        int sx = pagerScroll.getScrollX();
        int target = Math.max(0, Math.min(2, Math.round(sx / (float) pageW)));
        goToHomePage(target);
    }

    private GridView createAppGridView() {
        GridView gv = new GridView(this);
        gv.setNumColumns(4);
        gv.setVerticalSpacing(dp(14));
        gv.setHorizontalSpacing(dp(8));
        gv.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gv.setVerticalScrollBarEnabled(false);
        gv.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (verticalGestureDetector != null) {
                    verticalGestureDetector.onTouchEvent(event);
                }
                return false;
            }
        });
        return gv;
    }

    private void setupVerticalGestures() {
        verticalGestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return false;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float dy = e2.getY() - e1.getY();
                float dx = e2.getX() - e1.getX();
                if (Math.abs(dy) <= Math.abs(dx) * 1.25f) return false;

                int screenW = getResources().getDisplayMetrics().widthPixels;
                int screenH = getResources().getDisplayMetrics().heightPixels;

                if (dy > dp(64)) {
                    GridView activeGrid = currentPage == 0 ? page1Grid : currentPage == 1 ? page2Grid : null;
                    boolean atTop = activeGrid == null || activeGrid.getChildCount() == 0
                            || (activeGrid.getFirstVisiblePosition() == 0 && activeGrid.getChildAt(0).getTop() >= 0);
                    if (!atTop) return false;

                    if (e1.getX() > screenW * 0.60f) {
                        toggleControlCenter();
                        return true;
                    } else if (e1.getX() < screenW * 0.40f) {
                        toggleNotificationCover();
                        return true;
                    } else {
                        toggleSpotlight();
                        return true;
                    }
                } else if (dy < -dp(64) && e1.getY() > screenH * 0.80f) {
                    closeAllOverlays();
                    goToHomePage(0);
                    return true;
                }
                return false;
            }
        });
    }

    private void toggleDynamicIsland() {
        if (dynamicIslandPill == null || islandTextView == null) return;
        islandExpanded = !islandExpanded;
        ViewGroup.LayoutParams lp = dynamicIslandPill.getLayoutParams();
        if (islandExpanded) {
            lp.width = dp(208);
            lp.height = dp(34);
            islandTextView.setText("Apple Music · Ketuk Kontrol");
        } else {
            lp.width = dp(96);
            lp.height = dp(26);
            islandTextView.setText("iPhone 15");
        }
        dynamicIslandPill.setLayoutParams(lp);
        if (!islandExpanded) {
            toggleControlCenter();
        }
    }

    private void updateClockLabels() {
        Date now = new Date();
        Locale idLocale = Locale.forLanguageTag("id-ID");
        String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now);
        String dayShort = new SimpleDateFormat("EEE", idLocale).format(now).toUpperCase(idLocale);
        String dateNum = new SimpleDateFormat("d", Locale.getDefault()).format(now);
        String fullDate = new SimpleDateFormat("EEEE, d MMMM", idLocale).format(now);

        if (statusClockView != null) statusClockView.setText(timeStr);
        if (coverClockView != null) coverClockView.setText(timeStr);
        if (coverDateView != null) coverDateView.setText(fullDate);
        if (widgetCalDayView != null) widgetCalDayView.setText(dayShort);
        if (widgetCalDateView != null) widgetCalDateView.setText(dateNum);
        renderSmartStack();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClockLabels();
        refreshNotificationBanner(); refreshNotificationCoverList();
        FakeGpsManager.addListener(fakeGpsUiListener);
        refreshQuickAssistButtons();
    }

    @Override
    protected void onPause() {
        super.onPause();
        FakeGpsManager.removeListener(fakeGpsUiListener);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        FakeGpsManager.removeListener(fakeGpsUiListener);
        try { unregisterReceiver(packageReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(statusReceiver); } catch (Exception ignored) {}
        bgExecutor.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        if (!closeAllOverlays()) {
            goToHomePage(0);
        }
    }

    private boolean closeAllOverlays() {
        boolean any = false;
        if (contextMenuOverlay != null && contextMenuOverlay.getVisibility() == View.VISIBLE) {
            contextMenuOverlay.setVisibility(View.GONE);
            any = true;
        }
        if (controlCenterSheet != null && controlCenterSheet.getVisibility() == View.VISIBLE) {
            animateSheetHide(controlCenterSheet);
            any = true;
        }
        if (notifCoverSheet != null && notifCoverSheet.getVisibility() == View.VISIBLE) {
            animateSheetHide(notifCoverSheet);
            any = true;
        }
        if (spotlightSheet != null && spotlightSheet.getVisibility() == View.VISIBLE) {
            animateSheetHide(spotlightSheet);
            any = true;
        }
        if (any) setBackdropBlur(false);
        return any;
    }

    private void animateSheetShow(View sheet) {
        setBackdropBlur(true);
        sheet.setAlpha(0f);
        sheet.setTranslationY(-dp(28));
        sheet.setVisibility(View.VISIBLE);
        sheet.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(230)
                .setInterpolator(iosEase)
                .start();
    }

    private void animateSheetHide(final View sheet) {
        setBackdropBlur(false);
        sheet.animate()
                .alpha(0f)
                .translationY(-dp(20))
                .setDuration(170)
                .setInterpolator(iosEase)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        sheet.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private TextView makeGlassChip(String text, int bgColor, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setTypeface(iosFontMedium);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(18));
        bg.setStroke(1, 0x33FFFFFF);
        btn.setBackground(bg);
        btn.setOnClickListener(click);
        return btn;
    }

    private FrameLayout makeCcCircleButton(String glyphKind, int bgColor, View.OnClickListener click) {
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(bgColor);
        circle.setBackground(gd);
        CcGlyphView glyph = new CcGlyphView(this, glyphKind, Color.WHITE);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(26), dp(26));
        gp.gravity = Gravity.CENTER;
        circle.addView(glyph, gp);
        circle.setOnClickListener(click);
        return circle;
    }

    private FrameLayout makeCcSquareTile(String glyphKind, View.OnClickListener click) {
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x30FFFFFF);
        gd.setCornerRadius(dp(20));
        gd.setStroke(1, 0x22FFFFFF);
        tile.setBackground(gd);
        CcGlyphView glyph = new CcGlyphView(this, glyphKind, Color.WHITE);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(28), dp(28));
        gp.gravity = Gravity.CENTER;
        tile.addView(glyph, gp);
        tile.setOnClickListener(click);
        return tile;
    }

    private void buildControlCenterOverlay(FrameLayout parent) {
        controlCenterSheet = new LinearLayout(this);
        controlCenterSheet.setOrientation(LinearLayout.VERTICAL);
        controlCenterSheet.setBackgroundColor(0xAA0B1220);
        controlCenterSheet.setPadding(dp(20), dp(42), dp(20), dp(22));
        controlCenterSheet.setClickable(true);
        controlCenterSheet.setFocusable(true);
        controlCenterSheet.setVisibility(View.GONE);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setTypeface(iosFontBold);
        title.setText("Pusat Kontrol");
        title.setTextColor(0xDDFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        headerRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(makeGlassChip("Tutup", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                animateSheetHide(controlCenterSheet);
            }
        }));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = dp(18);
        controlCenterSheet.addView(headerRow, hLp);

        // Top Row: Authentic 2x2 Circular Connectivity Card + Now Playing Card
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(14);

        LinearLayout connBlock = new LinearLayout(this);
        connBlock.setOrientation(LinearLayout.VERTICAL);
        connBlock.setGravity(Gravity.CENTER);
        connBlock.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable cardBg1 = new GradientDrawable();
        cardBg1.setColor(0x2DFFFFFF);
        cardBg1.setCornerRadius(dp(26));
        cardBg1.setStroke(1, 0x22FFFFFF);
        connBlock.setBackground(cardBg1);

        LinearLayout cRow1 = new LinearLayout(this);
        cRow1.setGravity(Gravity.CENTER);
        LinearLayout cRow2 = new LinearLayout(this);
        cRow2.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams circleLp = new LinearLayout.LayoutParams(dp(50), dp(50));
        circleLp.setMargins(dp(6), dp(5), dp(6), dp(5));

        cRow1.addView(makeCcCircleButton("airplane", 0xFFFF9500, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(Settings.ACTION_AIRPLANE_MODE_SETTINGS); }
        }), circleLp);
        cRow1.addView(makeCcCircleButton("cellular", 0xFF34C759, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(Settings.ACTION_DATA_ROAMING_SETTINGS); }
        }), circleLp);
        cRow2.addView(makeCcCircleButton("wifi", ACCENT_COLOR, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSafePanel(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
            }
        }), circleLp);
        cRow2.addView(makeCcCircleButton("bluetooth", ACCENT_COLOR, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(Settings.ACTION_BLUETOOTH_SETTINGS); }
        }), circleLp);

        connBlock.addView(cRow1);
        connBlock.addView(cRow2);
        LinearLayout.LayoutParams leftHalf = new LinearLayout.LayoutParams(0, dp(148), 1f);
        leftHalf.rightMargin = dp(7);
        topRow.addView(connBlock, leftHalf);

        LinearLayout mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.VERTICAL);
        mediaCard.setGravity(Gravity.CENTER);
        mediaCard.setPadding(dp(12), dp(14), dp(12), dp(14));
        GradientDrawable cardBg2 = new GradientDrawable();
        cardBg2.setColor(0x2DFFFFFF);
        cardBg2.setCornerRadius(dp(26));
        cardBg2.setStroke(1, 0x22FFFFFF);
        mediaCard.setBackground(cardBg2);

        TextView musicLbl = new TextView(this);
        musicLbl.setTypeface(iosFontBold);
        musicLbl.setText("Apple Music");
        musicLbl.setTextColor(Color.WHITE);
        musicLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mediaCard.addView(musicLbl);

        TextView musicSub = new TextView(this);
        musicSub.setTypeface(iosFontRegular);
        musicSub.setText("Media OPPO A17");
        musicSub.setTextColor(0xAAFFFFFF);
        musicSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msLp.bottomMargin = dp(16);
        mediaCard.addView(musicSub, msLp);

        LinearLayout mediaBtns = new LinearLayout(this);
        mediaBtns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        mbLp.setMargins(dp(4), 0, dp(4), 0);
        mediaBtns.addView(makeGlassChip("▶ II", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }
        }), mbLp);
        mediaBtns.addView(makeGlassChip("⏭", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); }
        }), mbLp);
        mediaCard.addView(mediaBtns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams rightHalf = new LinearLayout.LayoutParams(0, dp(148), 1f);
        rightHalf.leftMargin = dp(7);
        topRow.addView(mediaCard, rightHalf);
        controlCenterSheet.addView(topRow, topLp);

        // Middle Row: Smooth Draggable Brightness & Volume Vertical Pill Sliders + 4 Vector Tiles
        LinearLayout midRow = new LinearLayout(this);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(152));
        midLp.bottomMargin = dp(18);

        brightnessFillView = new View(this);
        FrameLayout brightBar = makeDraggableSlider("sun", brightnessFillView, brightnessPct, true);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sbLp.rightMargin = dp(7);
        midRow.addView(brightBar, sbLp);

        volumeFillView = new View(this);
        FrameLayout volBar = makeDraggableSlider("volume", volumeFillView, volumePct, false);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        svLp.setMargins(dp(7), 0, dp(7), 0);
        midRow.addView(volBar, svLp);

        LinearLayout toolsCol = new LinearLayout(this);
        toolsCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tRow1 = new LinearLayout(this);
        LinearLayout tRow2 = new LinearLayout(this);
        LinearLayout.LayoutParams tCell = new LinearLayout.LayoutParams(0, dp(70), 1f);
        tCell.setMargins(dp(5), dp(3), dp(5), dp(3));

        FrameLayout torchTile = new FrameLayout(this);
        GradientDrawable tgd = new GradientDrawable();
        tgd.setColor(0x30FFFFFF);
        tgd.setCornerRadius(dp(20));
        tgd.setStroke(1, 0x22FFFFFF);
        torchTile.setBackground(tgd);
        torchGlyphView = new CcGlyphView(this, "torch", Color.WHITE);
        FrameLayout.LayoutParams tgp = new FrameLayout.LayoutParams(dp(28), dp(28));
        tgp.gravity = Gravity.CENTER;
        torchTile.addView(torchGlyphView, tgp);
        torchBtnContainer = torchTile;
        torchTile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleTorch(); }
        });

        tRow1.addView(torchTile, tCell);
        tRow1.addView(makeCcSquareTile("alarm", new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(AlarmClock.ACTION_SHOW_ALARMS); }
        }), tCell);
        tRow2.addView(makeCcSquareTile("camera", new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA); }
        }), tCell);
        tRow2.addView(makeCcSquareTile("settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(Settings.ACTION_SETTINGS); }
        }), tCell);

        toolsCol.addView(tRow1);
        toolsCol.addView(tRow2);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2f);
        tcLp.leftMargin = dp(7);
        midRow.addView(toolsCol, tcLp);
        controlCenterSheet.addView(midRow, midLp);

        // Quick shortcuts for Launcher & Lock Screen preview
        LinearLayout bottomActions = new LinearLayout(this);
        LinearLayout.LayoutParams baLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        baLp.setMargins(dp(4), 0, dp(4), 0);
        bottomActions.addView(makeGlassChip("Layar Kunci iOS", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleNotificationCover(); }
        }), baLp);
        bottomActions.addView(makeGlassChip("Launcher Utama", 0x44007AFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(Settings.ACTION_HOME_SETTINGS); }
        }), baLp);
        controlCenterSheet.addView(bottomActions);

        // Quick Assist Shortcut Row (Accessibility / Mini Video PiP / Fake GPS)
        LinearLayout assistCard = new LinearLayout(this);
        assistCard.setOrientation(LinearLayout.VERTICAL);
        assistCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable acBg = new GradientDrawable();
        acBg.setColor(0x28FFFFFF);
        acBg.setCornerRadius(dp(22));
        acBg.setStroke(1, 0x22FFFFFF);
        assistCard.setBackground(acBg);

        TextView assistTitle = new TextView(this);
        assistTitle.setTypeface(iosFontBold);
        assistTitle.setText("Pintasan Aksesibilitas (Volume · PiP · GPS · MiFi)");
        assistTitle.setTextColor(0xEEFFFFFF);
        assistTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.bottomMargin = dp(8);
        assistCard.addView(assistTitle, atLp);

        LinearLayout assistRow1 = new LinearLayout(this);
        assistRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arItem = new LinearLayout.LayoutParams(0, dp(48), 1f);
        arItem.setMargins(dp(3), 0, dp(3), 0);

        ccAssistBtn = makeGlassChip("Aksesibilitas", 0x44007AFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (QuickAssistAccessibilityService.isConnected()) {
                    animateSheetHide(controlCenterSheet);
                    QuickAssistAccessibilityService.toggleMenuIfRunning();
                } else {
                    openSafePanel(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                }
            }
        });
        assistRow1.addView(ccAssistBtn, arItem);

        assistRow1.addView(makeGlassChip("Mini PiP", 0x551E3A8A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VideoPlaybackDetector.DetectedSession detected =
                        VideoPlaybackDetector.detectBestSession(
                                LauncherActivity.this,
                                QuickAssistAccessibilityService.getCurrentForegroundPackage());
                if (detected != null && QuickAssistAccessibilityService.isConnected()) {
                    animateSheetHide(controlCenterSheet);
                    QuickAssistAccessibilityService.triggerAutoPipIfRunning();
                } else {
                    startActivity(new Intent(LauncherActivity.this, MiniVideoPipActivity.class));
                }
            }
        }), arItem);

        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.bottomMargin = dp(6);
        assistCard.addView(assistRow1, r1Lp);

        LinearLayout assistRow2 = new LinearLayout(this);
        assistRow2.setOrientation(LinearLayout.HORIZONTAL);

        ccFakeGpsBtn = makeGlassChip("GPS OFF", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(LauncherActivity.this, FakeGpsConfigActivity.class);
                startActivity(i);
            }
        });
        assistRow2.addView(ccFakeGpsBtn, arItem);

        assistRow2.addView(makeGlassChip("Net / MiFi", 0x550F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(LauncherActivity.this, NetworkMifiActivity.class));
            }
        }), arItem);
        assistCard.addView(assistRow2);

        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.topMargin = dp(12);
        controlCenterSheet.addView(assistCard, acLp);
        refreshQuickAssistButtons();

        parent.addView(controlCenterSheet);
    }

    private void refreshQuickAssistButtons() {
        if (ccAssistBtn != null) {
            boolean accOn = QuickAssistAccessibilityService.isConnected();
            ccAssistBtn.setText(accOn ? "Pintasan: ON" : "Aktifkan");
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(accOn ? 0xCC16A34A : 0x66007AFF);
            bg.setCornerRadius(dp(18));
            bg.setStroke(1, 0x33FFFFFF);
            ccAssistBtn.setBackground(bg);
        }
        if (ccFakeGpsBtn != null) {
            boolean gpsOn = FakeGpsManager.isEnabled(this);
            ccFakeGpsBtn.setText(gpsOn ? "GPS: ON" : "GPS: OFF");
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(gpsOn ? 0xCC16A34A : 0x33FFFFFF);
            bg.setCornerRadius(dp(18));
            bg.setStroke(1, 0x33FFFFFF);
            ccFakeGpsBtn.setBackground(bg);
        }
    }

    private FrameLayout makeDraggableSlider(
            String glyphKind,
            final View fillView,
            int initialPct,
            final boolean isBrightness) {
        final FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x2DFFFFFF);
        bg.setCornerRadius(dp(26));
        bg.setStroke(1, 0x22FFFFFF);
        box.setBackground(bg);
        box.setClipToOutline(true);

        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(0xECFFFFFF);
        fillBg.setCornerRadius(dp(22));
        fillView.setBackground(fillBg);

        FrameLayout.LayoutParams fLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp(152) * (initialPct / 100f)));
        fLp.gravity = Gravity.BOTTOM;
        box.addView(fillView, fLp);

        CcGlyphView glyph = new CcGlyphView(this, glyphKind, 0xFF0F172A);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(26), dp(26));
        gp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        gp.bottomMargin = dp(14);
        box.addView(glyph, gp);

        box.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
                    float h = v.getHeight() > 0 ? v.getHeight() : dp(152);
                    float ratio = 1f - (event.getY() / h);
                    int pct = Math.max(8, Math.min(100, Math.round(ratio * 100f)));
                    updateVerticalFill(fillView, pct, h);
                    if (isBrightness) {
                        brightnessPct = pct;
                        applyScreenBrightness(pct);
                    } else {
                        volumePct = pct;
                        if (audioManager != null) {
                            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            int target = Math.max(0, Math.min(max, Math.round((pct / 100f) * max)));
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                        }
                    }
                    return true;
                }
                return false;
            }
        });
        return box;
    }

    private void updateVerticalFill(View fillView, int pct, float totalH) {
        if (fillView == null) return;
        ViewGroup.LayoutParams lp = fillView.getLayoutParams();
        lp.height = Math.round(totalH * (pct / 100f));
        fillView.setLayoutParams(lp);
    }

    private void applyScreenBrightness(int pct) {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = Math.max(0.12f, pct / 100f);
            getWindow().setAttributes(lp);
        } catch (Exception ignored) {}
    }

    private void dispatchMediaKey(int keyCode) {
        if (audioManager == null) return;
        try {
            audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
            audioManager.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
        } catch (Exception ignored) {}
    }

    private void buildNotificationCoverOverlay(FrameLayout parent) {
        notifCoverSheet = new LinearLayout(this);
        notifCoverSheet.setOrientation(LinearLayout.VERTICAL);
        notifCoverSheet.setBackgroundColor(0xAA0A1120);
        notifCoverSheet.setPadding(dp(18), dp(40), dp(18), dp(20));
        notifCoverSheet.setClickable(true);
        notifCoverSheet.setFocusable(true);
        notifCoverSheet.setVisibility(View.GONE);

        LinearLayout topLock = new LinearLayout(this);
        topLock.setOrientation(LinearLayout.VERTICAL);
        topLock.setGravity(Gravity.CENTER_HORIZONTAL);

        coverDateView = new TextView(this);
        coverDateView.setTypeface(iosFontMedium);
        coverDateView.setTextColor(0xDDFFFFFF);
        coverDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        topLock.addView(coverDateView);

        coverClockView = new TextView(this);
        coverClockView.setTypeface(iosFontBold);
        coverClockView.setLetterSpacing(-0.04f);
        coverClockView.setTextColor(Color.WHITE);
        coverClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 66);
        topLock.addView(coverClockView);

        notifCoverSheet.addView(topLock);

        LinearLayout barBtns = new LinearLayout(this);
        barBtns.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.setMargins(0, dp(10), 0, dp(10));

        TextView headLbl = new TextView(this);
        headLbl.setTypeface(iosFontBold);
        headLbl.setText("Notifikasi");
        headLbl.setTextColor(Color.WHITE);
        headLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        barBtns.addView(headLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        barBtns.addView(makeGlassChip("Bersihkan", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                IosNotificationService.clearAll(); refreshNotificationCoverList();
            }
        }));
        notifCoverSheet.addView(barBtns, bbLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        notifStackContainer = new LinearLayout(this);
        notifStackContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(notifStackContainer);
        notifCoverSheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomRow.addView(makeCcCircleButton("torch", 0x55000000, new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleTorch(); }
        }), new LinearLayout.LayoutParams(dp(48), dp(48)));
        View midSpacer = new View(this);
        bottomRow.addView(midSpacer, new LinearLayout.LayoutParams(0, dp(1), 1f));
        bottomRow.addView(makeGlassChip("Usap / Tutup", 0x44FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { animateSheetHide(notifCoverSheet); }
        }));
        View midSpacer2 = new View(this);
        bottomRow.addView(midSpacer2, new LinearLayout.LayoutParams(0, dp(1), 1f));
        bottomRow.addView(makeCcCircleButton("camera", 0x55000000, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openSafePanel(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA); }
        }), new LinearLayout.LayoutParams(dp(48), dp(48)));
        notifCoverSheet.addView(bottomRow);

        parent.addView(notifCoverSheet);
    }

    private void refreshNotificationCoverList() {
        if (notifStackContainer == null) return;
        notifStackContainer.removeAllViews();
        if (!IosNotificationService.isConnected()) {
            TextView prompt = makeGlassChip("Ketuk untuk Aktifkan Akses Notifikasi iPhone 15", 0x66007AFF, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openSafePanel(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                }
            });
            notifStackContainer.addView(prompt);
            return;
        }
        List<IosNotificationService.NotifItem> items = IosNotificationService.getItems();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setTypeface(iosFontRegular);
            empty.setText("Tidak ada notifikasi baru");
            empty.setTextColor(0xBBFFFFFF);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(32), 0, dp(32));
            notifStackContainer.addView(empty);
            return;
        }
        for (final IosNotificationService.NotifItem item : items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xEBFFFFFF);
            bg.setCornerRadius(dp(22));
            card.setBackground(bg);

            TextView top = new TextView(this);
            top.setTypeface(iosFontBold);
            top.setTextColor(0xFF0F172A);
            top.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            top.setText(item.appName + (item.title.isEmpty() ? "" : " · " + item.title));
            card.addView(top);

            if (!item.text.isEmpty()) {
                TextView body = new TextView(this);
                body.setTypeface(iosFontRegular);
                body.setTextColor(0xFF334155);
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                body.setText(item.text);
                card.addView(body);
            }

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchPackage(item.packageName, v);
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            notifStackContainer.addView(card, lp);
        }
    }

    private void buildSpotlightOverlay(FrameLayout parent) {
        spotlightSheet = new LinearLayout(this);
        spotlightSheet.setOrientation(LinearLayout.VERTICAL);
        spotlightSheet.setBackgroundColor(0xAA0B1220);
        spotlightSheet.setPadding(dp(16), dp(38), dp(16), dp(20));
        spotlightSheet.setClickable(true);
        spotlightSheet.setFocusable(true);
        spotlightSheet.setVisibility(View.GONE);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        searchInput = new EditText(this);
        searchInput.setTypeface(iosFontRegular);
        searchInput.setHint("Cari aplikasi di iPhone 15...");
        searchInput.setHintTextColor(0xAAFFFFFF);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        searchInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(0x33FFFFFF);
        inputBg.setCornerRadius(dp(16));
        searchInput.setBackground(inputBg);

        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ip.rightMargin = dp(8);
        topBar.addView(searchInput, ip);
        topBar.addView(makeGlassChip("Batal", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) { animateSheetHide(spotlightSheet); }
        }));
        spotlightSheet.addView(topBar);

        GridView searchGrid = new GridView(this);
        searchGrid.setNumColumns(4);
        searchGrid.setVerticalSpacing(dp(14));
        searchGrid.setHorizontalSpacing(dp(8));
        searchGrid.setPadding(0, dp(16), 0, 0);
        searchAdapter = new BaseAdapter() {
            @Override
            public int getCount() { return filteredApps.size(); }
            @Override
            public Object getItem(int position) { return filteredApps.get(position); }
            @Override
            public long getItemId(int position) { return position; }
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return bindIconTile(filteredApps.get(position), convertView, true);
            }
        };
        searchGrid.setAdapter(searchAdapter);
        spotlightSheet.addView(searchGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterSearch(s != null ? s.toString() : "");
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        parent.addView(spotlightSheet);
    }

    private void buildHapticContextMenu(FrameLayout parent) {
        contextMenuOverlay = new FrameLayout(this);
        contextMenuOverlay.setBackgroundColor(0x88000000);
        contextMenuOverlay.setClickable(true);
        contextMenuOverlay.setVisibility(View.GONE);
        contextMenuOverlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                contextMenuOverlay.setVisibility(View.GONE);
                setBackdropBlur(false);
            }
        });

        contextMenuCard = new LinearLayout(this);
        contextMenuCard.setOrientation(LinearLayout.VERTICAL);
        contextMenuCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE1E293B);
        bg.setCornerRadius(dp(24));
        bg.setStroke(1, 0x33FFFFFF);
        contextMenuCard.setBackground(bg);

        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                dp(264), ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.CENTER;
        contextMenuOverlay.addView(contextMenuCard, cp);
        parent.addView(contextMenuOverlay);
    }

    private void showHapticMenu(final AppItem item) {
        if (contextMenuOverlay == null || contextMenuCard == null) return;
        setBackdropBlur(true);
        contextMenuCard.removeAllViews();

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView preview = new ImageView(this);
        preview.setImageBitmap(item.iconBitmap);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        pvLp.rightMargin = dp(12);
        header.addView(preview, pvLp);

        TextView name = new TextView(this);
        name.setTypeface(iosFontBold);
        name.setText(item.label);
        name.setTextColor(Color.WHITE);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        header.addView(name);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = dp(12);
        contextMenuCard.addView(header, hLp);

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        btnLp.bottomMargin = dp(6);

        contextMenuCard.addView(makeGlassChip("Buka Aplikasi", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                contextMenuOverlay.setVisibility(View.GONE);
                setBackdropBlur(false);
                launchPackage(item.packageName, null);
            }
        }), btnLp);

        contextMenuCard.addView(makeGlassChip("Pasang ke Dock Bawah", 0x33007AFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                contextMenuOverlay.setVisibility(View.GONE);
                setBackdropBlur(false);
                pinPackageToDock(item.packageName);
            }
        }), btnLp);

        contextMenuCard.addView(makeGlassChip("Info Aplikasi", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                contextMenuOverlay.setVisibility(View.GONE);
                setBackdropBlur(false);
                try {
                    Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    details.setData(Uri.parse("package:" + item.packageName));
                    startActivity(details);
                } catch (Exception ignored) {}
            }
        }), btnLp);

        contextMenuCard.addView(makeGlassChip("Setelan Gestur & Tema OPPO", 0x22FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                contextMenuOverlay.setVisibility(View.GONE);
                setBackdropBlur(false);
                openSafePanel(Settings.ACTION_SETTINGS);
            }
        }), btnLp);

        contextMenuOverlay.setVisibility(View.VISIBLE);
    }

    private void pinPackageToDock(String pkg) {
        String saved = prefs.getString(KEY_DOCK_PKGS, "");
        List<String> list = new ArrayList<>();
        if (!saved.isEmpty()) {
            list.addAll(Arrays.asList(saved.split(",")));
        } else {
            for (AppItem d : dockList) list.add(d.packageName);
        }
        list.remove(pkg);
        list.add(0, pkg);
        while (list.size() > 4) list.remove(list.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(list.get(i));
        }
        prefs.edit().putString(KEY_DOCK_PKGS, sb.toString()).apply();
        loadAppsAsync();
    }

    private void filterSearch(String query) {
        filteredApps.clear();
        String q = query.trim().toLowerCase(Locale.getDefault());
        for (AppItem item : allInstalled) {
            if (q.isEmpty() || item.label.toLowerCase(Locale.getDefault()).contains(q)) {
                filteredApps.add(item);
            }
        }
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
    }

    private void toggleControlCenter() {
        if (controlCenterSheet == null) return;
        if (notifCoverSheet != null) notifCoverSheet.setVisibility(View.GONE);
        if (spotlightSheet != null) spotlightSheet.setVisibility(View.GONE);
        if (controlCenterSheet.getVisibility() == View.VISIBLE) {
            animateSheetHide(controlCenterSheet);
        } else {
            animateSheetShow(controlCenterSheet);
        }
    }

    private void toggleNotificationCover() {
        if (notifCoverSheet == null) return;
        if (controlCenterSheet != null) controlCenterSheet.setVisibility(View.GONE);
        if (spotlightSheet != null) spotlightSheet.setVisibility(View.GONE);
        refreshNotificationCoverList();
        if (notifCoverSheet.getVisibility() == View.VISIBLE) {
            animateSheetHide(notifCoverSheet);
        } else {
            animateSheetShow(notifCoverSheet);
        }
    }

    private void toggleSpotlight() {
        if (spotlightSheet == null) return;
        if (controlCenterSheet != null) controlCenterSheet.setVisibility(View.GONE);
        if (notifCoverSheet != null) notifCoverSheet.setVisibility(View.GONE);
        boolean open = spotlightSheet.getVisibility() != View.VISIBLE;
        if (open) {
            if (searchInput != null) {
                searchInput.setText("");
                filterSearch("");
            }
            animateSheetShow(spotlightSheet);
        } else {
            animateSheetHide(spotlightSheet);
        }
    }

    private void openSafePanel(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {}
        }
    }

    private void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                Boolean hasFlash = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    torchActive = !torchActive;
                    cm.setTorchMode(id, torchActive);
                    if (torchBtnContainer != null && torchGlyphView != null) {
                        GradientDrawable gd = new GradientDrawable();
                        gd.setColor(torchActive ? Color.WHITE : 0x30FFFFFF);
                        gd.setCornerRadius(dp(20));
                        gd.setStroke(1, 0x22FFFFFF);
                        torchBtnContainer.setBackground(gd);
                        torchGlyphView.setGlyphColor(torchActive ? 0xFF0F172A : Color.WHITE);
                    }
                    break;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void refreshNotificationBanner() {
        if (notifBanner == null) return;
        if (!IosNotificationService.isConnected()) {
            notifBanner.setVisibility(View.VISIBLE);
            notifTitleView.setText("Aktifkan Notifikasi iPhone 15");
            notifBodyView.setText("Ketuk di sini untuk memberi Akses Notifikasi.");
            return;
        }
        List<IosNotificationService.NotifItem> items = IosNotificationService.getItems();
        if (items.isEmpty()) {
            notifBanner.setVisibility(View.GONE);
        } else {
            IosNotificationService.NotifItem latest = items.get(0);
            notifBanner.setVisibility(View.VISIBLE);
            notifTitleView.setText(latest.appName + (latest.title.isEmpty() ? "" : " · " + latest.title));
            notifBodyView.setText(latest.text);
        }
    }

    private void launchPackage(String pkg, View sourceView) {
        try {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null) {
                if (sourceView != null) {
                    Bundle opts = ActivityOptions.makeScaleUpAnimation(
                            sourceView, 0, 0, sourceView.getWidth(), sourceView.getHeight()).toBundle();
                    startActivity(launch, opts);
                } else {
                    startActivity(launch);
                }
            }
        } catch (Exception ignored) {}
    }

    private View bindIconTile(final AppItem item, View convertView, boolean showLabel) {
        LinearLayout tile;
        TileHolder holder;
        int iconSize = dp(50);

        if (convertView instanceof LinearLayout && convertView.getTag() instanceof TileHolder) {
            tile = (LinearLayout) convertView;
            holder = (TileHolder) tile.getTag();
        } else {
            tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(2), dp(2), dp(2), dp(2));

            holder = new TileHolder();
            holder.iconView = new ImageView(this);
            tile.addView(holder.iconView, new LinearLayout.LayoutParams(iconSize, iconSize));

            if (showLabel && true) {
                holder.labelView = new TextView(this);
                holder.labelView.setTypeface(iosFontMedium);
                holder.labelView.setTextColor(Color.WHITE);
                holder.labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                holder.labelView.setSingleLine(true);
                holder.labelView.setGravity(Gravity.CENTER);
                holder.labelView.setShadowLayer(4f, 0f, 1.5f, 0xAA000000);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(4);
                tile.addView(holder.labelView, lp);
            }
            tile.setTag(holder);
        }

        holder.iconView.setImageBitmap(item.iconBitmap);
        if (holder.labelView != null) {
            holder.labelView.setText(item.label);
        }

        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                v.animate().scaleX(0.91f).scaleY(0.91f).setDuration(85).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        v.setScaleX(1f);
                        v.setScaleY(1f);
                        launchPackage(item.packageName, v);
                    }
                }).start();
            }
        });

        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showHapticMenu(item);
                return true;
            }
        });

        return tile;
    }

    private String classifyCategory(String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        if (p.contains("whatsapp") || p.contains("instagram") || p.contains("tiktok")
                || p.contains("facebook") || p.contains("telegram") || p.contains("mms")
                || p.contains("messaging") || p.contains("dialer") || p.contains("contacts")) {
            return "Sosial & Pesan";
        }
        if (p.contains("camera") || p.contains("gallery") || p.contains("photos")
                || p.contains("music") || p.contains("youtube") || p.contains("spotify")
                || p.contains("video")) {
            return "Media & Foto";
        }
        return "Alat & Utilitas";
    }

    private void rebuildAppLibraryUI() {
        if (appLibraryContent == null) return;
        appLibraryContent.removeAllViews();
        String[] cats = new String[] { "Sosial & Pesan", "Media & Foto", "Alat & Utilitas" };
        for (String cat : cats) {
            List<AppItem> group = new ArrayList<>();
            for (AppItem a : allInstalled) {
                if (cat.equals(a.category)) group.add(a);
            }
            if (group.isEmpty()) continue;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0x3CFFFFFF);
            bg.setCornerRadius(dp(24));
            bg.setStroke(1, 0x33FFFFFF);
            card.setBackground(bg);

            TextView title = new TextView(this);
            title.setTypeface(iosFontBold);
            title.setText(cat + " (" + group.size() + ")");
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.bottomMargin = dp(10);
            card.addView(title, tLp);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            int maxShow = Math.min(4, group.size());
            for (int i = 0; i < maxShow; i++) {
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                row.addView(bindIconTile(group.get(i), null, true), cLp);
            }
            card.addView(row);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(12);
            appLibraryContent.addView(card, cardLp);
        }
    }

    private void loadAppsAsync() {
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<AppItem> loadedAll = new ArrayList<>();
                final List<AppItem> loadedRest = new ArrayList<>();
                final List<AppItem> loadedDock = new ArrayList<>();

                String savedDockRaw = prefs != null ? prefs.getString(KEY_DOCK_PKGS, "") : "";
                List<String> savedDockList = savedDockRaw.isEmpty()
                        ? new ArrayList<String>()
                        : Arrays.asList(savedDockRaw.split(","));

                Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);

                Collections.sort(resolved, new Comparator<ResolveInfo>() {
                    @Override
                    public int compare(ResolveInfo a, ResolveInfo b) {
                        return a.loadLabel(pm).toString()
                                .compareToIgnoreCase(b.loadLabel(pm).toString());
                    }
                });

                for (ResolveInfo info : resolved) {
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(getPackageName())) continue;

                    AppItem item = new AppItem();
                    item.packageName = pkg;
                    item.label = info.loadLabel(pm).toString();
                    item.category = classifyCategory(pkg);
                    item.iconBitmap = resolveSquircleIcon(pkg, info.loadIcon(pm));
                    loadedAll.add(item);

                    boolean isDockMatch = !savedDockList.isEmpty()
                            ? savedDockList.contains(pkg)
                            : (pkg.contains("dialer") || pkg.contains("contacts")
                                || pkg.contains("chrome") || pkg.contains("browser")
                                || pkg.contains("mms") || pkg.contains("messaging")
                                || pkg.contains("camera"));

                    if (loadedDock.size() < 4 && isDockMatch) {
                        loadedDock.add(item);
                    } else {
                        loadedRest.add(item);
                    }
                }

                while (loadedDock.size() < 4 && !loadedRest.isEmpty()) {
                    loadedDock.add(loadedRest.remove(0));
                }

                final int page1Limit = 4 * 3;
                final List<AppItem> p1 = new ArrayList<>();
                final List<AppItem> p2 = new ArrayList<>();
                for (int i = 0; i < loadedRest.size(); i++) {
                    if (i < page1Limit) p1.add(loadedRest.get(i));
                    else p2.add(loadedRest.get(i));
                }

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        allInstalled.clear();
                        allInstalled.addAll(loadedAll);
                        page1Apps.clear();
                        page1Apps.addAll(p1);
                        page2Apps.clear();
                        page2Apps.addAll(p2);
                        dockList.clear();
                        dockList.addAll(loadedDock);
                        filteredApps.clear();
                        filteredApps.addAll(loadedAll);

                        if (page1Adapter != null) page1Adapter.notifyDataSetChanged();
                        if (page2Adapter != null) page2Adapter.notifyDataSetChanged();
                        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
                        rebuildAppLibraryUI();

                        if (dockContainer != null) {
                            dockContainer.removeAllViews();
                            for (AppItem item : dockList) {
                                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                                dockContainer.addView(bindIconTile(item, null, false), p);
                            }
                        }
                    }
                });
            }
        });
    }

    private int sampleAdaptivePlateColor(Bitmap bmp) {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int[] coords = new int[] { 2, 2, w - 3, 2, 2, h - 3, w - 3, h - 3 };
            for (int i = 0; i < coords.length; i += 2) {
                int px = bmp.getPixel(coords[i], coords[i + 1]);
                if (Color.alpha(px) > 210) {
                    return Color.rgb(Color.red(px), Color.green(px), Color.blue(px));
                }
            }
        } catch (Exception ignored) {}
        return 0xFF1C1C1E;
    }

    private Bitmap resolveSquircleIcon(String pkg, Drawable original) {
        try {
            String p = pkg.toLowerCase(Locale.ROOT);
            int customRes = 0;
            if (p.contains("dialer") || p.contains("contacts")) customRes = R.drawable.ic_phone;
            else if (p.contains("mms") || p.contains("messaging")) customRes = R.drawable.ic_message;
            else if (p.contains("browser") || p.contains("chrome")) customRes = R.drawable.ic_browser;
            else if (p.contains("camera")) customRes = R.drawable.ic_camera;
            else if (p.contains("gallery") || p.contains("photos")) customRes = R.drawable.ic_photos;
            else if (p.contains("calendar")) customRes = R.drawable.ic_calendar;
            else if (p.contains("note")) customRes = R.drawable.ic_notes;
            else if (p.contains("clock") || p.contains("alarm")) customRes = R.drawable.ic_clock;
            else if (p.contains("music")) customRes = R.drawable.ic_music;
            else if (p.contains("calculator")) customRes = R.drawable.ic_calculator;
            else if (p.contains("filemanager") || p.contains("documentsui")) customRes = R.drawable.ic_files;
            else if (p.contains("weather")) customRes = R.drawable.ic_weather;
            else if (p.contains("maps")) customRes = R.drawable.ic_maps;
            else if (p.contains("wallet") || p.contains("dana") || p.contains("gopay")) customRes = R.drawable.ic_wallet;
            else if (p.contains("vending") || p.contains("appmarket") || p.contains("heytap.market")) customRes = R.drawable.ic_appstore;
            else if (p.contains("settings")) customRes = R.drawable.ic_settings;

            if (customRes != 0) {
                Drawable custom = getResources().getDrawable(customRes, getTheme());
                if (custom instanceof BitmapDrawable) {
                    return ((BitmapDrawable) custom).getBitmap();
                }
            }

            int size = 144;
            Bitmap sample = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
            Canvas sampleCanvas = new Canvas(sample);
            original.setBounds(0, 0, 48, 48);
            original.draw(sampleCanvas);
            int plateColor = sampleAdaptivePlateColor(sample);
            sample.recycle();

            Bitmap plate = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas plateCanvas = new Canvas(plate);
            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bgPaint.setColor(plateColor);
            plateCanvas.drawRect(0, 0, size, size, bgPaint);

            int pad = 10;
            original.setBounds(pad, pad, size - pad, size - pad);
            original.draw(plateCanvas);

            Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            Rect rect = new Rect(0, 0, size, size);
            RectF rectF = new RectF(rect);
            canvas.drawRoundRect(rectF, 32f, 32f, paint);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(plate, rect, rect, paint);
            plate.recycle();
            return output;
        } catch (Throwable t) {
            Bitmap fallback = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(fallback);
            c.drawColor(0xFF334155);
            return fallback;
        }
    }
}
