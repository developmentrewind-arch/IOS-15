package id.pribadi.iphone15launcher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;

public class QuickAssistAccessibilityService extends AccessibilityService
        implements FakeGpsManager.StatusListener {

    private static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_BUBBLE_X = "assist_bubble_x";
    private static final String KEY_BUBBLE_Y = "assist_bubble_y";
    private static final String KEY_BUBBLE_SIZE_DP = "assist_bubble_size_dp";
    private static final String KEY_BUBBLE_ALPHA_PCT = "assist_bubble_alpha_pct";
    private static final String KEY_LAST_VOL = "assist_last_volume";

    public static final int DEFAULT_BUBBLE_SIZE_DP = 48;
    public static final int MIN_BUBBLE_SIZE_DP = 40;
    public static final int MAX_BUBBLE_SIZE_DP = 72;
    public static final int DEFAULT_BUBBLE_ALPHA_PCT = 85;
    public static final int MIN_BUBBLE_ALPHA_PCT = 30;
    public static final int MAX_BUBBLE_ALPHA_PCT = 100;

    private static volatile boolean connected = false;
    private static volatile WeakReference<QuickAssistAccessibilityService> instanceRef =
            new WeakReference<>(null);

    private WindowManager windowManager;
    private AudioManager audioManager;
    private SharedPreferences prefs;

    private FrameLayout bubbleContainer;
    private FrameLayout bubbleVisualCircle;
    private AssistGlyphView bubbleGlyphIcon;
    private WindowManager.LayoutParams bubbleParams;
    private View bubbleGpsDot;

    private LinearLayout menuPanel;
    private WindowManager.LayoutParams menuParams;
    private TextView muteBtn;
    private TextView volPctBadge;
    private LinearLayout pipBtnContainer;
    private TextView pipBtnLabel;
    private TextView pipSubLabel;
    private View pipIndicatorDot;
    private LinearLayout gpsBtnContainer;
    private TextView gpsToggleBtn;
    private TextView gpsSubLabel;
    private View gpsIndicatorDot;
    private LinearLayout netBtnContainer;
    private TextView netSubLabel;
    private View netIndicatorDot;
    private boolean menuExpanded = false;
    private volatile String foregroundPackage = "";
    private FloatingPipOverlay floatingPipOverlay;
    private FloatingOsBoxOverlay floatingOsBoxOverlay;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Typeface fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface fontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);

    public static boolean isConnected() {
        return connected;
    }

    public static void toggleMenuIfRunning() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            svc.toggleMenu();
        }
    }

    public static String getCurrentForegroundPackage() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        return svc != null ? svc.foregroundPackage : "";
    }

    public static boolean triggerAutoPipIfRunning() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            svc.triggerAutoPipNow();
            return true;
        }
        return false;
    }

    public static int getBubbleSizeDp(Context ctx) {
        int val = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_BUBBLE_SIZE_DP, DEFAULT_BUBBLE_SIZE_DP);
        return clamp(val, MIN_BUBBLE_SIZE_DP, MAX_BUBBLE_SIZE_DP);
    }

    public static void setBubbleSizeDp(Context ctx, int sizeDp) {
        int safe = clamp(sizeDp, MIN_BUBBLE_SIZE_DP, MAX_BUBBLE_SIZE_DP);
        ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_BUBBLE_SIZE_DP, safe)
                .apply();
        applyBubbleAppearanceIfRunning();
    }

    public static int getBubbleAlphaPct(Context ctx) {
        int val = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_BUBBLE_ALPHA_PCT, DEFAULT_BUBBLE_ALPHA_PCT);
        return clamp(val, MIN_BUBBLE_ALPHA_PCT, MAX_BUBBLE_ALPHA_PCT);
    }

    public static void setBubbleAlphaPct(Context ctx, int alphaPct) {
        int safe = clamp(alphaPct, MIN_BUBBLE_ALPHA_PCT, MAX_BUBBLE_ALPHA_PCT);
        ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_BUBBLE_ALPHA_PCT, safe)
                .apply();
        applyBubbleAppearanceIfRunning();
    }

    public static void applyBubbleAppearanceIfRunning() {
        final QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            svc.mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    svc.applyBubbleAppearance();
                }
            });
        }
    }

    public static boolean showPipOverlayIfRunning() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null && svc.floatingPipOverlay != null) {
            svc.collapseMenu();
            svc.floatingPipOverlay.show();
            AutoPipSuggestionNotifier.cancel(svc);
            return true;
        }
        return false;
    }

    public static boolean isPipOverlayShowing() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        return svc != null && svc.floatingPipOverlay != null && svc.floatingPipOverlay.isShowing();
    }

    public static boolean triggerSplitScreenIfRunning() {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            svc.collapseMenu();
            return svc.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
        }
        return false;
    }

    public static boolean triggerNativePipSmart(final String targetPkg) {
        final QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc == null) return false;
        try {
            svc.collapseMenu();
            if (svc.floatingPipOverlay != null && svc.floatingPipOverlay.isShowing()) {
                svc.floatingPipOverlay.hide();
            }
            AutoPipSuggestionNotifier.cancel(svc);

            boolean targetAlreadyFront = !TextUtils.isEmpty(targetPkg)
                    && targetPkg.equals(svc.foregroundPackage);
            if (!targetAlreadyFront && !TextUtils.isEmpty(targetPkg)) {
                Intent launch = svc.getPackageManager().getLaunchIntentForPackage(targetPkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    svc.startActivity(launch);
                    svc.mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            svc.fireHomeForNativePip(targetPkg);
                        }
                    }, 480L);
                    return true;
                }
            }
            return svc.fireHomeForNativePip(targetPkg);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean fireHomeForNativePip(final String targetPkg) {
        final String beforePkg = foregroundPackage;
        boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
        if (!ok) return false;
        final String appLabel = VideoPlaybackDetector.resolveAppName(this, targetPkg);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                // If user landed on home screen or stayed unchanged while video isn't in native PiP
                if (!TextUtils.isEmpty(beforePkg) && beforePkg.equals(getPackageName())) {
                    return;
                }
                if (VideoPlaybackDetector.isBrowserPackage(QuickAssistAccessibilityService.this, targetPkg)) {
                    Toast.makeText(QuickAssistAccessibilityService.this,
                            "Jika video " + appLabel + " belum mengecil, putar layar penuh dulu lalu ketuk PiP Otomatis — atau pakai Layar Belah.",
                            Toast.LENGTH_LONG).show();
                }
            }
        }, 900L);
        return true;
    }

    public static boolean showFloatingOsBoxIfRunning(String appId) {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null && svc.floatingOsBoxOverlay != null) {
            svc.collapseMenu();
            return svc.floatingOsBoxOverlay.showApp(appId);
        }
        return false;
    }

    // Crisp vector icon for the floating bubble & panel buttons
    private static class AssistGlyphView extends View {
        private final String kind;
        private int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        AssistGlyphView(Context ctx, String kind, int color) {
            super(ctx);
            this.kind = kind;
            this.color = color;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        void setGlyphColor(int color) {
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) * 0.34f;
            p.setColor(color);

            if ("speaker".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - r * 0.72f, cy - r * 0.28f);
                path.lineTo(cx - r * 0.30f, cy - r * 0.28f);
                path.lineTo(cx + r * 0.14f, cy - r * 0.68f);
                path.lineTo(cx + r * 0.14f, cy + r * 0.68f);
                path.lineTo(cx - r * 0.30f, cy + r * 0.28f);
                path.lineTo(cx - r * 0.72f, cy + r * 0.28f);
                path.close();
                canvas.drawPath(path, p);

                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, r * 0.17f));
                rect.set(cx - r * 0.12f, cy - r * 0.38f, cx + r * 0.48f, cy + r * 0.38f);
                canvas.drawArc(rect, -48f, 96f, false, p);
                rect.set(cx - r * 0.08f, cy - r * 0.68f, cx + r * 0.80f, cy + r * 0.68f);
                canvas.drawArc(rect, -48f, 96f, false, p);
            } else if ("pip".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, r * 0.18f));
                rect.set(cx - r * 0.82f, cy - r * 0.58f, cx + r * 0.82f, cy + r * 0.58f);
                canvas.drawRoundRect(rect, r * 0.2f, r * 0.2f, p);
                p.setStyle(Paint.Style.FILL);
                rect.set(cx - r * 0.02f, cy + r * 0.02f, cx + r * 0.60f, cy + r * 0.40f);
                canvas.drawRoundRect(rect, r * 0.12f, r * 0.12f, p);
            } else if ("pin".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy - r * 0.22f, r * 0.48f, p);
                path.reset();
                path.moveTo(cx - r * 0.42f, cy - r * 0.05f);
                path.lineTo(cx + r * 0.42f, cy - r * 0.05f);
                path.lineTo(cx, cy + r * 0.80f);
                path.close();
                canvas.drawPath(path, p);
                p.setColor(0xFF111827);
                canvas.drawCircle(cx, cy - r * 0.22f, r * 0.18f, p);
            } else if ("wifi".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, r * 0.22f));
                float base = cy + r * 0.52f;
                float rOuter = r * 1.05f;
                rect.set(cx - rOuter, base - rOuter, cx + rOuter, base + rOuter);
                canvas.drawArc(rect, 225f, 90f, false, p);
                float rInner = r * 0.65f;
                rect.set(cx - rInner, base - rInner, cx + rInner, base + rInner);
                canvas.drawArc(rect, 225f, 90f, false, p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, base - r * 0.08f, Math.max(2f, r * 0.17f), p);
            } else if ("osbox".equals(kind)) {
                p.setStyle(Paint.Style.FILL);
                float g = r * 0.16f;
                float b = r * 0.72f;
                rect.set(cx - b - g, cy - b - g, cx - g, cy - g);
                canvas.drawRoundRect(rect, r * 0.18f, r * 0.18f, p);
                rect.set(cx + g, cy - b - g, cx + b + g, cy - g);
                canvas.drawRoundRect(rect, r * 0.18f, r * 0.18f, p);
                rect.set(cx - b - g, cy + g, cx - g, cy + b + g);
                canvas.drawRoundRect(rect, r * 0.18f, r * 0.18f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, r * 0.18f));
                rect.set(cx + g, cy + g, cx + b + g, cy + b + g);
                canvas.drawRoundRect(rect, r * 0.18f, r * 0.18f, p);
            }
        }
    }

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        instanceRef = new WeakReference<>(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        try { createFloatingBubble(); } catch (Exception ignored) {}
        try { createMenuPanel(); } catch (Exception ignored) {}
        try {
            floatingPipOverlay = new FloatingPipOverlay(
                    this,
                    windowManager,
                    audioManager,
                    new FloatingPipOverlay.Host() {
                        @Override
                        public String getForegroundPackage() {
                            return foregroundPackage;
                        }

                        @Override
                        public boolean performAction(int globalAction) {
                            return performGlobalAction(globalAction);
                        }

                        @Override
                        public void onOpenStatusSheet() {
                            openAutoPipStatusScreen();
                        }
                    });
        } catch (Exception ignored) {
            floatingPipOverlay = null;
        }
        try {
            floatingOsBoxOverlay = new FloatingOsBoxOverlay(this, windowManager);
        } catch (Exception ignored) {
            floatingOsBoxOverlay = null;
        }
        // Safety: clear any legacy Touch Exploration / global gesture flags & preference
        clearLegacySafetyState();
        FakeGpsManager.addListener(this);
        try { refreshMenuState(); } catch (Exception ignored) {}
    }

    private void clearLegacySafetyState() {
        try {
            if (prefs != null && prefs.contains("ss_gesture_3f_global")) {
                prefs.edit().remove("ss_gesture_3f_global").apply();
            }
        } catch (Exception ignored) {
        }
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            int mask = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                mask |= AccessibilityServiceInfo.FLAG_REQUEST_MULTI_FINGER_GESTURES;
            }
            if ((info.flags & mask) != 0) {
                info.flags &= ~mask;
                setServiceInfo(info);
            }
        } catch (Exception ignored) {
        }
    }

    private int overlayType() {
        return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    private void createFloatingBubble() {
        if (windowManager == null || bubbleContainer != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sizeDp = getBubbleSizeDp(this);
        int touchSize = dp(sizeDp);
        int visualSize = dp(Math.max(30, sizeDp - 12));
        int iconSize = dp(Math.max(14, Math.round(visualSize / getResources().getDisplayMetrics().density * 0.5f)));
        int alphaPct = getBubbleAlphaPct(this);
        int defaultX = dm.widthPixels - touchSize - dp(2);
        int defaultY = Math.round(dm.heightPixels * 0.46f);

        int savedX = prefs.getInt(KEY_BUBBLE_X, defaultX);
        int savedY = prefs.getInt(KEY_BUBBLE_Y, defaultY);

        bubbleParams = new WindowManager.LayoutParams(
                touchSize,
                touchSize,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = clamp(savedX, 0, Math.max(0, dm.widthPixels - touchSize));
        bubbleParams.y = clamp(savedY, dp(48), Math.max(dp(48), dm.heightPixels - touchSize - dp(64)));

        bubbleContainer = new FrameLayout(this);

        bubbleVisualCircle = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF1E3A8A);
        bg.setStroke(dp(1), 0x66FFFFFF);
        bubbleVisualCircle.setBackground(bg);
        bubbleVisualCircle.setElevation(dp(4));
        bubbleVisualCircle.setAlpha(alphaPct / 100f);

        bubbleGlyphIcon = new AssistGlyphView(this, "speaker", 0xEEFFFFFF);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize);
        iconLp.gravity = Gravity.CENTER;
        bubbleVisualCircle.addView(bubbleGlyphIcon, iconLp);

        FrameLayout.LayoutParams vcLp = new FrameLayout.LayoutParams(visualSize, visualSize);
        vcLp.gravity = Gravity.CENTER;
        bubbleContainer.addView(bubbleVisualCircle, vcLp);

        // Small green badge dot shown when Fake GPS is ON
        bubbleGpsDot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF22C55E);
        dotBg.setStroke(dp(1), 0xFF0F172A);
        bubbleGpsDot.setBackground(dotBg);
        bubbleGpsDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(8), dp(8));
        dotLp.gravity = Gravity.TOP | Gravity.END;
        dotLp.setMargins(0, dp(6), dp(6), 0);
        bubbleContainer.addView(bubbleGpsDot, dotLp);

        bubbleContainer.setContentDescription("Pintasan Aksesibilitas Volume, PiP, dan Fake GPS");
        setupBubbleTouch();

        try {
            windowManager.addView(bubbleContainer, bubbleParams);
        } catch (Exception ignored) {
        }
    }

    private void applyBubbleAppearance() {
        if (windowManager == null || bubbleContainer == null || bubbleParams == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sizeDp = getBubbleSizeDp(this);
        int touchSize = dp(sizeDp);
        int visualDp = Math.max(30, sizeDp - 12);
        int visualSize = dp(visualDp);
        int iconSize = dp(Math.max(14, Math.round(visualDp * 0.5f)));
        float alpha = getBubbleAlphaPct(this) / 100f;

        bubbleParams.width = touchSize;
        bubbleParams.height = touchSize;
        bubbleParams.x = clamp(bubbleParams.x, 0, Math.max(0, dm.widthPixels - touchSize));
        bubbleParams.y = clamp(bubbleParams.y, dp(32), Math.max(dp(32), dm.heightPixels - touchSize - dp(48)));

        if (bubbleVisualCircle != null) {
            FrameLayout.LayoutParams vcLp = (FrameLayout.LayoutParams) bubbleVisualCircle.getLayoutParams();
            if (vcLp != null) {
                vcLp.width = visualSize;
                vcLp.height = visualSize;
                bubbleVisualCircle.setLayoutParams(vcLp);
            }
            bubbleVisualCircle.setAlpha(alpha);
        }
        if (bubbleGlyphIcon != null) {
            FrameLayout.LayoutParams iLp = (FrameLayout.LayoutParams) bubbleGlyphIcon.getLayoutParams();
            if (iLp != null) {
                iLp.width = iconSize;
                iLp.height = iconSize;
                bubbleGlyphIcon.setLayoutParams(iLp);
            }
        }
        try {
            windowManager.updateViewLayout(bubbleContainer, bubbleParams);
            if (menuExpanded) positionMenuNearBubble();
        } catch (Exception ignored) {
        }
    }

    private void setupBubbleTouch() {
        bubbleContainer.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                int curSize = bubbleParams != null ? bubbleParams.width : dp(48);
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            dragged = true;
                        }
                        if (dragged) {
                            bubbleParams.x = clamp(startX + dx, 0, dm.widthPixels - curSize);
                            bubbleParams.y = clamp(startY + dy, dp(32), dm.heightPixels - curSize - dp(48));
                            try {
                                windowManager.updateViewLayout(bubbleContainer, bubbleParams);
                                if (menuExpanded) positionMenuNearBubble();
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!dragged) {
                            toggleMenu();
                        } else {
                            // Snap gently to nearest screen edge
                            boolean snapRight = (bubbleParams.x + curSize / 2) >= (dm.widthPixels / 2);
                            bubbleParams.x = snapRight ? dm.widthPixels - curSize - dp(6) : dp(6);
                            prefs.edit()
                                    .putInt(KEY_BUBBLE_X, bubbleParams.x)
                                    .putInt(KEY_BUBBLE_Y, bubbleParams.y)
                                    .apply();
                            try {
                                windowManager.updateViewLayout(bubbleContainer, bubbleParams);
                                if (menuExpanded) positionMenuNearBubble();
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void createMenuPanel() {
        if (windowManager == null || menuPanel != null) return;

        menuParams = new WindowManager.LayoutParams(
                dp(224),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        menuParams.gravity = Gravity.TOP | Gravity.START;

        menuPanel = new LinearLayout(this);
        menuPanel.setOrientation(LinearLayout.VERTICAL);
        menuPanel.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xEE0D121F);
        panelBg.setCornerRadius(dp(26));
        panelBg.setStroke(dp(1), 0x36FFFFFF);
        menuPanel.setBackground(panelBg);
        menuPanel.setElevation(dp(14));

        // --- HEADER: Title + Live Volume Badge + Close ---
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = dp(8);

        AssistGlyphView hdrIcon = new AssistGlyphView(this, "speaker", 0xCC38BDF8);
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(16), dp(16));
        hiLp.rightMargin = dp(6);
        header.addView(hdrIcon, hiLp);

        TextView hdrTitle = new TextView(this);
        hdrTitle.setTypeface(fontBold);
        hdrTitle.setText("Kontrol Cepat");
        hdrTitle.setTextColor(Color.WHITE);
        hdrTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        header.addView(hdrTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        volPctBadge = new TextView(this);
        volPctBadge.setTypeface(fontBold);
        volPctBadge.setTextColor(0xE6FFFFFF);
        volPctBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        volPctBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable vbBg = new GradientDrawable();
        vbBg.setColor(0x28FFFFFF);
        vbBg.setCornerRadius(dp(10));
        volPctBadge.setBackground(vbBg);
        LinearLayout.LayoutParams vpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vpLp.rightMargin = dp(6);
        header.addView(volPctBadge, vpLp);

        TextView closeBtn = new TextView(this);
        closeBtn.setTypeface(fontBold);
        closeBtn.setText("×");
        closeBtn.setTextColor(0xCCFFFFFF);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setContentDescription("Tutup panel Kontrol Cepat");
        GradientDrawable cbBg = new GradientDrawable();
        cbBg.setShape(GradientDrawable.OVAL);
        cbBg.setColor(0x28FFFFFF);
        closeBtn.setBackground(cbBg);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                collapseMenu();
            }
        });
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(26), dp(26)));
        menuPanel.addView(header, hdrLp);

        // --- ROW 1: Compact iOS Volume Strip ---
        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vrLp.bottomMargin = dp(8);

        volRow.addView(makePillButton("−", 0xCC1E2636, 18, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustVolume(AudioManager.ADJUST_LOWER);
            }
        }), makeVolStripLp(0, 3));

        muteBtn = makePillButton("Senyap", 0xCC1E2636, 11, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleMute();
            }
        });
        volRow.addView(muteBtn, makeVolStripLp(3, 3));

        volRow.addView(makePillButton("+", 0xCC1E2636, 18, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustVolume(AudioManager.ADJUST_RAISE);
            }
        }), makeVolStripLp(3, 0));
        menuPanel.addView(volRow, vrLp);

        // --- ROW 2: Control Center 2x2 Grid (Mini PiP | Wi-Fi & MiFi) ---
        LinearLayout gridRow1 = new LinearLayout(this);
        gridRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        g1Lp.bottomMargin = dp(8);

        // Tile 1: Mini PiP
        pipIndicatorDot = makeDotView();
        pipBtnLabel = makeTileTitle("Mini PiP");
        pipSubLabel = makeTileSubtitle("Video");
        pipBtnContainer = makeGridTile("pip", pipIndicatorDot, pipBtnLabel, pipSubLabel, 0xCC1E2636);
        pipBtnContainer.setContentDescription("Toggle Mini PiP Video. Tekan lama untuk status Auto-PiP.");
        pipBtnContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerAutoPipNow();
            }
        });
        pipBtnContainer.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openAutoPipStatusScreen();
                return true;
            }
        });
        gridRow1.addView(pipBtnContainer, makeGridTileLp(true));

        // Tile 2: Net / MiFi
        netIndicatorDot = makeDotView();
        TextView netTitle = makeTileTitle("Wi-Fi / MiFi");
        netSubLabel = makeTileSubtitle("Diagnostik");
        netBtnContainer = makeGridTile("wifi", netIndicatorDot, netTitle, netSubLabel, 0xCC1E2636);
        netBtnContainer.setContentDescription("Buka kontrol Wi-Fi dan MiFi di jendela OS Box.");
        netBtnContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNetworkMifiPanel();
            }
        });
        gridRow1.addView(netBtnContainer, makeGridTileLp(false));
        menuPanel.addView(gridRow1, g1Lp);

        // --- ROW 3: Control Center 2x2 Grid (Fake GPS | OS Box) ---
        LinearLayout gridRow2 = new LinearLayout(this);
        gridRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        g2Lp.bottomMargin = dp(8);

        // Tile 3: Fake GPS
        gpsIndicatorDot = makeDotView();
        gpsToggleBtn = makeTileTitle("GPS OFF");
        gpsSubLabel = makeTileSubtitle(FakeGpsManager.getSavedLabel(this));
        gpsBtnContainer = makeGridTile("pin", gpsIndicatorDot, gpsToggleBtn, gpsSubLabel, 0xCC1E2636);
        gpsBtnContainer.setContentDescription("Toggle Fake GPS. Tekan lama untuk cari lokasi.");
        gpsBtnContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleFakeGpsToggle();
            }
        });
        gpsBtnContainer.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openFakeGpsConfig(false);
                return true;
            }
        });
        gridRow2.addView(gpsBtnContainer, makeGridTileLp(true));

        // Tile 4: OS Box
        View osDot = makeDotView();
        GradientDrawable odBg = new GradientDrawable();
        odBg.setShape(GradientDrawable.OVAL);
        odBg.setColor(0xFF38BDF8);
        osDot.setBackground(odBg);
        LinearLayout osBoxBtn = makeGridTile(
                "osbox", osDot, makeTileTitle("OS Box"), makeTileSubtitle("Jendela Mini"), 0xDD1D4ED8);
        osBoxBtn.setContentDescription("Buka jendela melayang OS Box Mini Desktop.");
        osBoxBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxDesktop();
            }
        });
        gridRow2.addView(osBoxBtn, makeGridTileLp(false));
        menuPanel.addView(gridRow2, g2Lp);

        // --- FOOTER: Quick Search Location Pill ---
        TextView gpsCfgBtn = makePillButton("Cari & Atur Lokasi GPS", 0x26FFFFFF, 11,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openFakeGpsConfig(false);
                    }
                });
        gpsCfgBtn.setContentDescription("Cari lokasi Fake GPS berdasarkan nama tempat, alamat, atau kode pos.");
        menuPanel.addView(gpsCfgBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private View makeDotView() {
        View dot = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF64748B);
        dot.setBackground(bg);
        return dot;
    }

    private TextView makeTileTitle(String text) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontBold);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private TextView makeTileSubtitle(String text) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontMedium);
        tv.setText(text);
        tv.setTextColor(0xB3FFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private LinearLayout makeGridTile(
            String glyphKind, View indicatorDot, TextView titleTv, TextView subTv, int bgColor) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setMinimumHeight(dp(64));
        tile.setPadding(dp(10), dp(9), dp(10), dp(9));
        tile.setBackground(makeTileDrawable(bgColor));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        AssistGlyphView icon = new AssistGlyphView(this, glyphKind, Color.WHITE);
        top.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(indicatorDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(7);
        tile.addView(top, topLp);

        tile.addView(titleTv);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(1);
        tile.addView(subTv, subLp);
        return tile;
    }

    private GradientDrawable makeTileDrawable(int fillColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(18));
        gd.setStroke(dp(1), 0x22FFFFFF);
        return gd;
    }

    private LinearLayout.LayoutParams makeGridTileLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (left) lp.rightMargin = dp(4);
        else lp.leftMargin = dp(4);
        return lp;
    }

    private LinearLayout.LayoutParams makeVolStripLp(int leftDp, int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        return lp;
    }

    private TextView makePillButton(String text, int bgColor, int textSp, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setTypeface(fontBold);
        btn.setText(text);
        btn.setTextColor(0xF2FFFFFF);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(42));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(15));
        gd.setStroke(dp(1), 0x1EFFFFFF);
        btn.setBackground(gd);
        btn.setOnClickListener(click);
        return btn;
    }

    private void toggleMenu() {
        if (menuExpanded) {
            collapseMenu();
        } else {
            expandMenu();
        }
    }

    private void expandMenu() {
        if (windowManager == null || menuPanel == null || menuExpanded) return;
        refreshMenuState();
        positionMenuNearBubble();
        try {
            windowManager.addView(menuPanel, menuParams);
            menuExpanded = true;
        } catch (Exception ignored) {
        }
    }

    private void collapseMenu() {
        if (windowManager == null || menuPanel == null || !menuExpanded) return;
        try {
            windowManager.removeView(menuPanel);
        } catch (Exception ignored) {
        }
        menuExpanded = false;
    }

    private void positionMenuNearBubble() {
        if (bubbleParams == null || menuParams == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int bubbleSize = bubbleParams.width > 0 ? bubbleParams.width : dp(48);
        int panelW = dp(224);
        int gap = dp(8);
        int estPanelH = dp(318);

        boolean bubbleOnRight = (bubbleParams.x + bubbleSize / 2) >= (dm.widthPixels / 2);
        menuParams.x = bubbleOnRight
                ? Math.max(dp(6), bubbleParams.x - panelW - gap)
                : Math.min(dm.widthPixels - panelW - dp(6), bubbleParams.x + bubbleSize + gap);
        menuParams.y = clamp(
                bubbleParams.y - estPanelH / 2 + bubbleSize / 2,
                dp(36),
                Math.max(dp(36), dm.heightPixels - estPanelH - dp(36)));

        if (menuExpanded) {
            try {
                windowManager.updateViewLayout(menuPanel, menuParams);
            } catch (Exception ignored) {
            }
        }
    }

    private void adjustVolume(int direction) {
        if (audioManager == null) return;
        audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI);
        refreshMenuState();
    }

    private void toggleMute() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (cur > 0) {
            prefs.edit().putInt(KEY_LAST_VOL, cur).apply();
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
        } else {
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int restore = prefs.getInt(KEY_LAST_VOL, Math.max(1, max / 2));
            audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    Math.max(1, Math.min(max, restore)),
                    AudioManager.FLAG_SHOW_UI);
        }
        refreshMenuState();
    }

    private void handleFakeGpsToggle() {
        FakeGpsManager.Result res = FakeGpsManager.toggle(this);
        if (res == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
            Toast.makeText(this,
                    "Pilih aplikasi ini di Opsi Pengembang → Aplikasi lokasi palsu.", Toast.LENGTH_LONG).show();
            openFakeGpsConfig(true);
        } else if (res == FakeGpsManager.Result.UNAVAILABLE) {
            Toast.makeText(this,
                    "Layanan lokasi tidak tersedia.", Toast.LENGTH_SHORT).show();
        } else {
            boolean on = FakeGpsManager.isEnabled(this);
            String city = FakeGpsManager.getSavedLabel(this);
            Toast.makeText(this,
                    on ? "Fake GPS ON (" + city + ")" : "Fake GPS OFF",
                    Toast.LENGTH_SHORT).show();
        }
        refreshMenuState();
    }

    private void triggerAutoPipNow() {
        collapseMenu();
        if (floatingPipOverlay == null) {
            return;
        }
        floatingPipOverlay.toggle();
    }

    private void openAutoPipStatusScreen() {
        collapseMenu();
        try {
            Intent i = new Intent(this, MiniVideoPipActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka status Auto-PiP.", Toast.LENGTH_SHORT).show();
        }
    }

    private void openNetworkMifiPanel() {
        collapseMenu();
        if (floatingOsBoxOverlay != null) {
            floatingOsBoxOverlay.toggleOrShow(OsBoxModels.APP_NETWORK);
        }
    }

    private void openOsBoxDesktop() {
        collapseMenu();
        if (floatingOsBoxOverlay != null) {
            floatingOsBoxOverlay.toggleOrShow(null);
        }
    }

    private void openFakeGpsConfig(boolean showHint) {
        collapseMenu();
        try {
            Intent i = new Intent(this, FakeGpsConfigActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("show_mock_hint", showHint);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka Pengaturan Fake GPS.", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshMenuState() {
        if (audioManager != null && volPctBadge != null && muteBtn != null) {
            try {
                int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                int pct = Math.round((cur * 100f) / max);
                volPctBadge.setText(pct + "%");
                boolean muted = cur == 0;
                muteBtn.setText(muted ? "Suara" : "Senyap");
                GradientDrawable mb = new GradientDrawable();
                mb.setColor(muted ? 0xCCDC2626 : 0xCC1E2636);
                mb.setCornerRadius(dp(15));
                mb.setStroke(dp(1), 0x1EFFFFFF);
                muteBtn.setBackground(mb);
            } catch (Exception ignored) {
            }
        }

        if (pipBtnContainer != null && pipBtnLabel != null && pipIndicatorDot != null) {
            VideoPlaybackDetector.DetectedSession detected =
                    VideoPlaybackDetector.detectBestSession(this, foregroundPackage);
            int dotColor;
            int bgColor;
            String label;
            String sub;
            if (detected != null && detected.isPlaying) {
                dotColor = 0xFF22C55E;
                bgColor = 0xCC1D4ED8;
                label = "PiP ON";
                sub = "Sedang putar";
            } else if (detected != null) {
                dotColor = 0xFFF59E0B;
                bgColor = 0xCC1E3A8A;
                label = "Mini PiP";
                sub = "Siap putar";
            } else {
                dotColor = 0xFF64748B;
                bgColor = 0xCC1E2636;
                label = "Mini PiP";
                sub = "Video";
            }
            GradientDrawable pd = new GradientDrawable();
            pd.setShape(GradientDrawable.OVAL);
            pd.setColor(dotColor);
            pipIndicatorDot.setBackground(pd);
            pipBtnContainer.setBackground(makeTileDrawable(bgColor));
            pipBtnLabel.setText(label);
            if (pipSubLabel != null) pipSubLabel.setText(sub);
        }

        boolean gpsOn = FakeGpsManager.isEnabled(this);
        if (bubbleGpsDot != null) {
            bubbleGpsDot.setVisibility(gpsOn ? View.VISIBLE : View.GONE);
        }
        if (gpsToggleBtn != null && gpsIndicatorDot != null) {
            gpsToggleBtn.setText(gpsOn ? "GPS ON" : "GPS OFF");
            if (gpsSubLabel != null) {
                gpsSubLabel.setText(FakeGpsManager.getSavedLabel(this));
            }
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(gpsOn ? 0xFF22C55E : 0xFF64748B);
            gpsIndicatorDot.setBackground(d);
            if (gpsBtnContainer != null) {
                gpsBtnContainer.setBackground(makeTileDrawable(gpsOn ? 0xCC15803D : 0xCC1E2636));
            }
        }

        if (netBtnContainer != null && netIndicatorDot != null) {
            boolean wifiActive = isWifiConnected();
            GradientDrawable nd = new GradientDrawable();
            nd.setShape(GradientDrawable.OVAL);
            nd.setColor(wifiActive ? 0xFF22C55E : 0xFF64748B);
            netIndicatorDot.setBackground(nd);
            netBtnContainer.setBackground(makeTileDrawable(wifiActive ? 0xCC0F766E : 0xCC1E2636));
            if (netSubLabel != null) {
                netSubLabel.setText(wifiActive ? "Wi-Fi ON" : "Diagnostik");
            }
        }
    }

    private boolean isWifiConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        if (!connected) return;
        try {
            refreshMenuState();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                return;
            }
            CharSequence pkgCs = event.getPackageName();
            if (pkgCs == null) return;
            String pkg = pkgCs.toString();
            if (TextUtils.isEmpty(pkg)
                    || pkg.equals("com.android.systemui")
                    || pkg.contains("inputmethod")
                    || pkg.contains("keyboard")) {
                return;
            }
            if (pkg.equals(getPackageName())) {
                if (floatingPipOverlay != null) {
                    floatingPipOverlay.notifyLauncherEntered();
                }
                return;
            }
            foregroundPackage = pkg;
            if (floatingOsBoxOverlay != null) {
                floatingOsBoxOverlay.releaseInputFocusIfNeeded();
            }
            if (menuExpanded) {
                refreshMenuState();
            }
            if (floatingPipOverlay != null && floatingPipOverlay.isShowing()) {
                floatingPipOverlay.refresh();
            } else if (AutoPipSuggestionNotifier.isEnabled(this)) {
                IosNotificationService.requestPipReevaluation();
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onInterrupt() {
        collapseMenu();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanupOverlays();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanupOverlays();
        super.onDestroy();
    }

    private void cleanupOverlays() {
        connected = false;
        instanceRef.clear();
        mainHandler.removeCallbacksAndMessages(null);
        FakeGpsManager.removeListener(this);
        collapseMenu();
        if (floatingPipOverlay != null) {
            floatingPipOverlay.destroy();
            floatingPipOverlay = null;
        }
        if (floatingOsBoxOverlay != null) {
            floatingOsBoxOverlay.destroy();
            floatingOsBoxOverlay = null;
        }
        if (windowManager != null && bubbleContainer != null) {
            try {
                windowManager.removeView(bubbleContainer);
            } catch (Exception ignored) {
            }
            bubbleContainer = null;
        }
    }
}
