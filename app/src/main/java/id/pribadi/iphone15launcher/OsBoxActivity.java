package id.pribadi.iphone15launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Primary Mini Desktop OS Launcher ("OS Box").
 * Replaces the standard grid launcher: clicking desktop icons, widgets, dock items,
 * or command chips dynamically streams live, draggable, multi-window app interfaces from OS Box.
 */
public class OsBoxActivity extends Activity
        implements OsBoxAppFactory.OsBoxHost,
        OsBoxWindowView.WindowListener,
        FakeGpsManager.StatusListener {

    private SharedPreferences prefs;
    private AudioManager audioManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Locale idLocale = Locale.forLanguageTag("id-ID");

    private OsBoxModels.DesktopTheme currentTheme;
    private boolean animationsEnabled = true;

    private FrameLayout rootFrame;
    private OsBoxModels.DesktopWallpaperView wallpaperView;
    private LinearLayout mainColumn;
    private TextView topActiveTitle;
    private TextView topBatteryTv;
    private TextView topClockTv;
    private View topWifiDot;
    private View topGpsDot;

    private FrameLayout windowLayer;
    private LinearLayout dockRow;
    private LinearLayout androidAppsGrid;

    // Interactive Desktop Widgets
    private TextView widgetClockTv;
    private TextView widgetDateTv;
    private TextView widgetRamTv;
    private ProgressBar widgetRamBar;
    private TextView widgetGpsBtn;
    private TextView widgetVolTv;

    private final List<OsBoxWindowView> windows = new ArrayList<>();
    private OsBoxWindowView focusedWindow;
    private int cascadeIndex = 0;
    private int batteryPct = 100;
    private boolean batteryCharging = false;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            try { updateLiveStatus(); } catch (Exception ignored) {}
            for (OsBoxWindowView w : new ArrayList<>(windows)) {
                if (!w.minimized && w.onTickCallback != null) {
                    try { w.onTickCallback.run(); } catch (Exception ignored) {}
                }
            }
            handler.postDelayed(this, 1000L);
        }
    };

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                applyBatteryIntent(intent);
            }
        }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && (Intent.ACTION_PACKAGE_ADDED.equals(intent.getAction())
                    || Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction()))) {
                loadAndroidAppsForDesktop();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences(OsBoxModels.PREFS_NAME, MODE_PRIVATE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        currentTheme = OsBoxModels.getThemeById(prefs.getString(OsBoxModels.KEY_THEME, "midnight"));
        animationsEnabled = prefs.getBoolean(OsBoxModels.KEY_ANIM, true);

        configureEdgeToEdge();
        buildDesktopUi();

        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent sticky = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? registerReceiver(batteryReceiver, f, Context.RECEIVER_NOT_EXPORTED)
                    : registerReceiver(batteryReceiver, f);
            applyBatteryIntent(sticky);
        } catch (Exception ignored) {
        }

        try {
            IntentFilter pkgFilter = new IntentFilter();
            pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
            pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgFilter.addDataScheme("package");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(pkgReceiver, pkgFilter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(pkgReceiver, pkgFilter);
            }
        } catch (Exception ignored) {
        }

        loadAndroidAppsForDesktop();
        updateLiveStatus();

        // Check if launched with a specific OS Box app request (e.g. Wi-Fi & Network from Accessibility)
        final String startApp = getIntent() != null ? getIntent().getStringExtra("stream_app") : null;
        if (!TextUtils.isEmpty(startApp) && windowLayer != null) {
            windowLayer.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    streamApp(startApp, null);
                }
            });
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        final String target = intent != null ? intent.getStringExtra("stream_app") : null;
        if (!TextUtils.isEmpty(target) && windowLayer != null) {
            windowLayer.post(new Runnable() {
                @Override
                public void run() {
                    streamApp(target, null);
                }
            });
        }
    }

    private void configureEdgeToEdge() {
        try {
            Window window = getWindow();
            if (window == null) return;
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false);
            } else {
                @SuppressWarnings("deprecation")
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
                window.getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Exception ignored) {
        }
    }

    private int dp(int val) {
        return OsBoxModels.dp(this, val);
    }

    private void buildDesktopUi() {
        // Outer dimmed translucent scrim so OS Box feels like its own floating window over any app
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xA6030712);
        scrim.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                int left;
                int right;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                    top = sys.top;
                    bottom = sys.bottom;
                    left = sys.left;
                    right = sys.right;
                } else {
                    @SuppressWarnings("deprecation")
                    int t = insets.getSystemWindowInsetTop();
                    @SuppressWarnings("deprecation")
                    int b = insets.getSystemWindowInsetBottom();
                    @SuppressWarnings("deprecation")
                    int l = insets.getSystemWindowInsetLeft();
                    @SuppressWarnings("deprecation")
                    int r = insets.getSystemWindowInsetRight();
                    top = t;
                    bottom = b;
                    left = l;
                    right = r;
                }
                v.setPadding(left + dp(8), top + dp(10), right + dp(8), bottom + dp(10));
                return insets;
            }
        });
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        rootFrame = new FrameLayout(this);
        rootFrame.setClickable(true);
        rootFrame.setElevation(dp(18));
        rootFrame.setBackground(OsBoxModels.roundRect(this, 0xFF060B18, 24, 0x5538BDF8, dp(1)));
        rootFrame.setClipToOutline(true);

        // Layer 0: Atmospheric Desktop Wallpaper
        wallpaperView = new OsBoxModels.DesktopWallpaperView(this);
        wallpaperView.setTheme(currentTheme);
        rootFrame.addView(wallpaperView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 1: Main Vertical Shell (Top Menu Bar + Workspace + Floating Dock)
        mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);

        buildTopMenuBar(mainColumn);

        // Center Workspace: Desktop Grid Layer underneath, Floating Multi-Window Layer on top
        FrameLayout workspace = new FrameLayout(this);
        workspace.addView(buildDesktopLayer(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        windowLayer = new FrameLayout(this);
        workspace.addView(windowLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mainColumn.addView(workspace, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        buildFloatingDock(mainColumn);

        rootFrame.addView(mainColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrim.addView(rootFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(scrim);
    }

    // ---- TOP OS MENU BAR ----
    private void buildTopMenuBar(LinearLayout parent) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));
        bar.setBackgroundColor(0x88090F1E);

        // OS Box logo trigger
        LinearLayout brandPill = new LinearLayout(this);
        brandPill.setOrientation(LinearLayout.HORIZONTAL);
        brandPill.setGravity(Gravity.CENTER_VERTICAL);
        brandPill.setPadding(dp(10), dp(5), dp(10), dp(5));
        brandPill.setBackground(OsBoxModels.gradientRect(this, 0xFF2563EB, 0xFF06B6D4, 14));
        brandPill.setMinimumHeight(dp(32));

        TextView brandTv = new TextView(this);
        brandTv.setTypeface(OsBoxModels.fontBold());
        brandTv.setText("OS Box");
        brandTv.setTextColor(Color.WHITE);
        brandTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        brandPill.addView(brandTv);
        brandPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                streamApp(OsBoxModels.APP_OS_HUB, v);
            }
        });
        bar.addView(brandPill);

        topActiveTitle = new TextView(this);
        topActiveTitle.setTypeface(OsBoxModels.fontMedium());
        topActiveTitle.setText("Desktop");
        topActiveTitle.setTextColor(0xCCFFFFFF);
        topActiveTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        topActiveTitle.setSingleLine(true);
        topActiveTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        atLp.leftMargin = dp(10);
        atLp.rightMargin = dp(6);
        bar.addView(topActiveTitle, atLp);

        topWifiDot = makeStatusDot(0xFF64748B, "Status Wi-Fi");
        bar.addView(topWifiDot, makeDotLp(6));

        topGpsDot = makeStatusDot(0xFF22C55E, "Fake GPS Aktif");
        topGpsDot.setVisibility(View.GONE);
        bar.addView(topGpsDot, makeDotLp(6));

        topBatteryTv = new TextView(this);
        topBatteryTv.setTypeface(OsBoxModels.fontMedium());
        topBatteryTv.setText("100%");
        topBatteryTv.setTextColor(0xDDFFFFFF);
        topBatteryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = dp(8);
        bar.addView(topBatteryTv, bLp);

        topClockTv = new TextView(this);
        topClockTv.setTypeface(OsBoxModels.fontBold());
        topClockTv.setText("00:00");
        topClockTv.setTextColor(Color.WHITE);
        topClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        topClockTv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                streamApp(OsBoxModels.APP_CLOCK, v);
            }
        });
        bar.addView(topClockTv);

        TextView closeOsBtn = new TextView(this);
        closeOsBtn.setTypeface(OsBoxModels.fontBold());
        closeOsBtn.setText("×");
        closeOsBtn.setTextColor(Color.WHITE);
        closeOsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        closeOsBtn.setGravity(Gravity.CENTER);
        closeOsBtn.setContentDescription("Tutup jendela OS Box");
        closeOsBtn.setBackground(OsBoxModels.roundRect(this, 0xCCDC2626, 12, 0x33FFFFFF, 1));
        closeOsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(30), dp(30));
        clp.leftMargin = dp(8);
        bar.addView(closeOsBtn, clp);

        parent.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View makeStatusDot(int color, String desc) {
        View d = new View(this);
        d.setContentDescription(desc);
        d.setBackground(OsBoxModels.roundRect(this, color, 6, 0, 0));
        return d;
    }

    private LinearLayout.LayoutParams makeDotLp(int rightMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(8), dp(8));
        lp.rightMargin = dp(rightMarginDp);
        return lp;
    }

    // ---- DESKTOP LAYER (Widgets + Dynamic Stream Bar + Icon Grid + Installed Apps) ----
    private View buildDesktopLayer() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(18));

        // 1. Live Interactive Desktop Widgets Row
        content.addView(buildDesktopWidgetsRow());

        // 2. Dynamic OS Box Command / Stream Bar
        content.addView(buildQuickStreamBar());

        // 3. Built-in OS Box Desktop App Grid
        TextView gridHdr = new TextView(this);
        gridHdr.setTypeface(OsBoxModels.fontBold());
        gridHdr.setText("DESKTOP · MODUL OS BOX");
        gridHdr.setTextColor(0x99FFFFFF);
        gridHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ghLp.topMargin = dp(12);
        ghLp.bottomMargin = dp(8);
        content.addView(gridHdr, ghLp);

        content.addView(buildOsAppsGrid());

        // 4. Real Installed Android Apps Section
        TextView devHdr = new TextView(this);
        devHdr.setTypeface(OsBoxModels.fontBold());
        devHdr.setText("APLIKASI PERANGKAT");
        devHdr.setTextColor(0x99FFFFFF);
        devHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        LinearLayout.LayoutParams dhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dhLp.topMargin = dp(16);
        dhLp.bottomMargin = dp(8);
        content.addView(devHdr, dhLp);

        androidAppsGrid = new LinearLayout(this);
        androidAppsGrid.setOrientation(LinearLayout.VERTICAL);
        content.addView(androidAppsGrid);

        scroll.addView(content);
        return scroll;
    }

    private View buildDesktopWidgetsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(10);
        row.setLayoutParams(rLp);

        // Left: Live Clock & RAM Pulse Widget (tap streams Monitor/Clock)
        LinearLayout clockCard = new LinearLayout(this);
        clockCard.setOrientation(LinearLayout.VERTICAL);
        clockCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        clockCard.setBackground(OsBoxModels.roundRect(this, 0x88101C33, 20, 0x33FFFFFF, 1));

        widgetClockTv = new TextView(this);
        widgetClockTv.setTypeface(OsBoxModels.fontBold());
        widgetClockTv.setTextColor(Color.WHITE);
        widgetClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        widgetClockTv.setText("00:00");
        clockCard.addView(widgetClockTv);

        widgetDateTv = new TextView(this);
        widgetDateTv.setTypeface(OsBoxModels.fontRegular());
        widgetDateTv.setTextColor(0xBBFFFFFF);
        widgetDateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        clockCard.addView(widgetDateTv);

        widgetRamTv = new TextView(this);
        widgetRamTv.setTypeface(OsBoxModels.fontMedium());
        widgetRamTv.setTextColor(0xFF38BDF8);
        widgetRamTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        widgetRamTv.setText("RAM: -");
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = dp(8);
        clockCard.addView(widgetRamTv, rl);

        widgetRamBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        widgetRamBar.setMax(100);
        LinearLayout.LayoutParams rb = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        rb.topMargin = dp(4);
        clockCard.addView(widgetRamBar, rb);

        clockCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                streamApp(OsBoxModels.APP_MONITOR, v);
            }
        });

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        leftLp.rightMargin = dp(6);
        row.addView(clockCard, leftLp);

        // Right: Interactive Functional Quick Control Deck
        LinearLayout ctrlCard = new LinearLayout(this);
        ctrlCard.setOrientation(LinearLayout.VERTICAL);
        ctrlCard.setGravity(Gravity.CENTER_VERTICAL);
        ctrlCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        ctrlCard.setBackground(OsBoxModels.roundRect(this, 0x88101C33, 20, 0x33FFFFFF, 1));

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView volMinus = makeMiniBtn("-", 0xFF1E293B, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustMediaVolume(AudioManager.ADJUST_LOWER);
            }
        });
        widgetVolTv = new TextView(this);
        widgetVolTv.setTypeface(OsBoxModels.fontBold());
        widgetVolTv.setTextColor(Color.WHITE);
        widgetVolTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        widgetVolTv.setGravity(Gravity.CENTER);
        widgetVolTv.setText("Vol");

        TextView volPlus = makeMiniBtn("+", 0xFF1E293B, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adjustMediaVolume(AudioManager.ADJUST_RAISE);
            }
        });
        volRow.addView(volMinus, new LinearLayout.LayoutParams(0, dp(36), 1f));
        volRow.addView(widgetVolTv, new LinearLayout.LayoutParams(0, dp(36), 1f));
        volRow.addView(volPlus, new LinearLayout.LayoutParams(0, dp(36), 1f));
        ctrlCard.addView(volRow);

        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = dp(6);

        widgetGpsBtn = makeMiniBtn("GPS OFF", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FakeGpsManager.Result res = FakeGpsManager.toggle(OsBoxActivity.this);
                if (res == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
                    Toast.makeText(OsBoxActivity.this,
                            "Pilih aplikasi di Opsi Pengembang → Lokasi palsu.", Toast.LENGTH_LONG).show();
                    OsBoxAppFactory.safeStart(OsBoxActivity.this,
                            new Intent(OsBoxActivity.this, FakeGpsConfigActivity.class));
                }
                updateLiveStatus();
            }
        });
        toggleRow.addView(widgetGpsBtn, miniHalfLp(true));

        TextView pipBtn = makeMiniBtn("Mini PiP", 0xFF1D4ED8, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!QuickAssistAccessibilityService.triggerAutoPipIfRunning()) {
                    streamApp(OsBoxModels.APP_MEDIA, v);
                }
            }
        });
        toggleRow.addView(pipBtn, miniHalfLp(false));
        ctrlCard.addView(toggleRow, trLp);

        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams uRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uRowLp.topMargin = dp(6);

        TextView netBtn = makeMiniBtn("MiFi", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                streamApp(OsBoxModels.APP_NETWORK, v);
            }
        });
        utilRow.addView(netBtn, miniHalfLp(true));

        TextView accBtn = makeMiniBtn("Akses", 0xFF475569, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (QuickAssistAccessibilityService.isConnected()) {
                    QuickAssistAccessibilityService.toggleMenuIfRunning();
                } else {
                    OsBoxAppFactory.safeStart(OsBoxActivity.this,
                            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }
            }
        });
        utilRow.addView(accBtn, miniHalfLp(false));
        ctrlCard.addView(utilRow, uRowLp);

        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rightLp.leftMargin = dp(6);
        row.addView(ctrlCard, rightLp);

        return row;
    }

    private LinearLayout.LayoutParams miniHalfLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        if (left) lp.rightMargin = dp(3);
        else lp.leftMargin = dp(3);
        return lp;
    }

    private TextView makeMiniBtn(String label, int bg, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(OsBoxModels.roundRect(this, bg, 10, 0x26FFFFFF, 1));
        tv.setOnClickListener(click);
        return tv;
    }

    private View buildQuickStreamBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(6), dp(6));
        bar.setBackground(OsBoxModels.roundRect(this, 0x99111C33, 16, 0x4438BDF8, 1));

        final EditText input = new EditText(this);
        input.setHint("Alirkan aplikasi dari OS Box (mis: terminal, catatan)...");
        input.setHintTextColor(0x88FFFFFF);
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        bar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable launchQuery = new Runnable() {
            @Override
            public void run() {
                String q = input.getText().toString().trim().toLowerCase(Locale.ROOT);
                input.setText("");
                if (q.isEmpty()) {
                    streamApp(OsBoxModels.APP_OS_HUB, input);
                    return;
                }
                for (OsBoxModels.DesktopApp app : OsBoxModels.getApps()) {
                    if (app.title.toLowerCase(Locale.ROOT).contains(q)
                            || app.id.contains(q)
                            || app.subtitle.toLowerCase(Locale.ROOT).contains(q)) {
                        streamApp(app.id, input);
                        return;
                    }
                }
                // Stream a dynamic custom window if no preset matches!
                TextView customBody = new TextView(OsBoxActivity.this);
                customBody.setTypeface(OsBoxModels.fontMedium());
                customBody.setText("Jendela dinamis dialirkan untuk:\n\"" + q + "\"\n\nKetuk OS Box Hub untuk menambahkan modul.");
                customBody.setTextColor(Color.WHITE);
                customBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                customBody.setPadding(dp(16), dp(16), dp(16), dp(16));
                streamCustomWindow(q, OsBoxModels.APP_OS_HUB, 0xFF2563EB, 0xFF06B6D4, customBody, input);
            }
        };

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    launchQuery.run();
                    return true;
                }
                return false;
            }
        });

        TextView goBtn = makeMiniBtn("Stream +", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchQuery.run();
            }
        });
        goBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        goBtn.setMinimumHeight(dp(36));
        bar.addView(goBtn);
        wrap.addView(bar);

        return wrap;
    }

    private View buildOsAppsGrid() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int widthDp = Math.round(dm.widthPixels / dm.density);
        int cols = widthDp >= 600 ? 6 : 4;

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);

        List<OsBoxModels.DesktopApp> apps = OsBoxModels.getApps();
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(10);
                grid.addView(row, rlp);
            }
            final OsBoxModels.DesktopApp app = apps.get(i);
            View tile = makeDesktopIconTile(app);
            row.addView(tile, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        int rem = apps.size() % cols;
        if (rem > 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
        return grid;
    }

    private View makeDesktopIconTile(final OsBoxModels.DesktopApp app) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(4), dp(4), dp(4), dp(4));
        tile.setMinimumHeight(dp(76));

        View icon = OsBoxModels.createAppIcon(
                this, app.id, app.colorStart, app.colorEnd);
        tile.addView(icon, new LinearLayout.LayoutParams(dp(50), dp(50)));

        TextView label = new TextView(this);
        label.setTypeface(OsBoxModels.fontMedium());
        label.setText(app.title);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setShadowLayer(4f, 0f, 1f, 0xCC000000);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(5);
        tile.addView(label, llp);

        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                streamApp(app.id, v);
            }
        });
        return tile;
    }

    private void loadAndroidAppsForDesktop() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AndroidShortcut> loaded = new ArrayList<>();
                try {
                    final PackageManager pm = getPackageManager();
                    Intent main = new Intent(Intent.ACTION_MAIN, null);
                    main.addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> resolved = pm.queryIntentActivities(main, 0);
                    String self = getPackageName();
                    if (resolved != null) {
                        for (ResolveInfo ri : resolved) {
                            if (ri == null || ri.activityInfo == null) continue;
                            String pkg = ri.activityInfo.packageName;
                            if (TextUtils.isEmpty(pkg) || self.equals(pkg)) continue;
                            try {
                                loaded.add(new AndroidShortcut(String.valueOf(ri.loadLabel(pm)), pkg, ri.loadIcon(pm)));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    Collections.sort(loaded, new Comparator<AndroidShortcut>() {
                        @Override
                        public int compare(AndroidShortcut a, AndroidShortcut b) {
                            return a.label.compareToIgnoreCase(b.label);
                        }
                    });
                } catch (Exception ignored) {
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed() || androidAppsGrid == null) return;
                        renderAndroidAppsGrid(loaded);
                    }
                });
            }
        }).start();
    }

    private void renderAndroidAppsGrid(List<AndroidShortcut> apps) {
        androidAppsGrid.removeAllViews();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int widthDp = Math.round(dm.widthPixels / dm.density);
        int cols = widthDp >= 600 ? 6 : 4;

        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(10);
                androidAppsGrid.addView(row, rlp);
            }
            final AndroidShortcut item = apps.get(i);
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(4), dp(4), dp(4), dp(4));

            ImageView iv = new ImageView(this);
            iv.setImageDrawable(item.icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(iv, new LinearLayout.LayoutParams(dp(44), dp(44)));

            TextView tv = new TextView(this);
            tv.setTypeface(OsBoxModels.fontRegular());
            tv.setText(item.label);
            tv.setTextColor(0xEEFFFFFF);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setShadowLayer(4f, 0f, 1f, 0xCC000000);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = dp(4);
            tile.addView(tv, tl);

            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchAndroidPackage(item.pkg);
                }
            });
            row.addView(tile, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        int rem = apps.size() % cols;
        if (rem > 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    // ---- BOTTOM FLOATING GLASS DOCK ----
    private void buildFloatingDock(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);

        dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER);
        dockRow.setPadding(dp(10), dp(8), dp(10), dp(8));
        dockRow.setBackground(OsBoxModels.roundRect(this, 0xAA0F1A30, 24, 0x44FFFFFF, 1));

        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapLp.setMargins(dp(12), dp(6), dp(12), dp(8));

        scroll.addView(dockRow);
        parent.addView(scroll, wrapLp);
        refreshDock();
    }

    private void refreshDock() {
        if (dockRow == null) return;
        dockRow.removeAllViews();

        // Show Desktop / Minimize All quick icon
        TextView deskBtn = new TextView(this);
        deskBtn.setTypeface(OsBoxModels.fontBold());
        deskBtn.setText("⌂");
        deskBtn.setTextColor(Color.WHITE);
        deskBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        deskBtn.setGravity(Gravity.CENTER);
        deskBtn.setContentDescription("Tampilkan Desktop");
        deskBtn.setBackground(OsBoxModels.roundRect(this, 0x44FFFFFF, 14, 0x22FFFFFF, 1));
        deskBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (OsBoxWindowView w : windows) {
                    w.minimized = true;
                    w.setVisibility(View.GONE);
                }
                focusedWindow = null;
                updateTopActiveTitle();
                refreshDock();
            }
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        dLp.setMargins(dp(4), 0, dp(8), 0);
        dockRow.addView(deskBtn, dLp);

        // Pinned OS Box apps
        for (final OsBoxModels.DesktopApp app : OsBoxModels.getApps()) {
            if (!app.pinnedInDock) continue;
            final OsBoxWindowView existing = findWindowByAppId(app.id);
            dockRow.addView(makeDockItem(app.id, app.title, app.colorStart, app.colorEnd,
                    existing != null, existing != null && !existing.minimized && existing == focusedWindow,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (existing != null) {
                                restoreAndFocus(existing);
                            } else {
                                streamApp(app.id, v);
                            }
                        }
                    }));
        }

        // Open non-pinned windows dynamically shown in dock
        for (final OsBoxWindowView w : windows) {
            OsBoxModels.DesktopApp meta = OsBoxModels.getAppById(w.appId);
            if (meta != null && meta.pinnedInDock) continue;
            int cs = meta != null ? meta.colorStart : 0xFF2563EB;
            int ce = meta != null ? meta.colorEnd : 0xFF06B6D4;
            dockRow.addView(makeDockItem(w.appId, w.windowTitle, cs, ce,
                    true, !w.minimized && w == focusedWindow,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            restoreAndFocus(w);
                        }
                    }));
        }
    }

    private View makeDockItem(String iconKind, String title, int cStart, int cEnd,
                              boolean isOpen, boolean isActive, View.OnClickListener click) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setContentDescription(title);
        item.setMinimumWidth(dp(48));

        View icon = OsBoxModels.createAppIcon(this, iconKind, cStart, cEnd);
        item.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        View dot = new View(this);
        dot.setBackground(OsBoxModels.roundRect(
                this, isActive ? 0xFF38BDF8 : 0xAAFFFFFF, 4, 0, 0));
        dot.setVisibility(isOpen ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(isActive ? 14 : 6), dp(4));
        dotLp.topMargin = dp(3);
        item.addView(dot, dotLp);

        item.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), 0, dp(4), 0);
        item.setLayoutParams(lp);
        return item;
    }

    // ---- WINDOW STREAMING ENGINE ----
    @Override
    public void streamApp(String appId, View originView) {
        OsBoxModels.DesktopApp app = OsBoxModels.getAppById(appId);
        if (app == null) return;

        // If already open (except OS Hub/Terminal multi-instance allowed? focus existing for clarity)
        OsBoxWindowView existing = findWindowByAppId(appId);
        if (existing != null) {
            restoreAndFocus(existing);
            return;
        }

        String winId = UUID.randomUUID().toString();
        OsBoxWindowView win = new OsBoxWindowView(
                this, winId, app.id, app.title, app.colorStart, app.colorEnd, this);
        View content = OsBoxAppFactory.buildContent(this, this, win, app.id);
        win.setContentView(content);
        attachAndAnimateWindow(win, originView);
    }

    @Override
    public void streamCustomWindow(String title, String iconKind, int cStart, int cEnd,
                                   View content, View originView) {
        String winId = UUID.randomUUID().toString();
        OsBoxWindowView win = new OsBoxWindowView(
                this, winId, iconKind, title, cStart, cEnd, this);
        win.setContentView(content);
        attachAndAnimateWindow(win, originView);
    }

    private void attachAndAnimateWindow(OsBoxWindowView win, View originView) {
        if (windowLayer == null) return;
        int spaceW = windowLayer.getWidth();
        int spaceH = windowLayer.getHeight();
        if (spaceW <= 0 || spaceH <= 0) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            spaceW = dm.widthPixels;
            spaceH = Math.round(dm.heightPixels * 0.78f);
        }

        boolean compact = spaceW < dp(560);
        int w = compact ? Math.round(spaceW * 0.92f) : Math.min(dp(420), Math.round(spaceW * 0.56f));
        int h = compact ? Math.round(spaceH * 0.76f) : Math.min(dp(480), Math.round(spaceH * 0.72f));

        int offsetStep = (cascadeIndex % 5) * dp(18);
        cascadeIndex++;

        int left = Math.max(dp(6), Math.min(Math.max(dp(6), spaceW - w - dp(6)),
                ((spaceW - w) / 2) + offsetStep - dp(12)));
        int top = Math.max(dp(8), Math.min(Math.max(dp(8), spaceH - h - dp(8)),
                ((spaceH - h) / 2) + offsetStep - dp(20)));

        win.savedX = left;
        win.savedY = top;
        win.savedW = w;
        win.savedH = h;

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = left;
        lp.topMargin = top;

        windows.add(win);
        windowLayer.addView(win, lp);
        setFocusedWindow(win);

        // Compute origin vector so the window visibly streams out from the clicked icon/element
        float ox = 0f;
        float oy = dp(80);
        if (originView != null) {
            int[] origLoc = new int[2];
            int[] layerLoc = new int[2];
            originView.getLocationOnScreen(origLoc);
            windowLayer.getLocationOnScreen(layerLoc);
            float origCx = origLoc[0] - layerLoc[0] + originView.getWidth() / 2f;
            float origCy = origLoc[1] - layerLoc[1] + originView.getHeight() / 2f;
            ox = origCx - (left + w / 2f);
            oy = origCy - (top + h / 2f);
        }
        win.playStreamIn(ox, oy, animationsEnabled);
        refreshDock();
    }

    private OsBoxWindowView findWindowByAppId(String appId) {
        for (OsBoxWindowView w : windows) {
            if (appId.equals(w.appId)) return w;
        }
        return null;
    }

    private void restoreAndFocus(OsBoxWindowView win) {
        win.minimized = false;
        win.setVisibility(View.VISIBLE);
        win.bringToFront();
        setFocusedWindow(win);
        if (animationsEnabled) {
            win.setScaleX(0.92f);
            win.setScaleY(0.92f);
            win.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).start();
        }
        refreshDock();
    }

    private void setFocusedWindow(OsBoxWindowView target) {
        focusedWindow = target;
        for (OsBoxWindowView w : windows) {
            w.setFocusedState(w == target);
        }
        if (target != null) {
            target.bringToFront();
        }
        updateTopActiveTitle();
    }

    private void updateTopActiveTitle() {
        if (topActiveTitle != null) {
            topActiveTitle.setText(focusedWindow != null && !focusedWindow.minimized
                    ? focusedWindow.windowTitle : "Desktop");
        }
    }

    @Override
    public void onFocus(OsBoxWindowView win) {
        if (focusedWindow != win) {
            setFocusedWindow(win);
            refreshDock();
        }
    }

    @Override
    public void onMinimize(OsBoxWindowView win) {
        win.minimized = true;
        win.setVisibility(View.GONE);
        if (focusedWindow == win) {
            focusedWindow = findTopVisibleWindow();
            if (focusedWindow != null) {
                setFocusedWindow(focusedWindow);
            } else {
                updateTopActiveTitle();
            }
        }
        refreshDock();
    }

    @Override
    public void onToggleMaximize(OsBoxWindowView win) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) win.getLayoutParams();
        if (lp == null || windowLayer == null) return;
        if (!win.maximized) {
            win.savedX = lp.leftMargin;
            win.savedY = lp.topMargin;
            win.savedW = lp.width;
            win.savedH = lp.height;
            lp.leftMargin = 0;
            lp.topMargin = 0;
            lp.width = windowLayer.getWidth();
            lp.height = windowLayer.getHeight();
            win.setMaximizedVisual(true);
        } else {
            lp.leftMargin = win.savedX;
            lp.topMargin = win.savedY;
            lp.width = win.savedW;
            lp.height = win.savedH;
            win.setMaximizedVisual(false);
        }
        win.setLayoutParams(lp);
        setFocusedWindow(win);
    }

    @Override
    public void onClose(final OsBoxWindowView win) {
        closeWindow(win);
    }

    @Override
    public void closeWindow(final OsBoxWindowView win) {
        windows.remove(win);
        if (win.onDestroyCallback != null) {
            Runnable cb = win.onDestroyCallback;
            win.onDestroyCallback = null;
            try { cb.run(); } catch (Exception ignored) {}
        }
        if (focusedWindow == win) {
            focusedWindow = findTopVisibleWindow();
        }
        win.playCloseOut(animationsEnabled, new Runnable() {
            @Override
            public void run() {
                if (windowLayer != null) {
                    try { windowLayer.removeView(win); } catch (Exception ignored) {}
                }
            }
        });
        updateTopActiveTitle();
        refreshDock();
    }

    private OsBoxWindowView findTopVisibleWindow() {
        for (int i = windows.size() - 1; i >= 0; i--) {
            OsBoxWindowView w = windows.get(i);
            if (!w.minimized && w.getVisibility() == View.VISIBLE) return w;
        }
        return null;
    }

    // ---- HOST CALLBACKS ----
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
        return windows.size();
    }

    @Override
    public boolean isWifiConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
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
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka aplikasi.", Toast.LENGTH_SHORT).show();
        }
    }

    private void adjustMediaVolume(int dir) {
        if (audioManager == null) return;
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        updateLiveStatus();
    }

    private void applyBatteryIntent(Intent bi) {
        if (bi == null) return;
        int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = Math.max(1, bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (lvl >= 0) {
            batteryPct = Math.round((lvl * 100f) / scale);
        }
        batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        if (topBatteryTv != null) {
            topBatteryTv.setText((batteryCharging ? "⚡ " : "") + batteryPct + "%");
        }
    }

    private void updateLiveStatus() {
        Date now = new Date();
        String hm = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now);
        String fullDate = new SimpleDateFormat("EEEE, d MMM", idLocale).format(now);

        if (topClockTv != null) topClockTv.setText(hm);
        if (widgetClockTv != null) widgetClockTv.setText(hm);
        if (widgetDateTv != null) widgetDateTv.setText(fullDate);

        boolean wifi = isWifiConnected();
        if (topWifiDot != null) {
            topWifiDot.setBackground(OsBoxModels.roundRect(
                    this, wifi ? 0xFF22C55E : 0xFF64748B, 6, 0, 0));
        }

        boolean gpsOn = FakeGpsManager.isEnabled(this);
        if (topGpsDot != null) topGpsDot.setVisibility(gpsOn ? View.VISIBLE : View.GONE);
        if (widgetGpsBtn != null) {
            widgetGpsBtn.setText(gpsOn ? "GPS ON" : "GPS OFF");
            widgetGpsBtn.setBackground(OsBoxModels.roundRect(
                    this, gpsOn ? 0xFF15803D : 0xFF334155, 10, 0x26FFFFFF, 1));
        }

        if (audioManager != null && widgetVolTv != null) {
            int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            widgetVolTv.setText(Math.round((cur * 100f) / max) + "%");
        }

        if (widgetRamTv != null && widgetRamBar != null) {
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    long totalMb = Math.max(1, mi.totalMem / (1024L * 1024L));
                    long usedMb = Math.max(0, (mi.totalMem - mi.availMem) / (1024L * 1024L));
                    int pct = (int) Math.min(100, (usedMb * 100L) / totalMb);
                    widgetRamTv.setText("RAM: " + pct + "% · " + batteryPct + "%");
                    widgetRamBar.setProgress(pct);
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        if (isFinishing() || isDestroyed()) return;
        updateLiveStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        FakeGpsManager.addListener(this);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        FakeGpsManager.removeListener(this);
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        FakeGpsManager.removeListener(this);
        handler.removeCallbacks(ticker);
        for (OsBoxWindowView w : windows) {
            if (w.onDestroyCallback != null) w.onDestroyCallback.run();
        }
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) {}
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (focusedWindow != null && !focusedWindow.minimized && windows.size() > 1) {
            onMinimize(focusedWindow);
        } else {
            finish();
        }
    }

    private static final class AndroidShortcut {
        final String label;
        final String pkg;
        final Drawable icon;

        AndroidShortcut(String label, String pkg, Drawable icon) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
        }
    }
}
