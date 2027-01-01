package id.pribadi.iphone15launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Clean light iOS-style Accessibility-only control hub (not a HOME launcher).
 * Lets the user enable & customize the floating Accessibility shortcut and quickly access
 * OS Box (Ruang Virtual Apps, Wi-Fi & Terminal), Volume, Auto-PiP, Fake GPS, and Auto-Update.
 */
public class AccessibilityHubActivity extends Activity
        implements FakeGpsManager.StatusListener, GitHubAutoUpdater.Listener {

    private static final int REQ_POST_NOTIFICATIONS = 301;
    private static final int REQ_BACKUP_EXPORT = 302;
    private static final int REQ_BACKUP_IMPORT = 303;

    // Light iOS Grouped Palette
    private static final int BG_GROUPED = 0xFFF2F2F7;
    private static final int CARD_WHITE = 0xFFFFFFFF;
    private static final int CARD_BORDER = 0xFFE5E5EA;
    private static final int TEXT_PRIMARY = 0xFF1C1C1E;
    private static final int TEXT_SECONDARY = 0xFF6C6C70;
    private static final int BTN_SECONDARY_BG = 0xFFE5E5EA;

    private static final int IOS_BLUE = 0xFF007AFF;
    private static final int IOS_GREEN = 0xFF34C759;
    private static final int IOS_RED = 0xFFFF3B30;
    private static final int IOS_ORANGE = 0xFFFF9500;
    private static final int IOS_TEAL = 0xFF0D9488;
    private static final int IOS_INDIGO = 0xFF5856D6;

    private AudioManager audioManager;
    private TextView accStatusBadge;
    private TextView accActionBtn;
    private TextView bubbleSizeValTv;
    private TextView bubbleAlphaValTv;
    private TextView volValueTv;
    private TextView pipSuggestStatusTv;
    private TextView pipSuggestToggleBtn;
    private TextView gpsStatusTv;
    private TextView gpsToggleBtn;
    private TextView wifiStatusTv;
    private TextView updBadgeTv;
    private TextView updStatusTv;
    private TextView updNotesTv;
    private ProgressBar updProgressBar;
    private TextView updAutoToggleBtn;
    private TextView updWifiToggleBtn;
    private TextView updPrimaryBtn;
    private LinearLayout updDiagBox;
    private TextView updDiagTv;
    private TextView updCopyShaBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppCheckHelper.configureAppCheck(this, getIntent());
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (GitHubAutoUpdater.isAutoUpdateEnabled(this)) {
            UpdateCheckJobService.schedule(this);
        }
        configureEdgeToEdge();
        buildUi();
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
                WindowInsetsController ctrl = window.getInsetsController();
                if (ctrl != null) {
                    ctrl.setSystemBarsAppearance(
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            } else {
                @SuppressWarnings("deprecation")
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
                window.getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Exception ignored) {
        }
    }

    private int dp(int val) {
        return OsBoxModels.dp(this, val);
    }

    private TextView makeHubTitle(String text) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(TEXT_PRIMARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        return tv;
    }

    private TextView makeHubMuted(String text) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontRegular());
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        return tv;
    }

    private void buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(BG_GROUPED);
        outer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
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
                v.setPadding(left, top, right, bottom);
                return insets;
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(28));

        // Header
        TextView title = new TextView(this);
        title.setTypeface(OsBoxModels.fontBold());
        title.setText("Pintasan Aksesibilitas");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        content.addView(title);

        TextView subtitle = makeHubMuted(
                "Kontrol ringan untuk OS Box (Ruang Virtual & Jaringan), Volume, Auto-PiP, dan Fake GPS. Tidak menggantikan launcher bawaan HP.");
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(16);
        content.addView(subtitle, subLp);

        // Card 1: Accessibility Service Status & Floating Bubble Appearance
        LinearLayout accCard = makeCard();
        LinearLayout accTop = new LinearLayout(this);
        accTop.setGravity(Gravity.CENTER_VERTICAL);
        accTop.addView(makeHubTitle("Layanan Aksesibilitas"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        accStatusBadge = new TextView(this);
        accStatusBadge.setTypeface(OsBoxModels.fontBold());
        accStatusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        accStatusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        accTop.addView(accStatusBadge);
        accCard.addView(accTop);

        TextView accDesc = makeHubMuted(
                "Aktifkan agar tombol melayang selalu tersedia di atas aplikasi lain.");
        LinearLayout.LayoutParams adLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adLp.topMargin = dp(4);
        adLp.bottomMargin = dp(12);
        accCard.addView(accDesc, adLp);

        accActionBtn = makeButton("Aktifkan Aksesibilitas", IOS_BLUE, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (QuickAssistAccessibilityService.isConnected()) {
                    QuickAssistAccessibilityService.toggleMenuIfRunning();
                } else {
                    OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                            new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }
            }
        });
        accCard.addView(accActionBtn);

        // Divider inside Card 1 for bubble customization
        View div = new View(this);
        div.setBackgroundColor(CARD_BORDER);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        divLp.topMargin = dp(14);
        divLp.bottomMargin = dp(10);
        accCard.addView(div, divLp);

        TextView customHdr = new TextView(this);
        customHdr.setTypeface(OsBoxModels.fontBold());
        customHdr.setText("Tampilan Tombol Melayang");
        customHdr.setTextColor(TEXT_PRIMARY);
        customHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        accCard.addView(customHdr);

        // Bubble Size SeekBar
        int initSize = QuickAssistAccessibilityService.getBubbleSizeDp(this);
        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = dp(6);
        sizeRow.addView(makeHubMuted("Ukuran tombol"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bubbleSizeValTv = new TextView(this);
        bubbleSizeValTv.setTypeface(OsBoxModels.fontBold());
        bubbleSizeValTv.setText(initSize + " dp");
        bubbleSizeValTv.setTextColor(IOS_BLUE);
        bubbleSizeValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sizeRow.addView(bubbleSizeValTv);
        accCard.addView(sizeRow, srLp);

        SeekBar sizeSeek = new SeekBar(this);
        sizeSeek.setMax(QuickAssistAccessibilityService.MAX_BUBBLE_SIZE_DP
                - QuickAssistAccessibilityService.MIN_BUBBLE_SIZE_DP);
        sizeSeek.setProgress(initSize - QuickAssistAccessibilityService.MIN_BUBBLE_SIZE_DP);
        sizeSeek.setMinimumHeight(dp(48));
        sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int dpVal = QuickAssistAccessibilityService.MIN_BUBBLE_SIZE_DP + progress;
                bubbleSizeValTv.setText(dpVal + " dp");
                if (fromUser) {
                    QuickAssistAccessibilityService.setBubbleSizeDp(AccessibilityHubActivity.this, dpVal);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        accCard.addView(sizeSeek);

        // Bubble Opacity SeekBar
        int initAlpha = QuickAssistAccessibilityService.getBubbleAlphaPct(this);
        LinearLayout alphaRow = new LinearLayout(this);
        alphaRow.setGravity(Gravity.CENTER_VERTICAL);
        alphaRow.addView(makeHubMuted("Transparansi tombol"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bubbleAlphaValTv = new TextView(this);
        bubbleAlphaValTv.setTypeface(OsBoxModels.fontBold());
        bubbleAlphaValTv.setText(initAlpha + "%");
        bubbleAlphaValTv.setTextColor(IOS_BLUE);
        bubbleAlphaValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        alphaRow.addView(bubbleAlphaValTv);
        accCard.addView(alphaRow);

        SeekBar alphaSeek = new SeekBar(this);
        alphaSeek.setMax(QuickAssistAccessibilityService.MAX_BUBBLE_ALPHA_PCT
                - QuickAssistAccessibilityService.MIN_BUBBLE_ALPHA_PCT);
        alphaSeek.setProgress(initAlpha - QuickAssistAccessibilityService.MIN_BUBBLE_ALPHA_PCT);
        alphaSeek.setMinimumHeight(dp(48));
        alphaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = QuickAssistAccessibilityService.MIN_BUBBLE_ALPHA_PCT + progress;
                bubbleAlphaValTv.setText(pct + "%");
                if (fromUser) {
                    QuickAssistAccessibilityService.setBubbleAlphaPct(AccessibilityHubActivity.this, pct);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        accCard.addView(alphaSeek);

        content.addView(accCard, cardLp());

        // Card 2: OS Box Ruang Virtual, Wi-Fi & Terminal
        LinearLayout netCard = makeCard();
        netCard.addView(makeHubTitle("OS Box · Ruang Virtual & Jaringan"));

        wifiStatusTv = makeHubMuted("Memeriksa koneksi...");
        LinearLayout.LayoutParams wsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wsLp.topMargin = dp(4);
        wsLp.bottomMargin = dp(12);
        netCard.addView(wifiStatusTv, wsLp);

        LinearLayout netRow = new LinearLayout(this);
        netRow.setOrientation(LinearLayout.HORIZONTAL);
        netRow.addView(makeButton("Ruang Virtual Apps", IOS_INDIGO, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_ANDROID_APPS);
            }
        }), halfLp(true));
        netRow.addView(makeButton("Wi-Fi & MiFi OS Box", IOS_TEAL, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_NETWORK);
            }
        }), halfLp(false));
        netCard.addView(netRow);

        LinearLayout osRow2 = new LinearLayout(this);
        osRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams os2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        os2Lp.topMargin = dp(8);
        osRow2.addView(makeButton("Terminal Jaringan", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_TERMINAL);
            }
        }), halfLp(true));
        osRow2.addView(makeButton("Desktop OS Box", IOS_BLUE, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_OS_HUB);
            }
        }), halfLp(false));
        netCard.addView(osRow2, os2Lp);
        content.addView(netCard, cardLp());

        // Card 2b: Gemini AI Assistant (Firebase AI Logic)
        LinearLayout aiCard = makeCard();
        aiCard.addView(makeHubTitle("Asisten Gemini AI"));
        TextView aiDesc = makeHubMuted(
                "Tanya jawab streaming, ringkasan, dan bantuan cepat lewat Firebase AI Logic (tanpa perlu API key). Bisa juga dipakai di Terminal dengan perintah 'ai <pertanyaan>'.");
        LinearLayout.LayoutParams aiDescLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aiDescLp.topMargin = dp(4);
        aiDescLp.bottomMargin = dp(10);
        aiCard.addView(aiDesc, aiDescLp);
        aiCard.addView(makeButton("Buka Asisten Gemini AI", IOS_INDIGO, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_AI);
            }
        }));
        content.addView(aiCard, cardLp());

        // Card 3: Volume Control
        LinearLayout volCard = makeCard();
        LinearLayout volTop = new LinearLayout(this);
        volTop.setGravity(Gravity.CENTER_VERTICAL);
        volTop.addView(makeHubTitle("Kontrol Volume Media"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        volValueTv = makeHubMuted("-");
        volTop.addView(volValueTv);
        volCard.addView(volTop);

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = dp(10);
        volRow.addView(makeButton("−", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); }
        }), volBtnLp());
        volRow.addView(makeButton("Senyap", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleMute(); }
        }), volBtnLp());
        volRow.addView(makeButton("+", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); }
        }), volBtnLp());
        volCard.addView(volRow, vrLp);
        content.addView(volCard, cardLp());

        // Card 4: Mini Video PiP
        LinearLayout pipCard = makeCard();
        pipCard.addView(makeHubTitle("Mini Video (Auto-PiP Melayang)"));

        TextView pipDesc = makeHubMuted(
                "Deteksi otomatis semua situs web & aplikasi video. Tanpa salin link atau menu bagikan — cukup 1 ketuk dari notifikasi.");
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = dp(4);
        pdLp.bottomMargin = dp(6);
        pipCard.addView(pipDesc, pdLp);

        pipSuggestStatusTv = makeHubMuted("Memeriksa status deteksi...");
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.bottomMargin = dp(10);
        pipCard.addView(pipSuggestStatusTv, psLp);

        TextView realPipBtn = makeButton("PiP Otomatis Sekarang", IOS_GREEN, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SmartAutoPipEngine.launch(AccessibilityHubActivity.this, "", "", false);
            }
        });
        LinearLayout.LayoutParams rpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        rpLp.bottomMargin = dp(8);
        pipCard.addView(realPipBtn, rpLp);

        LinearLayout pipRow = new LinearLayout(this);
        pipRow.setOrientation(LinearLayout.HORIZONTAL);
        pipRow.addView(makeButton("Kontrol Melayang", IOS_BLUE, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!QuickAssistAccessibilityService.triggerAutoPipIfRunning()) {
                    Toast.makeText(AccessibilityHubActivity.this,
                            "Aktifkan Layanan Aksesibilitas terlebih dahulu.", Toast.LENGTH_SHORT).show();
                    OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                            new Intent(AccessibilityHubActivity.this, MiniVideoPipActivity.class));
                }
            }
        }), halfLp(true));
        pipRow.addView(makeButton("Status & Izin PiP", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                        new Intent(AccessibilityHubActivity.this, MiniVideoPipActivity.class));
            }
        }), halfLp(false));
        pipCard.addView(pipRow);

        pipSuggestToggleBtn = makeButton("Saran Otomatis: ON", IOS_GREEN, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !AutoPipSuggestionNotifier.isEnabled(AccessibilityHubActivity.this);
                AutoPipSuggestionNotifier.setEnabled(AccessibilityHubActivity.this, next);
                if (next) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(
                                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                REQ_POST_NOTIFICATIONS);
                    } else if (!VideoPlaybackDetector.hasNotificationAccess(AccessibilityHubActivity.this)) {
                        Toast.makeText(AccessibilityHubActivity.this,
                                "Aktifkan Akses Notifikasi agar video di semua situs terdeteksi otomatis.",
                                Toast.LENGTH_LONG).show();
                        OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } else {
                        IosNotificationService.requestPipReevaluation();
                    }
                }
                refreshStatus();
            }
        });
        LinearLayout.LayoutParams pstLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        pstLp.topMargin = dp(8);
        pipCard.addView(pipSuggestToggleBtn, pstLp);
        content.addView(pipCard, cardLp());

        // Card 5: Fake GPS
        LinearLayout gpsCard = makeCard();
        gpsCard.addView(makeHubTitle("Fake GPS"));

        gpsStatusTv = makeHubMuted("OFF");
        LinearLayout.LayoutParams gsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gsLp.topMargin = dp(4);
        gsLp.bottomMargin = dp(10);
        gpsCard.addView(gpsStatusTv, gsLp);

        LinearLayout gpsRow = new LinearLayout(this);
        gpsRow.setOrientation(LinearLayout.HORIZONTAL);
        gpsToggleBtn = makeButton("Aktifkan GPS", IOS_GREEN, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FakeGpsManager.Result res = FakeGpsManager.toggle(AccessibilityHubActivity.this);
                if (res == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
                    Toast.makeText(AccessibilityHubActivity.this,
                            "Pilih aplikasi di Opsi Pengembang → Lokasi palsu.", Toast.LENGTH_LONG).show();
                    OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                            new Intent(AccessibilityHubActivity.this, FakeGpsConfigActivity.class));
                }
                refreshStatus();
            }
        });
        gpsRow.addView(gpsToggleBtn, halfLp(true));
        gpsRow.addView(makeButton("Favorit & Cari", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                        new Intent(AccessibilityHubActivity.this, FakeGpsConfigActivity.class));
            }
        }), halfLp(false));
        gpsCard.addView(gpsRow);
        content.addView(gpsCard, cardLp());

        // Card 6: Auto-Update from GitHub Releases
        LinearLayout updCard = makeCard();
        LinearLayout updTop = new LinearLayout(this);
        updTop.setGravity(Gravity.CENTER_VERTICAL);
        updTop.addView(makeHubTitle("Pembaruan Otomatis (GitHub)"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        updBadgeTv = new TextView(this);
        updBadgeTv.setTypeface(OsBoxModels.fontBold());
        updBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        updBadgeTv.setPadding(dp(10), dp(4), dp(10), dp(4));
        updTop.addView(updBadgeTv);
        updCard.addView(updTop);

        updStatusTv = makeHubMuted("Memeriksa versi...");
        LinearLayout.LayoutParams usLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usLp.topMargin = dp(6);
        updCard.addView(updStatusTv, usLp);

        updNotesTv = makeHubMuted("");
        updNotesTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        updNotesTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        unLp.topMargin = dp(4);
        updCard.addView(updNotesTv, unLp);

        updProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updProgressBar.setMax(100);
        updProgressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams upbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        upbLp.topMargin = dp(8);
        updCard.addView(updProgressBar, upbLp);

        LinearLayout updToggleRow = new LinearLayout(this);
        updToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams utrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        utrLp.topMargin = dp(10);
        utrLp.bottomMargin = dp(8);

        updAutoToggleBtn = makeButton("Auto-Cek: ON", IOS_BLUE, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !GitHubAutoUpdater.isAutoUpdateEnabled(AccessibilityHubActivity.this);
                GitHubAutoUpdater.setAutoUpdateEnabled(AccessibilityHubActivity.this, next);
                refreshUpdateUi(GitHubAutoUpdater.getSnapshot(AccessibilityHubActivity.this));
            }
        });
        updToggleRow.addView(updAutoToggleBtn, halfLp(true));

        updWifiToggleBtn = makeButton("Wi-Fi Saja: ON", IOS_TEAL, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !GitHubAutoUpdater.isWifiOnly(AccessibilityHubActivity.this);
                GitHubAutoUpdater.setWifiOnly(AccessibilityHubActivity.this, next);
                refreshUpdateUi(GitHubAutoUpdater.getSnapshot(AccessibilityHubActivity.this));
            }
        });
        updToggleRow.addView(updWifiToggleBtn, halfLp(false));
        updCard.addView(updToggleRow, utrLp);

        LinearLayout updActionRow = new LinearLayout(this);
        updActionRow.setOrientation(LinearLayout.HORIZONTAL);
        updActionRow.addView(makeButton("Cek Update", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GitHubAutoUpdater.checkAndUpdate(AccessibilityHubActivity.this, true, false, false, null);
            }
        }), halfLp(true));

        updPrimaryBtn = makeButton("Update Otomatis", IOS_BLUE, Color.WHITE, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!GitHubAutoUpdater.canInstallPackages(AccessibilityHubActivity.this)) {
                    OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                            GitHubAutoUpdater.createInstallPermissionIntent(AccessibilityHubActivity.this));
                    return;
                }
                GitHubAutoUpdater.downloadAndInstallSavedUpdate(AccessibilityHubActivity.this);
            }
        });
        updActionRow.addView(updPrimaryBtn, halfLp(false));
        updCard.addView(updActionRow);

        // SHA-1 Signature Diagnostics Box
        updDiagBox = new LinearLayout(this);
        updDiagBox.setOrientation(LinearLayout.VERTICAL);
        updDiagBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        updDiagBox.setBackground(OsBoxModels.roundRect(this, BG_GROUPED, 12, CARD_BORDER, 1));
        LinearLayout.LayoutParams diagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        diagLp.topMargin = dp(10);

        updDiagTv = new TextView(this);
        updDiagTv.setTypeface(Typeface.MONOSPACE);
        updDiagTv.setTextColor(TEXT_SECONDARY);
        updDiagTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        updDiagTv.setLineSpacing(dp(2), 1.0f);
        updDiagBox.addView(updDiagTv);

        updCopyShaBtn = makeButton("Salin Info SHA-1", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyShaDiagnostics();
            }
        });
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        csLp.topMargin = dp(8);
        updDiagBox.addView(updCopyShaBtn, csLp);
        updCard.addView(updDiagBox, diagLp);

        // Zero-permission local JSON backup & restore
        View backupDiv = new View(this);
        backupDiv.setBackgroundColor(CARD_BORDER);
        LinearLayout.LayoutParams bdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        bdLp.topMargin = dp(12);
        bdLp.bottomMargin = dp(8);
        updCard.addView(backupDiv, bdLp);

        TextView backupHint = makeHubMuted(
                "Cadangkan favorit Fake GPS, Ruang Virtual & pengaturan sebelum memasang ulang bila kunci tanda tangan berbeda.");
        backupHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams bhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bhLp.bottomMargin = dp(8);
        updCard.addView(backupHint, bhLp);

        LinearLayout backupRow = new LinearLayout(this);
        backupRow.setOrientation(LinearLayout.HORIZONTAL);
        backupRow.addView(makeButton("Simpan Cadangan", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchBackupExport();
            }
        }), halfLp(true));
        backupRow.addView(makeButton("Pulihkan Data", BTN_SECONDARY_BG, TEXT_PRIMARY, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchBackupImport();
            }
        }), halfLp(false));
        updCard.addView(backupRow);

        content.addView(updCard, cardLp());

        scroll.addView(content);
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(outer);
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(OsBoxModels.roundRect(this, CARD_WHITE, 18, CARD_BORDER, 1));
        card.setElevation(dp(2));
        return card;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        return lp;
    }

    private LinearLayout.LayoutParams halfLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        if (left) lp.rightMargin = dp(5);
        else lp.leftMargin = dp(5);
        return lp;
    }

    private LinearLayout.LayoutParams volBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private TextView makeButton(String text, int bg, int textColor, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(48));
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        int stroke = (bg == BTN_SECONDARY_BG) ? 0xFFD1D1D6 : 0x00000000;
        tv.setBackground(OsBoxModels.roundRect(this, bg, 14, stroke, stroke == 0 ? 0 : 1));
        tv.setOnClickListener(click);
        return tv;
    }

    private void openOsBoxWindow(String appId) {
        if (QuickAssistAccessibilityService.showFloatingOsBoxIfRunning(appId)) {
            moveTaskToBack(true);
            return;
        }
        Intent i = new Intent(this, OsBoxActivity.class);
        i.putExtra("stream_app", appId);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        OsBoxAppFactory.safeStart(this, i);
    }

    private void adjustVol(int dir) {
        if (audioManager == null) return;
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        refreshStatus();
    }

    private void toggleMute() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        audioManager.setStreamVolume(
                AudioManager.STREAM_MUSIC, cur > 0 ? 0 : Math.max(1, max / 2), AudioManager.FLAG_SHOW_UI);
        refreshStatus();
    }

    private boolean isWifiConnected() {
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

    private void refreshStatus() {
        if (isFinishing() || isDestroyed() || accStatusBadge == null) return;
        boolean accOn = QuickAssistAccessibilityService.isConnected();
        accStatusBadge.setText(accOn ? "AKTIF" : "NONAKTIF");
        accStatusBadge.setTextColor(Color.WHITE);
        accStatusBadge.setBackground(OsBoxModels.roundRect(
                this, accOn ? IOS_GREEN : IOS_ORANGE, 12, 0, 0));
        if (accActionBtn != null) {
            accActionBtn.setText(accOn ? "Buka Menu Pintasan" : "Aktifkan Aksesibilitas");
            accActionBtn.setTextColor(Color.WHITE);
            accActionBtn.setBackground(OsBoxModels.roundRect(
                    this, accOn ? IOS_GREEN : IOS_BLUE, 14, 0, 0));
        }

        if (wifiStatusTv != null) {
            wifiStatusTv.setText(isWifiConnected()
                    ? "Wi-Fi terhubung · Buka Ruang Virtual Apps, panel Wi-Fi/MiFi, atau Terminal Jaringan."
                    : "Seluler / Offline · Buka Ruang Virtual Apps, panel Wi-Fi/MiFi, atau Terminal Jaringan.");
        }

        if (audioManager != null && volValueTv != null) {
            try {
                int max = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                volValueTv.setText(Math.round((cur * 100f) / max) + "%");
            } catch (Exception ignored) {
                volValueTv.setText("-");
            }
        }

        boolean pipSuggestOn = AutoPipSuggestionNotifier.isEnabled(this);
        boolean notifAccess = VideoPlaybackDetector.hasNotificationAccess(this);
        boolean canPost = AutoPipSuggestionNotifier.canPostNotifications(this);
        int mutedCount = AutoPipSuggestionNotifier.getMutedPackageCount(this);
        if (pipSuggestStatusTv != null) {
            if (!pipSuggestOn) {
                pipSuggestStatusTv.setText("Notifikasi saran otomatis: NONAKTIF");
            } else if (!notifAccess) {
                pipSuggestStatusTv.setText("Perlu Akses Notifikasi (ketuk Status & Izin PiP) agar video semua situs terdeteksi.");
            } else if (!canPost) {
                pipSuggestStatusTv.setText("Izin notifikasi aplikasi belum aktif — ketuk tombol Saran Otomatis untuk mengizinkan.");
            } else {
                String extra = mutedCount > 0 ? " · " + mutedCount + " app diabaikan" : "";
                pipSuggestStatusTv.setText("Aktif untuk semua situs web & aplikasi video" + extra + ".");
            }
        }
        if (pipSuggestToggleBtn != null) {
            pipSuggestToggleBtn.setText(pipSuggestOn
                    ? "Saran Otomatis Semua Situs: ON"
                    : "Saran Otomatis Semua Situs: OFF");
            pipSuggestToggleBtn.setTextColor(pipSuggestOn ? Color.WHITE : TEXT_PRIMARY);
            pipSuggestToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, pipSuggestOn ? IOS_GREEN : BTN_SECONDARY_BG, 14,
                    pipSuggestOn ? 0 : 0xFFD1D1D6, pipSuggestOn ? 0 : 1));
        }

        boolean gpsOn = FakeGpsManager.isEnabled(this);
        if (gpsStatusTv != null) {
            int favCount = FakeGpsManager.getFavorites(this).size();
            String favInfo = favCount > 0 ? " · " + favCount + " favorit" : "";
            gpsStatusTv.setText((gpsOn
                    ? "ON · " + FakeGpsManager.getSavedLabel(this)
                    : "OFF · Lokasi normal (" + FakeGpsManager.getSavedLabel(this) + ")") + favInfo);
        }
        if (gpsToggleBtn != null) {
            gpsToggleBtn.setText(gpsOn ? "Matikan GPS" : "Aktifkan GPS");
            gpsToggleBtn.setTextColor(Color.WHITE);
            gpsToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, gpsOn ? IOS_RED : IOS_GREEN, 14, 0, 0));
        }

        refreshUpdateUi(GitHubAutoUpdater.getSnapshot(this));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            boolean granted = grantResults != null
                    && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                IosNotificationService.requestPipReevaluation();
            } else {
                Toast.makeText(this,
                        "Izin notifikasi diperlukan agar saran Mini PiP muncul otomatis.",
                        Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        }
    }

    private void copyShaDiagnostics() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                String summary = GitHubAutoUpdater.getDiagnosticSummary(this);
                cm.setPrimaryClip(ClipData.newPlainText("SHA-1 Info", summary));
                Toast.makeText(this, "Info SHA-1 berhasil disalin.", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) {
            Toast.makeText(this, "Gagal menyalin info SHA-1.", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchBackupExport() {
        try {
            startActivityForResult(SettingsBackupHelper.createExportIntent(this), REQ_BACKUP_EXPORT);
        } catch (Exception ignored) {
            Toast.makeText(this, "Pemilih dokumen tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchBackupImport() {
        try {
            startActivityForResult(SettingsBackupHelper.createImportIntent(), REQ_BACKUP_IMPORT);
        } catch (Exception ignored) {
            Toast.makeText(this, "Pemilih dokumen tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (requestCode == REQ_BACKUP_EXPORT) {
            try {
                String msg = SettingsBackupHelper.exportToUri(this, uri);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal menyimpan cadangan: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_BACKUP_IMPORT) {
            try {
                String msg = SettingsBackupHelper.importFromUri(this, uri);
                QuickAssistAccessibilityService.applyBubbleAppearanceIfRunning();
                refreshStatus();
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal memulihkan data: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void refreshUpdateUi(GitHubAutoUpdater.Snapshot snap) {
        if (isFinishing() || isDestroyed() || updBadgeTv == null || updStatusTv == null) return;

        String verInfo = "Versi terpasang: v" + GitHubAutoUpdater.getInstalledVersionName(this)
                + " (Build " + GitHubAutoUpdater.getInstalledVersionCode(this) + ")";
        String badge;
        int badgeColor;
        boolean showProgress = false;
        String primaryText = "Update Sekarang";
        int primaryColor = IOS_BLUE;
        int primaryTextColor = Color.WHITE;

        switch (snap.state) {
            case CHECKING:
                badge = "CEK...";
                badgeColor = IOS_BLUE;
                primaryText = "Mengecek...";
                break;
            case UP_TO_DATE:
                badge = "TERBARU";
                badgeColor = IOS_GREEN;
                primaryText = "Sudah Terbaru";
                primaryColor = BTN_SECONDARY_BG;
                primaryTextColor = TEXT_PRIMARY;
                break;
            case UPDATE_AVAILABLE:
                badge = "UPDATE";
                badgeColor = IOS_BLUE;
                primaryText = GitHubAutoUpdater.canInstallPackages(this)
                        ? "Unduh & Pasang" : "Izinkan Install";
                primaryColor = GitHubAutoUpdater.canInstallPackages(this)
                        ? IOS_GREEN : IOS_ORANGE;
                break;
            case DOWNLOADING:
                badge = snap.progressPct + "%";
                badgeColor = IOS_BLUE;
                showProgress = true;
                primaryText = "Mengunduh...";
                break;
            case READY_TO_INSTALL:
                badge = "SIAP";
                badgeColor = IOS_GREEN;
                primaryText = "Pasang Update";
                primaryColor = IOS_GREEN;
                break;
            case INSTALLING:
                badge = "PASANG";
                badgeColor = IOS_GREEN;
                showProgress = true;
                primaryText = "Memasang...";
                break;
            case NEEDS_PERMISSION:
                badge = "IZIN";
                badgeColor = IOS_ORANGE;
                primaryText = "Izinkan Install";
                primaryColor = IOS_ORANGE;
                break;
            case ERROR:
                badge = "INFO";
                badgeColor = IOS_RED;
                primaryText = "Coba Update";
                break;
            default:
                badge = "SIAP";
                badgeColor = TEXT_SECONDARY;
                primaryText = GitHubAutoUpdater.canInstallPackages(this)
                        ? "Update Sekarang" : "Izinkan Install";
                break;
        }

        updBadgeTv.setText(badge);
        updBadgeTv.setTextColor(Color.WHITE);
        updBadgeTv.setBackground(OsBoxModels.roundRect(this, badgeColor, 12, 0, 0));
        updStatusTv.setText(verInfo + "\n" + snap.statusMessage);

        if (updNotesTv != null) {
            if (!TextUtils.isEmpty(snap.latestNotes)
                    && (snap.state == GitHubAutoUpdater.State.UPDATE_AVAILABLE
                    || snap.state == GitHubAutoUpdater.State.READY_TO_INSTALL
                    || snap.state == GitHubAutoUpdater.State.NEEDS_PERMISSION)) {
                updNotesTv.setText("Catatan " + snap.latestTag + ": " + snap.latestNotes);
                updNotesTv.setVisibility(View.VISIBLE);
            } else {
                updNotesTv.setVisibility(View.GONE);
            }
        }

        if (updProgressBar != null) {
            updProgressBar.setVisibility(showProgress ? View.VISIBLE : View.GONE);
            updProgressBar.setProgress(snap.progressPct);
        }

        boolean autoOn = GitHubAutoUpdater.isAutoUpdateEnabled(this);
        if (updAutoToggleBtn != null) {
            updAutoToggleBtn.setText(autoOn ? "Auto-Cek: ON" : "Auto-Cek: OFF");
            updAutoToggleBtn.setTextColor(autoOn ? Color.WHITE : TEXT_PRIMARY);
            updAutoToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, autoOn ? IOS_BLUE : BTN_SECONDARY_BG, 14,
                    autoOn ? 0 : 0xFFD1D1D6, autoOn ? 0 : 1));
        }

        boolean wifiOnly = GitHubAutoUpdater.isWifiOnly(this);
        if (updWifiToggleBtn != null) {
            updWifiToggleBtn.setText(wifiOnly ? "Wi-Fi Saja: ON" : "Semua Jaringan");
            updWifiToggleBtn.setTextColor(wifiOnly ? Color.WHITE : TEXT_PRIMARY);
            updWifiToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, wifiOnly ? IOS_TEAL : BTN_SECONDARY_BG, 14,
                    wifiOnly ? 0 : 0xFFD1D1D6, wifiOnly ? 0 : 1));
        }

        if (updPrimaryBtn != null) {
            updPrimaryBtn.setText(primaryText);
            updPrimaryBtn.setTextColor(primaryTextColor);
            updPrimaryBtn.setBackground(OsBoxModels.roundRect(
                    this, primaryColor, 14,
                    primaryColor == BTN_SECONDARY_BG ? 0xFFD1D1D6 : 0,
                    primaryColor == BTN_SECONDARY_BG ? 1 : 0));
        }

        if (updDiagBox != null && updDiagTv != null) {
            boolean mismatch = snap.signatureStatus == GitHubAutoUpdater.SignatureStatus.MISMATCH;
            String instSha = TextUtils.isEmpty(snap.installedSha1) ? "-" : snap.installedSha1;
            StringBuilder diag = new StringBuilder();
            diag.append("SHA-1 Terpasang:\n").append(instSha);
            if (!TextUtils.isEmpty(snap.remoteApkSha1)) {
                diag.append("\n\nSHA-1 Rilis");
                if (!TextUtils.isEmpty(snap.latestTag)) {
                    diag.append(" (").append(snap.latestTag).append(")");
                }
                diag.append(":\n").append(snap.remoteApkSha1);
            }
            if (mismatch) {
                diag.append("\n\nStatus: BERBEDA — update langsung diblokir oleh Android.");
                updDiagBox.setBackground(OsBoxModels.roundRect(this, 0xFFFFF1F0, 12, IOS_RED, 1));
                updDiagTv.setTextColor(0xFFB42318);
                updBadgeTv.setText("BEDA KUNCI");
                updBadgeTv.setBackground(OsBoxModels.roundRect(this, IOS_RED, 12, 0, 0));
            } else {
                updDiagBox.setBackground(OsBoxModels.roundRect(this, BG_GROUPED, 12, CARD_BORDER, 1));
                updDiagTv.setTextColor(TEXT_SECONDARY);
            }
            updDiagTv.setText(diag.toString());
        }
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        if (isFinishing() || isDestroyed()) return;
        refreshStatus();
    }

    @Override
    public void onUpdateStateChanged(GitHubAutoUpdater.Snapshot snapshot) {
        if (isFinishing() || isDestroyed()) return;
        refreshUpdateUi(snapshot);
    }

    @Override
    protected void onResume() {
        super.onResume();
        GitHubAutoUpdater.setHubInForeground(true);
        FakeGpsManager.addListener(this);
        GitHubAutoUpdater.addListener(this);
        refreshStatus();
        GitHubAutoUpdater.checkAutomaticallyIfDue(this);
    }

    @Override
    protected void onPause() {
        GitHubAutoUpdater.setHubInForeground(false);
        super.onPause();
        FakeGpsManager.removeListener(this);
        GitHubAutoUpdater.removeListener(this);
    }
}
