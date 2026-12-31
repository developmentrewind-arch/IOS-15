package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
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
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/**
 * True non-blocking floating OS Box window rendered via TYPE_ACCESSIBILITY_OVERLAY.
 * Touches outside this small window pass directly through to the user's active Android app
 * (WhatsApp, Browser, Home screen, etc.) — no dimmed scrim, no full-screen takeover.
 */
final class FloatingOsBoxOverlay implements OsBoxAppFactory.OsBoxHost {

    private static final String KEY_WIN_X = "floating_osbox_x";
    private static final String KEY_WIN_Y = "floating_osbox_y";
    private static final String KEY_WIN_W = "floating_osbox_w";
    private static final String KEY_WIN_H = "floating_osbox_h";

    private static final String VIEW_DESKTOP = "__desktop__";

    private final Context ctx;
    private final WindowManager windowManager;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout rootCard;
    private WindowManager.LayoutParams params;
    private FrameLayout contentSlot;
    private FrameLayout headerIconSlot;
    private TextView headerTitle;
    private TextView kbdBtn;
    private TextView sizeBtn;
    private LinearLayout dockBar;

    private OsBoxModels.DesktopTheme currentTheme;
    private OsBoxModels.DesktopWallpaperView wallpaperView;
    private boolean animationsEnabled = true;
    private boolean showing = false;
    private boolean inputFocused = false;
    private boolean expandedSize = false;
    private String activeViewId = VIEW_DESKTOP;
    private Runnable activeTickCallback;
    private Runnable activeDestroyCallback;

    private float dragDownRawX;
    private float dragDownRawY;
    private int dragStartX;
    private int dragStartY;
    private boolean isDragging;

    private float resizeDownRawX;
    private float resizeDownRawY;
    private int resizeStartW;
    private int resizeStartH;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!showing) return;
            if (activeTickCallback != null) {
                try {
                    activeTickCallback.run();
                } catch (Exception ignored) {
                }
            }
            handler.postDelayed(this, 1200L);
        }
    };

    FloatingOsBoxOverlay(Context ctx, WindowManager wm) {
        this.ctx = ctx;
        this.windowManager = wm;
        this.prefs = ctx.getSharedPreferences(OsBoxModels.PREFS_NAME, Context.MODE_PRIVATE);
        this.currentTheme = OsBoxModels.getThemeById(prefs.getString(OsBoxModels.KEY_THEME, "midnight"));
        this.animationsEnabled = prefs.getBoolean(OsBoxModels.KEY_ANIM, true);
        buildWindow();
    }

    private int dp(int val) {
        return OsBoxModels.dp(ctx, val);
    }

    private int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    boolean isShowing() {
        return showing;
    }

    void toggleOrShow(String appId) {
        String target = TextUtils.isEmpty(appId) ? VIEW_DESKTOP : appId;
        if (showing && target.equals(activeViewId)) {
            hide();
            return;
        }
        showApp(target);
    }

    boolean showApp(String appId) {
        if (windowManager == null || rootCard == null || params == null) return false;
        String target = TextUtils.isEmpty(appId) ? VIEW_DESKTOP : appId;
        if (!showing) {
            try {
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                params.x = clamp(params.x, dp(4), Math.max(dp(4), dm.widthPixels - params.width - dp(4)));
                params.y = clamp(params.y, dp(28), Math.max(dp(28), dm.heightPixels - params.height - dp(40)));
                windowManager.addView(rootCard, params);
                showing = true;
                if (animationsEnabled) {
                    rootCard.setAlpha(0f);
                    rootCard.setScaleX(0.84f);
                    rootCard.setScaleY(0.84f);
                    rootCard.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(220)
                            .setInterpolator(new OvershootInterpolator(0.75f))
                            .start();
                }
            } catch (Exception ignored) {
                showing = false;
                return false;
            }
        }
        renderView(target);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        return showing;
    }

    void hide() {
        handler.removeCallbacks(ticker);
        activeTickCallback = null;
        runAndClearDestroyCallback();
        if (inputFocused) {
            setInputFocusable(false);
        }
        if (windowManager != null && rootCard != null && showing) {
            try {
                windowManager.removeView(rootCard);
            } catch (Exception ignored) {
            }
            showing = false;
        }
    }

    private void runAndClearDestroyCallback() {
        Runnable cb = activeDestroyCallback;
        activeDestroyCallback = null;
        if (cb != null) {
            try {
                cb.run();
            } catch (Exception ignored) {
            }
        }
    }

    void destroy() {
        hide();
        rootCard = null;
    }

    private void buildWindow() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int minW = dp(236);
        int minH = dp(310);
        int defaultW = Math.min(dp(276), Math.max(minW, Math.round(dm.widthPixels * 0.74f)));
        int defaultH = Math.min(dp(420), Math.max(minH, Math.round(dm.heightPixels * 0.56f)));
        int savedW = clamp(prefs.getInt(KEY_WIN_W, defaultW), minW, Math.max(minW, dm.widthPixels - dp(16)));
        int savedH = clamp(prefs.getInt(KEY_WIN_H, defaultH), minH, Math.max(minH, dm.heightPixels - dp(72)));
        int defaultX = Math.max(dp(8), (dm.widthPixels - savedW) / 2);
        int defaultY = Math.max(dp(64), Math.round(dm.heightPixels * 0.24f));

        params = new WindowManager.LayoutParams(
                savedW,
                savedH,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = clamp(prefs.getInt(KEY_WIN_X, defaultX), dp(4), Math.max(dp(4), dm.widthPixels - savedW - dp(4)));
        params.y = clamp(prefs.getInt(KEY_WIN_Y, defaultY), dp(28), Math.max(dp(28), dm.heightPixels - savedH - dp(40)));

        rootCard = new FrameLayout(ctx);
        rootCard.setElevation(dp(18));
        rootCard.setBackground(OsBoxModels.roundRect(ctx, 0xF0091224, 20, 0x7738BDF8, Math.max(2, dp(1))));
        rootCard.setClipToOutline(true);

        // Subtle OS Box wallpaper behind content
        wallpaperView = new OsBoxModels.DesktopWallpaperView(ctx);
        wallpaperView.setTheme(currentTheme);
        wallpaperView.setAlpha(0.92f);
        rootCard.addView(wallpaperView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout shell = new LinearLayout(ctx);
        shell.setOrientation(LinearLayout.VERTICAL);

        // Draggable compact top bar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), 0, dp(4), 0);
        header.setBackgroundColor(0xD9111E36);

        headerIconSlot = new FrameLayout(ctx);
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        hiLp.rightMargin = dp(6);
        header.addView(headerIconSlot, hiLp);

        headerTitle = new TextView(ctx);
        headerTitle.setTypeface(OsBoxModels.fontBold());
        headerTitle.setText("OS Box");
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        headerTitle.setSingleLine(true);
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(headerTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Keyboard focus toggle so touches outside remain non-blocking unless typing
        kbdBtn = makeHeaderAction("⌨", "Aktifkan keyboard", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setInputFocusable(!inputFocused);
            }
        });
        header.addView(kbdBtn);

        sizeBtn = makeHeaderAction("⤢", "Ubah ukuran jendela", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleWindowSize();
            }
        });
        header.addView(sizeBtn);

        header.addView(makeHeaderAction("×", "Tutup jendela OS Box", 0xCCDC2626, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hide();
            }
        }));

        attachDragListener(header);
        shell.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        // Drag pill accent line
        View pillTrack = new View(ctx);
        pillTrack.setBackgroundColor(0x2838BDF8);
        shell.addView(pillTrack, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Dynamic streamed app content slot
        contentSlot = new FrameLayout(ctx);
        shell.addView(contentSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Compact floating mini dock bar
        dockBar = new LinearLayout(ctx);
        dockBar.setOrientation(LinearLayout.HORIZONTAL);
        dockBar.setGravity(Gravity.CENTER_VERTICAL);
        dockBar.setPadding(dp(6), dp(4), dp(20), dp(4));
        dockBar.setBackgroundColor(0xDD0B1528);
        shell.addView(dockBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        rootCard.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bottom-right resize grip
        View resizeGrip = new View(ctx);
        resizeGrip.setContentDescription("Seret untuk ubah ukuran");
        resizeGrip.setBackground(OsBoxModels.roundRect(ctx, 0x8838BDF8, 6, 0, 0));
        FrameLayout.LayoutParams rgLp = new FrameLayout.LayoutParams(dp(16), dp(16));
        rgLp.gravity = Gravity.BOTTOM | Gravity.END;
        rgLp.rightMargin = dp(3);
        rgLp.bottomMargin = dp(3);
        attachResizeListener(resizeGrip);
        rootCard.addView(resizeGrip, rgLp);

        refreshDock();
    }

    private TextView makeHeaderAction(String label, String desc, int bg, View.OnClickListener click) {
        TextView btn = new TextView(ctx);
        btn.setTypeface(OsBoxModels.fontBold());
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setGravity(Gravity.CENTER);
        btn.setContentDescription(desc);
        btn.setBackground(OsBoxModels.roundRect(ctx, bg, 10, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
        lp.leftMargin = dp(3);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(click);
        return btn;
    }

    private void attachDragListener(View dragHandle) {
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragDownRawX = event.getRawX();
                        dragDownRawY = event.getRawY();
                        dragStartX = params.x;
                        dragStartY = params.y;
                        isDragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - dragDownRawX;
                        float dy = event.getRawY() - dragDownRawY;
                        if (!isDragging && Math.hypot(dx, dy) > dp(5)) {
                            isDragging = true;
                        }
                        if (isDragging) {
                            params.x = clamp(dragStartX + Math.round(dx),
                                    -params.width + dp(72),
                                    Math.max(0, dm.widthPixels - dp(72)));
                            params.y = clamp(dragStartY + Math.round(dy),
                                    dp(24),
                                    Math.max(dp(24), dm.heightPixels - dp(60)));
                            safeUpdateLayout();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (isDragging) {
                            prefs.edit().putInt(KEY_WIN_X, params.x).putInt(KEY_WIN_Y, params.y).apply();
                        } else {
                            v.performClick();
                        }
                        isDragging = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void attachResizeListener(View grip) {
        grip.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        resizeDownRawX = event.getRawX();
                        resizeDownRawY = event.getRawY();
                        resizeStartW = params.width;
                        resizeStartH = params.height;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - resizeDownRawX);
                        int dy = Math.round(event.getRawY() - resizeDownRawY);
                        int maxW = Math.max(dp(236), dm.widthPixels - dp(12));
                        int maxH = Math.max(dp(300), dm.heightPixels - dp(64));
                        params.width = clamp(resizeStartW + dx, dp(236), maxW);
                        params.height = clamp(resizeStartH + dy, dp(300), maxH);
                        safeUpdateLayout();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        prefs.edit().putInt(KEY_WIN_W, params.width).putInt(KEY_WIN_H, params.height).apply();
                        v.performClick();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void toggleWindowSize() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        expandedSize = !expandedSize;
        if (expandedSize) {
            params.width = Math.min(dp(332), Math.max(dp(260), dm.widthPixels - dp(20)));
            params.height = Math.min(dp(540), Math.max(dp(360), Math.round(dm.heightPixels * 0.72f)));
            sizeBtn.setText("⤡");
        } else {
            params.width = Math.min(dp(276), Math.max(dp(236), Math.round(dm.widthPixels * 0.74f)));
            params.height = Math.min(dp(420), Math.max(dp(310), Math.round(dm.heightPixels * 0.56f)));
            sizeBtn.setText("⤢");
        }
        params.x = clamp(params.x, dp(4), Math.max(dp(4), dm.widthPixels - params.width - dp(4)));
        params.y = clamp(params.y, dp(28), Math.max(dp(28), dm.heightPixels - params.height - dp(40)));
        prefs.edit()
                .putInt(KEY_WIN_W, params.width)
                .putInt(KEY_WIN_H, params.height)
                .putInt(KEY_WIN_X, params.x)
                .putInt(KEY_WIN_Y, params.y)
                .apply();
        safeUpdateLayout();
    }

    private void setInputFocusable(boolean focusable) {
        inputFocused = focusable;
        if (focusable) {
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            kbdBtn.setBackground(OsBoxModels.roundRect(ctx, 0xFF2563EB, 10, 0, 0));
            Toast.makeText(ctx, "Mode ketik aktif (ketuk ⌨ lagi agar tidak mengunci tombol Back).", Toast.LENGTH_SHORT).show();
        } else {
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            kbdBtn.setBackground(OsBoxModels.roundRect(ctx, 0x33FFFFFF, 10, 0, 0));
        }
        safeUpdateLayout();
    }

    void releaseInputFocusIfNeeded() {
        if (inputFocused) {
            setInputFocusable(false);
        }
    }

    private void safeUpdateLayout() {
        if (showing && windowManager != null && rootCard != null) {
            try {
                windowManager.updateViewLayout(rootCard, params);
            } catch (Exception ignored) {
            }
        }
    }

    private void renderView(String targetId) {
        this.activeViewId = targetId;
        this.activeTickCallback = null;
        runAndClearDestroyCallback();
        if (contentSlot == null || headerIconSlot == null || headerTitle == null) return;
        contentSlot.removeAllViews();
        headerIconSlot.removeAllViews();

        View nextContent;
        if (VIEW_DESKTOP.equals(targetId)) {
            headerTitle.setText("OS Box · Desktop");
            headerIconSlot.addView(new OsBoxModels.OsIconView(ctx, OsBoxModels.APP_OS_HUB, 0xFF2563EB, 0xFF06B6D4));
            nextContent = buildCompactDesktopGrid();
        } else {
            OsBoxModels.DesktopApp meta = OsBoxModels.getAppById(targetId);
            String title = meta != null ? meta.title : "OS Box";
            int cs = meta != null ? meta.colorStart : 0xFF2563EB;
            int ce = meta != null ? meta.colorEnd : 0xFF06B6D4;
            headerTitle.setText("OS Box · " + title);
            headerIconSlot.addView(OsBoxModels.createAppIcon(ctx, targetId, cs, ce));

            try {
                OsBoxWindowView holder = new OsBoxWindowView(
                        ctx, "floating", targetId, title, cs, ce, null);
                nextContent = OsBoxAppFactory.buildContent(ctx, this, holder, targetId);
                this.activeTickCallback = holder.onTickCallback;
                this.activeDestroyCallback = holder.onDestroyCallback;
            } catch (Exception e) {
                TextView err = OsBoxAppFactory.makeMuted(ctx, "Modul gagal dimuat: " + title);
                err.setGravity(Gravity.CENTER);
                err.setPadding(dp(16), dp(16), dp(16), dp(16));
                nextContent = err;
            }
        }

        contentSlot.addView(nextContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (animationsEnabled) {
            nextContent.setAlpha(0f);
            nextContent.setScaleX(0.94f);
            nextContent.setScaleY(0.94f);
            nextContent.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
        }
        refreshDock();
    }

    private View buildCompactDesktopGrid() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(10), dp(10), dp(10), dp(12));

        // Status strip
        TextView strip = new TextView(ctx);
        strip.setTypeface(OsBoxModels.fontMedium());
        strip.setTextColor(0xDDFFFFFF);
        strip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        strip.setText((isWifiConnected() ? "Wi-Fi ON" : "Non-Wi-Fi")
                + " · " + (FakeGpsManager.isEnabled(ctx) ? "GPS Palsu ON" : "GPS Normal")
                + " · Ikon iOS");
        strip.setPadding(dp(8), dp(6), dp(8), dp(6));
        strip.setBackground(OsBoxModels.roundRect(ctx, 0x88132240, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(10);
        wrap.addView(strip, slp);

        List<OsBoxModels.DesktopApp> apps = OsBoxModels.getApps();
        int cols = 3;
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(10);
                wrap.addView(row, rlp);
            }
            final OsBoxModels.DesktopApp app = apps.get(i);
            LinearLayout tile = new LinearLayout(ctx);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(2), dp(2), dp(2), dp(2));

            View ic = OsBoxModels.createAppIcon(ctx, app.id, app.colorStart, app.colorEnd);
            tile.addView(ic, new LinearLayout.LayoutParams(dp(44), dp(44)));

            TextView lbl = new TextView(ctx);
            lbl.setTypeface(OsBoxModels.fontMedium());
            lbl.setText(app.title);
            lbl.setTextColor(Color.WHITE);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            lbl.setGravity(Gravity.CENTER);
            lbl.setSingleLine(true);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = dp(4);
            tile.addView(lbl, llp);

            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    renderView(app.id);
                }
            });
            row.addView(tile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        int rem = apps.size() % cols;
        if (rem > 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
        sv.addView(wrap);
        return sv;
    }

    private void refreshDock() {
        if (dockBar == null) return;
        dockBar.removeAllViews();
        addDockChip("⊞", "Desktop", VIEW_DESKTOP);
        addDockChip("Wi-Fi", "Jaringan", OsBoxModels.APP_NETWORK);
        addDockChip("Box", "OS Box", OsBoxModels.APP_OS_HUB);
        addDockChip("Term", "Terminal", OsBoxModels.APP_TERMINAL);
        addDockChip("Note", "Catatan", OsBoxModels.APP_NOTES);
    }

    private void addDockChip(String text, String desc, final String targetId) {
        boolean active = targetId.equals(activeViewId);
        TextView tv = new TextView(ctx);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setGravity(Gravity.CENTER);
        tv.setContentDescription(desc);
        tv.setBackground(OsBoxModels.roundRect(ctx, active ? 0xFF2563EB : 0x28FFFFFF, 10,
                active ? 0x8838BDF8 : 0, active ? 1 : 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(30), 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                renderView(targetId);
            }
        });
        dockBar.addView(tv, lp);
    }

    // ---- OsBoxHost implementation ----
    @Override
    public void streamApp(String appId, View originView) {
        renderView(appId);
    }

    @Override
    public void streamCustomWindow(String title, String iconKind, int cStart, int cEnd,
                                   View content, View originView) {
        activeViewId = title;
        activeTickCallback = null;
        runAndClearDestroyCallback();
        headerTitle.setText("OS Box · " + title);
        headerIconSlot.removeAllViews();
        headerIconSlot.addView(OsBoxModels.createAppIcon(ctx, iconKind, cStart, cEnd));
        contentSlot.removeAllViews();
        contentSlot.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        refreshDock();
    }

    @Override
    public void applyTheme(String themeId) {
        currentTheme = OsBoxModels.getThemeById(themeId);
        prefs.edit().putString(OsBoxModels.KEY_THEME, currentTheme.id).apply();
        if (wallpaperView != null) {
            wallpaperView.setTheme(currentTheme);
        }
    }

    @Override
    public void setAnimationsEnabled(boolean enabled) {
        animationsEnabled = enabled;
        prefs.edit().putBoolean(OsBoxModels.KEY_ANIM, enabled).apply();
    }

    @Override
    public boolean isAnimationsEnabled() {
        return animationsEnabled;
    }

    @Override
    public String getCurrentThemeId() {
        return currentTheme.id;
    }

    @Override
    public int getOpenWindowCount() {
        return showing ? 1 : 0;
    }

    @Override
    public void closeWindow(OsBoxWindowView win) {
        renderView(VIEW_DESKTOP);
    }

    @Override
    public boolean isWifiConnected() {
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

    @Override
    public void launchAndroidPackage(String pkg) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
            }
        } catch (Exception e) {
            Toast.makeText(ctx, "Tidak dapat membuka aplikasi.", Toast.LENGTH_SHORT).show();
        }
    }
}
