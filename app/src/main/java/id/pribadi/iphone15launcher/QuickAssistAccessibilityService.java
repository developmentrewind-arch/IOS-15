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
    private static final String KEY_LAST_VOL = "assist_last_volume";

    private static volatile boolean connected = false;
    private static volatile WeakReference<QuickAssistAccessibilityService> instanceRef =
            new WeakReference<>(null);

    private WindowManager windowManager;
    private AudioManager audioManager;
    private SharedPreferences prefs;

    private FrameLayout bubbleContainer;
    private WindowManager.LayoutParams bubbleParams;
    private View bubbleGpsDot;

    private LinearLayout menuPanel;
    private WindowManager.LayoutParams menuParams;
    private TextView muteBtn;
    private TextView volPctBadge;
    private LinearLayout pipBtnContainer;
    private TextView pipBtnLabel;
    private View pipIndicatorDot;
    private TextView gpsToggleBtn;
    private View gpsIndicatorDot;
    private LinearLayout netBtnContainer;
    private View netIndicatorDot;
    private boolean menuExpanded = false;
    private volatile String foregroundPackage = "";
    private FloatingPipOverlay floatingPipOverlay;
    private FloatingOsBoxOverlay floatingOsBoxOverlay;
    private SilentScreenshotHelper silentScreenshotHelper;
    private boolean bubbleHiddenForCapture = false;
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

    public static boolean showFloatingOsBoxIfRunning(String appId) {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null && svc.floatingOsBoxOverlay != null) {
            svc.collapseMenu();
            return svc.floatingOsBoxOverlay.showApp(appId);
        }
        return false;
    }

    public static boolean triggerSilentScreenshotIfRunning(SilentScreenshotHelper.CaptureListener listener) {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null && svc.silentScreenshotHelper != null) {
            svc.triggerSilentScreenshot(listener);
            return true;
        }
        return false;
    }

    public static boolean setThreeFingerGlobalEnabledIfRunning(boolean enabled) {
        QuickAssistAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            return svc.applyThreeFingerGestureFlag(enabled);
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
            } else if ("screenshot".equals(kind)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(2f, r * 0.20f));
                float arm = r * 0.42f;
                float left = cx - r * 0.82f;
                float right = cx + r * 0.82f;
                float top = cy - r * 0.62f;
                float bottom = cy + r * 0.62f;
                // Four viewfinder corner brackets
                canvas.drawLine(left, top + arm, left, top, p);
                canvas.drawLine(left, top, left + arm, top, p);
                canvas.drawLine(right - arm, top, right, top, p);
                canvas.drawLine(right, top, right, top + arm, p);
                canvas.drawLine(left, bottom - arm, left, bottom, p);
                canvas.drawLine(left, bottom, left + arm, bottom, p);
                canvas.drawLine(right - arm, bottom, right, bottom, p);
                canvas.drawLine(right, bottom, right, bottom - arm, p);
                // Center dot
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, Math.max(2f, r * 0.22f), p);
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
        try {
            silentScreenshotHelper = new SilentScreenshotHelper(this);
        } catch (Exception ignored) {
            silentScreenshotHelper = null;
        }
        // Only enable global 3-finger touch exploration if user explicitly opted in
        applyThreeFingerGestureFlag(SilentScreenshotHelper.isThreeFingerGlobalEnabled(this));
        FakeGpsManager.addListener(this);
        try { refreshMenuState(); } catch (Exception ignored) {}
    }

    private int overlayType() {
        return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    private void createFloatingBubble() {
        if (windowManager == null || bubbleContainer != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int touchSize = dp(48);
        int visualSize = dp(36);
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

        FrameLayout visualCircle = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xD91E3A8A); // Dark translucent blue matching screenshot
        bg.setStroke(dp(1), 0x44FFFFFF);
        visualCircle.setBackground(bg);
        visualCircle.setElevation(dp(4));

        AssistGlyphView icon = new AssistGlyphView(this, "speaker", 0xEEFFFFFF);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(18), dp(18));
        iconLp.gravity = Gravity.CENTER;
        visualCircle.addView(icon, iconLp);

        FrameLayout.LayoutParams vcLp = new FrameLayout.LayoutParams(visualSize, visualSize);
        vcLp.gravity = Gravity.CENTER;
        bubbleContainer.addView(visualCircle, vcLp);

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

        bubbleContainer.setContentDescription("Pintasan Aksesibilitas Volume, PiP, Screenshot Senyap, dan Fake GPS. Tekan lama untuk Screenshot Senyap.");
        setupBubbleTouch(touchSize);

        try {
            windowManager.addView(bubbleContainer, bubbleParams);
        } catch (Exception ignored) {
        }
    }

    private void setupBubbleTouch(final int bubbleSize) {
        bubbleContainer.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean dragged;
            private boolean longPressed;
            private final Runnable longPressRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!dragged) {
                        longPressed = true;
                        triggerSilentScreenshot(null);
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        dragged = false;
                        longPressed = false;
                        mainHandler.removeCallbacks(longPressRunnable);
                        mainHandler.postDelayed(longPressRunnable, 550L);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            dragged = true;
                            mainHandler.removeCallbacks(longPressRunnable);
                        }
                        if (dragged) {
                            bubbleParams.x = clamp(startX + dx, 0, dm.widthPixels - bubbleSize);
                            bubbleParams.y = clamp(startY + dy, dp(32), dm.heightPixels - bubbleSize - dp(48));
                            try {
                                windowManager.updateViewLayout(bubbleContainer, bubbleParams);
                                if (menuExpanded) positionMenuNearBubble();
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        mainHandler.removeCallbacks(longPressRunnable);
                        if (longPressed) {
                            return true;
                        }
                        if (!dragged) {
                            toggleMenu();
                        } else {
                            // Snap gently to nearest screen edge
                            boolean snapRight = (bubbleParams.x + bubbleSize / 2) >= (dm.widthPixels / 2);
                            bubbleParams.x = snapRight ? dm.widthPixels - bubbleSize - dp(6) : dp(6);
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
                dp(92),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        menuParams.gravity = Gravity.TOP | Gravity.START;

        menuPanel = new LinearLayout(this);
        menuPanel.setOrientation(LinearLayout.VERTICAL);
        menuPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        menuPanel.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xE8111318);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(1), 0x2FFFFFFF);
        menuPanel.setBackground(panelBg);
        menuPanel.setElevation(dp(8));

        // --- SECTION 1: VOLUME CONTROL (matches user's original screenshot) ---
        volPctBadge = new TextView(this);
        volPctBadge.setTypeface(fontMedium);
        volPctBadge.setTextColor(0x99FFFFFF);
        volPctBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        volPctBadge.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vpLp.bottomMargin = dp(4);
        menuPanel.addView(volPctBadge, vpLp);

        menuPanel.addView(makePillButton("+", 0xCC272A30, 18, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustVolume(AudioManager.ADJUST_RAISE);
            }
        }), makeBtnLp(5));

        menuPanel.addView(makePillButton("-", 0xCC272A30, 18, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustVolume(AudioManager.ADJUST_LOWER);
            }
        }), makeBtnLp(5));

        muteBtn = makePillButton("Senyap", 0xCC272A30, 11, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleMute();
            }
        });
        menuPanel.addView(muteBtn, makeBtnLp(6));

        // Subtle divider
        View div1 = new View(this);
        div1.setBackgroundColor(0x28FFFFFF);
        LinearLayout.LayoutParams dLp1 = new LinearLayout.LayoutParams(dp(56), dp(1));
        dLp1.bottomMargin = dp(6);
        menuPanel.addView(div1, dLp1);

        // --- SECTION 2: MINI VIDEO PLAYER (AUTO-DETECT PiP) ---
        pipBtnContainer = new LinearLayout(this);
        pipBtnContainer.setOrientation(LinearLayout.VERTICAL);
        pipBtnContainer.setGravity(Gravity.CENTER);
        pipBtnContainer.setMinimumHeight(dp(48));
        pipBtnContainer.setPadding(dp(4), dp(6), dp(4), dp(6));
        GradientDrawable pipBg = new GradientDrawable();
        pipBg.setColor(0xCC1E3A8A);
        pipBg.setCornerRadius(dp(14));
        pipBtnContainer.setBackground(pipBg);

        LinearLayout pipTop = new LinearLayout(this);
        pipTop.setOrientation(LinearLayout.HORIZONTAL);
        pipTop.setGravity(Gravity.CENTER);
        AssistGlyphView pipIcon = new AssistGlyphView(this, "pip", Color.WHITE);
        LinearLayout.LayoutParams pipIconLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        pipIconLp.rightMargin = dp(4);
        pipTop.addView(pipIcon, pipIconLp);

        pipIndicatorDot = new View(this);
        GradientDrawable pdBg = new GradientDrawable();
        pdBg.setShape(GradientDrawable.OVAL);
        pdBg.setColor(0xFF64748B);
        pipIndicatorDot.setBackground(pdBg);
        pipTop.addView(pipIndicatorDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        pipBtnContainer.addView(pipTop);

        pipBtnLabel = new TextView(this);
        pipBtnLabel.setTypeface(fontBold);
        pipBtnLabel.setText("Mini PiP");
        pipBtnLabel.setTextColor(Color.WHITE);
        pipBtnLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        pipBtnLabel.setGravity(Gravity.CENTER);
        pipBtnContainer.addView(pipBtnLabel);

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
        menuPanel.addView(pipBtnContainer, makeBtnLp(5));

        // --- SECTION 3: FAKE GPS ON/OFF ---
        LinearLayout gpsRow = new LinearLayout(this);
        gpsRow.setOrientation(LinearLayout.VERTICAL);
        gpsRow.setGravity(Gravity.CENTER);
        gpsRow.setMinimumHeight(dp(48));
        gpsRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable gpsBg = new GradientDrawable();
        gpsBg.setColor(0xCC272A30);
        gpsBg.setCornerRadius(dp(14));
        gpsRow.setBackground(gpsBg);

        LinearLayout gpsTop = new LinearLayout(this);
        gpsTop.setOrientation(LinearLayout.HORIZONTAL);
        gpsTop.setGravity(Gravity.CENTER);
        AssistGlyphView pinIcon = new AssistGlyphView(this, "pin", Color.WHITE);
        LinearLayout.LayoutParams piLp = new LinearLayout.LayoutParams(dp(16), dp(16));
        piLp.rightMargin = dp(4);
        gpsTop.addView(pinIcon, piLp);

        gpsIndicatorDot = new View(this);
        GradientDrawable idBg = new GradientDrawable();
        idBg.setShape(GradientDrawable.OVAL);
        idBg.setColor(0xFF64748B);
        gpsIndicatorDot.setBackground(idBg);
        gpsTop.addView(gpsIndicatorDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        gpsRow.addView(gpsTop);

        gpsToggleBtn = new TextView(this);
        gpsToggleBtn.setTypeface(fontBold);
        gpsToggleBtn.setTextColor(Color.WHITE);
        gpsToggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        gpsToggleBtn.setGravity(Gravity.CENTER);
        gpsToggleBtn.setText("GPS OFF");
        gpsRow.addView(gpsToggleBtn);

        gpsRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleFakeGpsToggle();
            }
        });
        gpsRow.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openFakeGpsConfig(false);
                return true;
            }
        });
        menuPanel.addView(gpsRow, makeBtnLp(4));

        TextView gpsCfgBtn = new TextView(this);
        gpsCfgBtn.setTypeface(fontMedium);
        gpsCfgBtn.setText("Atur GPS");
        gpsCfgBtn.setTextColor(0xBBFFFFFF);
        gpsCfgBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        gpsCfgBtn.setGravity(Gravity.CENTER);
        gpsCfgBtn.setMinimumHeight(dp(34));
        gpsCfgBtn.setPadding(dp(4), dp(4), dp(4), dp(4));
        gpsCfgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFakeGpsConfig(false);
            }
        });
        menuPanel.addView(gpsCfgBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- SECTION 4: MIFI & DEFENSIVE WI-FI DIAGNOSTICS ---
        View div2 = new View(this);
        div2.setBackgroundColor(0x28FFFFFF);
        LinearLayout.LayoutParams dLp2 = new LinearLayout.LayoutParams(dp(56), dp(1));
        dLp2.topMargin = dp(2);
        dLp2.bottomMargin = dp(6);
        menuPanel.addView(div2, dLp2);

        netBtnContainer = new LinearLayout(this);
        netBtnContainer.setOrientation(LinearLayout.VERTICAL);
        netBtnContainer.setGravity(Gravity.CENTER);
        netBtnContainer.setMinimumHeight(dp(48));
        netBtnContainer.setPadding(dp(4), dp(6), dp(4), dp(6));
        GradientDrawable netBg = new GradientDrawable();
        netBg.setColor(0xCC272A30);
        netBg.setCornerRadius(dp(14));
        netBtnContainer.setBackground(netBg);

        LinearLayout netTop = new LinearLayout(this);
        netTop.setOrientation(LinearLayout.HORIZONTAL);
        netTop.setGravity(Gravity.CENTER);
        AssistGlyphView wifiIcon = new AssistGlyphView(this, "wifi", Color.WHITE);
        LinearLayout.LayoutParams wiLp = new LinearLayout.LayoutParams(dp(17), dp(17));
        wiLp.rightMargin = dp(4);
        netTop.addView(wifiIcon, wiLp);

        netIndicatorDot = new View(this);
        GradientDrawable ndBg = new GradientDrawable();
        ndBg.setShape(GradientDrawable.OVAL);
        ndBg.setColor(0xFF64748B);
        netIndicatorDot.setBackground(ndBg);
        netTop.addView(netIndicatorDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        netBtnContainer.addView(netTop);

        TextView netLabel = new TextView(this);
        netLabel.setTypeface(fontBold);
        netLabel.setText("Net/MiFi");
        netLabel.setTextColor(Color.WHITE);
        netLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        netLabel.setGravity(Gravity.CENTER);
        netBtnContainer.addView(netLabel);

        netBtnContainer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNetworkMifiPanel();
            }
        });
        menuPanel.addView(netBtnContainer, makeBtnLp(4));

        // --- SECTION 5: SILENT SCREENSHOT ---
        LinearLayout ssBtn = makeIconPillButton("screenshot", "SS Senyap", 0xCC334155,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        triggerSilentScreenshot(null);
                    }
                });
        ssBtn.setContentDescription("Ambil screenshot senyap tanpa bunyi dan notifikasi. Tekan lama untuk pengaturan gestur 3 jari.");
        ssBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openHubSettings();
                return true;
            }
        });
        menuPanel.addView(ssBtn, makeBtnLp(4));

        // --- SECTION 6: OS BOX MINI DESKTOP ---
        LinearLayout osBoxBtn = makeIconPillButton("osbox", "OS Box", 0xCC1D4ED8,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOsBoxDesktop();
                    }
                });
        menuPanel.addView(osBoxBtn, makeBtnLp(2));
    }

    private LinearLayout.LayoutParams makeBtnLp(int bottomMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.bottomMargin = dp(bottomMarginDp);
        return lp;
    }

    private TextView makePillButton(String text, int bgColor, int textSp, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setTypeface(fontBold);
        btn.setText(text);
        btn.setTextColor(0xEEFFFFFF);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(48));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(14));
        btn.setBackground(gd);
        btn.setOnClickListener(click);
        return btn;
    }

    private LinearLayout makeIconPillButton(String glyphKind, String label, int bgColor, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.VERTICAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(48));
        btn.setPadding(dp(4), dp(6), dp(4), dp(6));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(dp(14));
        btn.setBackground(gd);

        AssistGlyphView icon = new AssistGlyphView(this, glyphKind, Color.WHITE);
        btn.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        TextView tv = new TextView(this);
        tv.setTypeface(fontBold);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setGravity(Gravity.CENTER);
        btn.addView(tv);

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
        int bubbleSize = dp(48);
        int panelW = dp(92);
        int gap = dp(6);
        int estPanelH = dp(502);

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

    private void openHubSettings() {
        collapseMenu();
        try {
            Intent i = new Intent(this, AccessibilityHubActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void triggerSilentScreenshot(final SilentScreenshotHelper.CaptureListener listener) {
        collapseMenu();
        if (silentScreenshotHelper == null) {
            if (listener != null) {
                listener.onCaptureFinished(false, "Modul screenshot senyap belum siap.");
            }
            return;
        }
        silentScreenshotHelper.captureSilently(
                new Runnable() {
                    @Override
                    public void run() {
                        if (bubbleContainer != null && bubbleContainer.getVisibility() == View.VISIBLE) {
                            bubbleHiddenForCapture = true;
                            bubbleContainer.setVisibility(View.INVISIBLE);
                        }
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (bubbleHiddenForCapture && bubbleContainer != null) {
                            bubbleContainer.setVisibility(View.VISIBLE);
                        }
                        bubbleHiddenForCapture = false;
                    }
                },
                listener);
    }

    private boolean applyThreeFingerGestureFlag(boolean enabled) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return false;
        }
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return false;
            int mask = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
                    | AccessibilityServiceInfo.FLAG_REQUEST_MULTI_FINGER_GESTURES;
            if (enabled) {
                info.flags |= mask;
            } else {
                info.flags &= ~mask;
            }
            setServiceInfo(info);
            return true;
        } catch (Exception ignored) {
            return false;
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
                volPctBadge.setText("Vol " + pct + "%");
                boolean muted = cur == 0;
                muteBtn.setText(muted ? "Suara" : "Senyap");
                GradientDrawable mb = new GradientDrawable();
                mb.setColor(muted ? 0xCCDC2626 : 0xCC272A30);
                mb.setCornerRadius(dp(14));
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
            if (detected != null && detected.isPlaying) {
                dotColor = 0xFF22C55E; // Active video playing now
                bgColor = 0xCC1D4ED8;
                label = "PiP ON";
            } else if (detected != null) {
                dotColor = 0xFFF59E0B; // Compatible video app detected (paused/foreground)
                bgColor = 0xCC1E3A8A;
                label = "Mini PiP";
            } else {
                dotColor = 0xFF64748B; // Idle
                bgColor = 0xCC272A30;
                label = "Mini PiP";
            }
            GradientDrawable pd = new GradientDrawable();
            pd.setShape(GradientDrawable.OVAL);
            pd.setColor(dotColor);
            pipIndicatorDot.setBackground(pd);
            GradientDrawable pb = new GradientDrawable();
            pb.setColor(bgColor);
            pb.setCornerRadius(dp(14));
            pipBtnContainer.setBackground(pb);
            pipBtnLabel.setText(label);
        }

        boolean gpsOn = FakeGpsManager.isEnabled(this);
        if (bubbleGpsDot != null) {
            bubbleGpsDot.setVisibility(gpsOn ? View.VISIBLE : View.GONE);
        }
        if (gpsToggleBtn != null && gpsIndicatorDot != null) {
            gpsToggleBtn.setText(gpsOn ? "GPS ON" : "GPS OFF");
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(gpsOn ? 0xFF22C55E : 0xFF64748B);
            gpsIndicatorDot.setBackground(d);
            View parentRow = (View) gpsToggleBtn.getParent();
            if (parentRow != null) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(gpsOn ? 0xCC15803D : 0xCC272A30);
                bg.setCornerRadius(dp(14));
                parentRow.setBackground(bg);
            }
        }

        if (netBtnContainer != null && netIndicatorDot != null) {
            boolean wifiActive = isWifiConnected();
            GradientDrawable nd = new GradientDrawable();
            nd.setShape(GradientDrawable.OVAL);
            nd.setColor(wifiActive ? 0xFF22C55E : 0xFF64748B);
            netIndicatorDot.setBackground(nd);
            GradientDrawable nb = new GradientDrawable();
            nb.setColor(wifiActive ? 0xCC0F766E : 0xCC272A30);
            nb.setCornerRadius(dp(14));
            netBtnContainer.setBackground(nb);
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

    private int clamp(int val, int min, int max) {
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
        if (menuExpanded) {
            refreshMenuState();
        }
        if (floatingPipOverlay != null && floatingPipOverlay.isShowing()) {
            floatingPipOverlay.refresh();
        }
    }

    @Override
    protected boolean onGesture(int gestureId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && gestureId == AccessibilityService.GESTURE_3_FINGER_SWIPE_DOWN
                && SilentScreenshotHelper.isThreeFingerGlobalEnabled(this)) {
            triggerSilentScreenshot(null);
            return true;
        }
        return super.onGesture(gestureId);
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
        if (silentScreenshotHelper != null) {
            silentScreenshotHelper.shutdown();
            silentScreenshotHelper = null;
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
