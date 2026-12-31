package id.pribadi.iphone15launcher;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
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
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Clean Accessibility-only control hub (not a HOME launcher).
 * Lets the user enable the floating Accessibility shortcut and quickly access
 * Volume, Auto-PiP, Fake GPS, and OS Box Wi-Fi & Network window.
 */
public class AccessibilityHubActivity extends Activity
        implements FakeGpsManager.StatusListener, GitHubAutoUpdater.Listener {

    private static final int REQ_POST_NOTIFICATIONS = 301;

    private AudioManager audioManager;
    private TextView accStatusBadge;
    private TextView accActionBtn;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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

    private void buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(OsBoxModels.gradientRect(this, 0xFF070D1D, 0xFF0E1B36, 0));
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
        content.setPadding(dp(18), dp(20), dp(18), dp(28));

        // Header
        TextView title = new TextView(this);
        title.setTypeface(OsBoxModels.fontBold());
        title.setText("Pintasan Aksesibilitas");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        content.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setTypeface(OsBoxModels.fontRegular());
        subtitle.setText("Tombol melayang untuk Volume, Mini PiP, Fake GPS, dan jendela OS Box Wi-Fi & Jaringan. Tidak menggantikan launcher bawaan HP.");
        subtitle.setTextColor(0xB3FFFFFF);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(18);
        content.addView(subtitle, subLp);

        // Card 1: Accessibility Service Status
        LinearLayout accCard = makeCard(0xFF132240, 0x4438BDF8);
        LinearLayout accTop = new LinearLayout(this);
        accTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView accTitle = new TextView(this);
        accTitle.setTypeface(OsBoxModels.fontBold());
        accTitle.setText("Layanan Aksesibilitas");
        accTitle.setTextColor(Color.WHITE);
        accTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        accTop.addView(accTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        accStatusBadge = new TextView(this);
        accStatusBadge.setTypeface(OsBoxModels.fontBold());
        accStatusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        accStatusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        accTop.addView(accStatusBadge);
        accCard.addView(accTop);

        TextView accDesc = OsBoxAppFactory.makeMuted(this,
                "Aktifkan agar tombol melayang selalu tersedia di atas aplikasi lain.");
        LinearLayout.LayoutParams adLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adLp.topMargin = dp(6);
        adLp.bottomMargin = dp(12);
        accCard.addView(accDesc, adLp);

        accActionBtn = makeButton("Aktifkan Aksesibilitas", 0xFF2563EB, new View.OnClickListener() {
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
        content.addView(accCard, cardLp());

        // Card 2: OS Box Wi-Fi & Network Window
        LinearLayout netCard = makeCard(0xFF102A2E, 0x442DD4BF);
        TextView netTitle = new TextView(this);
        netTitle.setTypeface(OsBoxModels.fontBold());
        netTitle.setText("Wi-Fi & Jaringan (Jendela OS Box)");
        netTitle.setTextColor(Color.WHITE);
        netTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        netCard.addView(netTitle);

        wifiStatusTv = OsBoxAppFactory.makeMuted(this, "Memeriksa koneksi...");
        LinearLayout.LayoutParams wsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wsLp.topMargin = dp(4);
        wsLp.bottomMargin = dp(12);
        netCard.addView(wifiStatusTv, wsLp);

        LinearLayout netRow = new LinearLayout(this);
        netRow.setOrientation(LinearLayout.HORIZONTAL);
        netRow.addView(makeButton("Buka Wi-Fi OS Box", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_NETWORK);
            }
        }), halfLp(true));
        netRow.addView(makeButton("Jendela OS Box", 0xFF1D4ED8, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOsBoxWindow(OsBoxModels.APP_OS_HUB);
            }
        }), halfLp(false));
        netCard.addView(netRow);
        content.addView(netCard, cardLp());

        // Card 3: Volume Control
        LinearLayout volCard = makeCard(0xFF132036, 0x33FFFFFF);
        LinearLayout volTop = new LinearLayout(this);
        volTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView volTitle = new TextView(this);
        volTitle.setTypeface(OsBoxModels.fontBold());
        volTitle.setText("Kontrol Volume Media");
        volTitle.setTextColor(Color.WHITE);
        volTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        volTop.addView(volTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        volValueTv = OsBoxAppFactory.makeMuted(this, "-");
        volTop.addView(volValueTv);
        volCard.addView(volTop);

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = dp(10);
        volRow.addView(makeButton("−", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) { adjustVol(AudioManager.ADJUST_LOWER); }
        }), volBtnLp());
        volRow.addView(makeButton("Senyap", 0xFF475569, new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleMute(); }
        }), volBtnLp());
        volRow.addView(makeButton("+", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) { adjustVol(AudioManager.ADJUST_RAISE); }
        }), volBtnLp());
        volCard.addView(volRow, vrLp);
        content.addView(volCard, cardLp());

        // Card 4: Mini Video PiP
        LinearLayout pipCard = makeCard(0xFF171F3A, 0x443B82F6);
        TextView pipTitle = new TextView(this);
        pipTitle.setTypeface(OsBoxModels.fontBold());
        pipTitle.setText("Mini Video (Auto-PiP Melayang)");
        pipTitle.setTextColor(Color.WHITE);
        pipTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        pipCard.addView(pipTitle);

        TextView pipDesc = OsBoxAppFactory.makeMuted(this,
                "Deteksi otomatis semua situs web & aplikasi video. Tanpa salin link atau menu bagikan — cukup 1 ketuk dari notifikasi.");
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = dp(4);
        pdLp.bottomMargin = dp(6);
        pipCard.addView(pipDesc, pdLp);

        pipSuggestStatusTv = OsBoxAppFactory.makeMuted(this, "Memeriksa status deteksi...");
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.bottomMargin = dp(10);
        pipCard.addView(pipSuggestStatusTv, psLp);

        TextView realPipBtn = makeButton("PiP Otomatis Sekarang", 0xFF15803D, new View.OnClickListener() {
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
        pipRow.addView(makeButton("Kontrol Melayang", 0xFF1E40AF, new View.OnClickListener() {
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
        pipRow.addView(makeButton("Status & Izin PiP", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                        new Intent(AccessibilityHubActivity.this, MiniVideoPipActivity.class));
            }
        }), halfLp(false));
        pipCard.addView(pipRow);

        pipSuggestToggleBtn = makeButton("Saran Otomatis: ON", 0xFF16A34A, new View.OnClickListener() {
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
        LinearLayout gpsCard = makeCard(0xFF13261F, 0x4422C55E);
        TextView gpsTitle = new TextView(this);
        gpsTitle.setTypeface(OsBoxModels.fontBold());
        gpsTitle.setText("Fake GPS");
        gpsTitle.setTextColor(Color.WHITE);
        gpsTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        gpsCard.addView(gpsTitle);

        gpsStatusTv = OsBoxAppFactory.makeMuted(this, "OFF");
        LinearLayout.LayoutParams gsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gsLp.topMargin = dp(4);
        gsLp.bottomMargin = dp(10);
        gpsCard.addView(gpsStatusTv, gsLp);

        LinearLayout gpsRow = new LinearLayout(this);
        gpsRow.setOrientation(LinearLayout.HORIZONTAL);
        gpsToggleBtn = makeButton("Aktifkan GPS", 0xFF15803D, new View.OnClickListener() {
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
        gpsRow.addView(makeButton("Cari Lokasi", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                        new Intent(AccessibilityHubActivity.this, FakeGpsConfigActivity.class));
            }
        }), halfLp(false));
        gpsCard.addView(gpsRow);
        content.addView(gpsCard, cardLp());

        // Card 6: Auto-Update from GitHub Releases
        LinearLayout updCard = makeCard(0xFF141E33, 0x4460A5FA);
        LinearLayout updTop = new LinearLayout(this);
        updTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView updTitle = new TextView(this);
        updTitle.setTypeface(OsBoxModels.fontBold());
        updTitle.setText("Pembaruan Otomatis (GitHub)");
        updTitle.setTextColor(Color.WHITE);
        updTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        updTop.addView(updTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        updBadgeTv = new TextView(this);
        updBadgeTv.setTypeface(OsBoxModels.fontBold());
        updBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        updBadgeTv.setPadding(dp(10), dp(4), dp(10), dp(4));
        updTop.addView(updBadgeTv);
        updCard.addView(updTop);

        updStatusTv = OsBoxAppFactory.makeMuted(this, "Memeriksa versi...");
        LinearLayout.LayoutParams usLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usLp.topMargin = dp(6);
        updCard.addView(updStatusTv, usLp);

        updNotesTv = OsBoxAppFactory.makeMuted(this, "");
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

        updAutoToggleBtn = makeButton("Auto-Cek: ON", 0xFF1D4ED8, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !GitHubAutoUpdater.isAutoUpdateEnabled(AccessibilityHubActivity.this);
                GitHubAutoUpdater.setAutoUpdateEnabled(AccessibilityHubActivity.this, next);
                refreshUpdateUi(GitHubAutoUpdater.getSnapshot(AccessibilityHubActivity.this));
            }
        });
        updToggleRow.addView(updAutoToggleBtn, halfLp(true));

        updWifiToggleBtn = makeButton("Wi-Fi Saja: ON", 0xFF0F766E, new View.OnClickListener() {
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
        updActionRow.addView(makeButton("Cek Update", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GitHubAutoUpdater.checkAndUpdate(AccessibilityHubActivity.this, true, false, false, null);
            }
        }), halfLp(true));

        updPrimaryBtn = makeButton("Update Otomatis", 0xFF2563EB, new View.OnClickListener() {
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
        content.addView(updCard, cardLp());

        scroll.addView(content);
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(outer);
    }

    private LinearLayout makeCard(int fill, int stroke) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(OsBoxModels.roundRect(this, fill, 18, stroke, 1));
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

    private TextView makeButton(String text, int bg, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(OsBoxModels.fontBold());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(48));
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        tv.setBackground(OsBoxModels.roundRect(this, bg, 14, 0x26FFFFFF, 1));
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
                this, accOn ? 0xFF16A34A : 0xFFD97706, 12, 0, 0));
        if (accActionBtn != null) {
            accActionBtn.setText(accOn ? "Buka Menu Pintasan" : "Aktifkan Aksesibilitas");
            accActionBtn.setBackground(OsBoxModels.roundRect(
                    this, accOn ? 0xFF16A34A : 0xFF2563EB, 14, 0x26FFFFFF, 1));
        }

        if (wifiStatusTv != null) {
            wifiStatusTv.setText(isWifiConnected()
                    ? "Status: Wi-Fi terhubung · Ketuk untuk buka kontrol di jendela OS Box."
                    : "Status: Seluler / Offline · Ketuk untuk buka panel Wi-Fi & MiFi OS Box.");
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
            pipSuggestToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, pipSuggestOn ? 0xFF16A34A : 0xFF475569, 14, 0x26FFFFFF, 1));
        }

        boolean gpsOn = FakeGpsManager.isEnabled(this);
        if (gpsStatusTv != null) {
            gpsStatusTv.setText(gpsOn
                    ? "ON · " + FakeGpsManager.getSavedLabel(this)
                    : "OFF · Lokasi normal (" + FakeGpsManager.getSavedLabel(this) + ")");
        }
        if (gpsToggleBtn != null) {
            gpsToggleBtn.setText(gpsOn ? "Matikan GPS" : "Aktifkan GPS");
            gpsToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, gpsOn ? 0xFFDC2626 : 0xFF15803D, 14, 0x26FFFFFF, 1));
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

    private void refreshUpdateUi(GitHubAutoUpdater.Snapshot snap) {
        if (isFinishing() || isDestroyed() || updBadgeTv == null || updStatusTv == null) return;

        String verInfo = "Versi terpasang: v" + GitHubAutoUpdater.getInstalledVersionName(this)
                + " (Build " + GitHubAutoUpdater.getInstalledVersionCode(this) + ")";
        String badge;
        int badgeColor;
        boolean showProgress = false;
        String primaryText = "Update Sekarang";
        int primaryColor = 0xFF2563EB;

        switch (snap.state) {
            case CHECKING:
                badge = "CEK...";
                badgeColor = 0xFF2563EB;
                primaryText = "Mengecek...";
                break;
            case UP_TO_DATE:
                badge = "TERBARU";
                badgeColor = 0xFF16A34A;
                primaryText = "Sudah Terbaru";
                primaryColor = 0xFF334155;
                break;
            case UPDATE_AVAILABLE:
                badge = "UPDATE";
                badgeColor = 0xFF2563EB;
                primaryText = GitHubAutoUpdater.canInstallPackages(this)
                        ? "Unduh & Pasang" : "Izinkan Install";
                primaryColor = GitHubAutoUpdater.canInstallPackages(this)
                        ? 0xFF16A34A : 0xFFD97706;
                break;
            case DOWNLOADING:
                badge = snap.progressPct + "%";
                badgeColor = 0xFF0284C7;
                showProgress = true;
                primaryText = "Mengunduh...";
                break;
            case READY_TO_INSTALL:
                badge = "SIAP";
                badgeColor = 0xFF16A34A;
                primaryText = "Pasang Update";
                primaryColor = 0xFF16A34A;
                break;
            case INSTALLING:
                badge = "PASANG";
                badgeColor = 0xFF16A34A;
                showProgress = true;
                primaryText = "Memasang...";
                break;
            case NEEDS_PERMISSION:
                badge = "IZIN";
                badgeColor = 0xFFD97706;
                primaryText = "Izinkan Install";
                primaryColor = 0xFFD97706;
                break;
            case ERROR:
                badge = "INFO";
                badgeColor = 0xFFDC2626;
                primaryText = "Coba Update";
                break;
            default:
                badge = "SIAP";
                badgeColor = 0xFF475569;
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
            updAutoToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, autoOn ? 0xFF1D4ED8 : 0xFF334155, 14, 0x26FFFFFF, 1));
        }

        boolean wifiOnly = GitHubAutoUpdater.isWifiOnly(this);
        if (updWifiToggleBtn != null) {
            updWifiToggleBtn.setText(wifiOnly ? "Wi-Fi Saja: ON" : "Semua Jaringan");
            updWifiToggleBtn.setBackground(OsBoxModels.roundRect(
                    this, wifiOnly ? 0xFF0F766E : 0xFF475569, 14, 0x26FFFFFF, 1));
        }

        if (updPrimaryBtn != null) {
            updPrimaryBtn.setText(primaryText);
            updPrimaryBtn.setBackground(OsBoxModels.roundRect(
                    this, primaryColor, 14, 0x26FFFFFF, 1));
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
