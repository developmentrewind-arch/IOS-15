package id.pribadi.iphone15launcher;

import android.accessibilityservice.AccessibilityService;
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
import android.os.Build;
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
    private TextView gpsToggleBtn;
    private View gpsIndicatorDot;
    private boolean menuExpanded = false;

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

        createFloatingBubble();
        createMenuPanel();
        FakeGpsManager.addListener(this);
        refreshMenuState();
    }

    private int overlayType() {
        return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    private void createFloatingBubble() {
        if (windowManager == null || bubbleContainer != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int bubbleSize = dp(52);
        int defaultX = dm.widthPixels - bubbleSize - dp(8);
        int defaultY = Math.round(dm.heightPixels * 0.46f);

        int savedX = prefs.getInt(KEY_BUBBLE_X, defaultX);
        int savedY = prefs.getInt(KEY_BUBBLE_Y, defaultY);

        bubbleParams = new WindowManager.LayoutParams(
                bubbleSize,
                bubbleSize,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = clamp(savedX, dp(4), Math.max(dp(4), dm.widthPixels - bubbleSize - dp(4)));
        bubbleParams.y = clamp(savedY, dp(48), Math.max(dp(48), dm.heightPixels - bubbleSize - dp(64)));

        bubbleContainer = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xD91E3A8A); // Dark translucent blue matching screenshot
        bg.setStroke(dp(1), 0x44FFFFFF);
        bubbleContainer.setBackground(bg);
        bubbleContainer.setElevation(dp(6));

        AssistGlyphView icon = new AssistGlyphView(this, "speaker", 0xEEFFFFFF);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(26), dp(26));
        iconLp.gravity = Gravity.CENTER;
        bubbleContainer.addView(icon, iconLp);

        // Small green badge dot shown when Fake GPS is ON
        bubbleGpsDot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF22C55E);
        dotBg.setStroke(dp(1), 0xFF0F172A);
        bubbleGpsDot.setBackground(dotBg);
        bubbleGpsDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(11), dp(11));
        dotLp.gravity = Gravity.TOP | Gravity.END;
        dotLp.setMargins(0, dp(3), dp(3), 0);
        bubbleContainer.addView(bubbleGpsDot, dotLp);

        bubbleContainer.setContentDescription("Pintasan Aksesibilitas Volume, PiP, dan Fake GPS");
        setupBubbleTouch(bubbleSize);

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
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            dragged = true;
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

        // --- SECTION 2: MINI VIDEO PLAYER (PiP) ---
        LinearLayout pipBtn = makeIconPillButton("pip", "Mini PiP", 0xCC1E3A8A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                collapseMenu();
                try {
                    Intent i = new Intent(QuickAssistAccessibilityService.this, MiniVideoPipActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra(MiniVideoPipActivity.EXTRA_AUTO_PIP, true);
                    startActivity(i);
                } catch (Exception e) {
                    Toast.makeText(QuickAssistAccessibilityService.this,
                            "Tidak dapat membuka Mini Video Player.", Toast.LENGTH_SHORT).show();
                }
            }
        });
        menuPanel.addView(pipBtn, makeBtnLp(5));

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
        int bubbleSize = dp(52);
        int panelW = dp(92);
        int gap = dp(8);
        int estPanelH = dp(330);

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
    }

    private int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        refreshMenuState();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not needed — service strictly provides the user-activated floating shortcut.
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
        FakeGpsManager.removeListener(this);
        collapseMenu();
        if (windowManager != null && bubbleContainer != null) {
            try {
                windowManager.removeView(bubbleContainer);
            } catch (Exception ignored) {
            }
            bubbleContainer = null;
        }
    }
}
