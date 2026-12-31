package id.pribadi.iphone15launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Clean Accessibility-only control hub (not a HOME launcher).
 * Lets the user enable the floating Accessibility shortcut and quickly access
 * Volume, Auto-PiP, Fake GPS, and OS Box Wi-Fi & Network window.
 */
public class AccessibilityHubActivity extends Activity implements FakeGpsManager.StatusListener {

    private AudioManager audioManager;
    private TextView accStatusBadge;
    private TextView accActionBtn;
    private TextView volValueTv;
    private TextView gpsStatusTv;
    private TextView gpsToggleBtn;
    private TextView wifiStatusTv;
    private TextView ssStatusBadge;
    private TextView ssInfoTv;
    private TextView ssGestureBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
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

        // Card 1B: Silent 3-Finger Screenshot
        LinearLayout ssCard = makeCard(0xFF1A1936, 0x44818CF8);
        LinearLayout ssTop = new LinearLayout(this);
        ssTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView ssTitle = new TextView(this);
        ssTitle.setTypeface(OsBoxModels.fontBold());
        ssTitle.setText("Screenshot 3 Jari Senyap");
        ssTitle.setTextColor(Color.WHITE);
        ssTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        ssTop.addView(ssTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ssStatusBadge = new TextView(this);
        ssStatusBadge.setTypeface(OsBoxModels.fontBold());
        ssStatusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        ssStatusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        ssTop.addView(ssStatusBadge);
        ssCard.addView(ssTop);

        ssInfoTv = OsBoxAppFactory.makeMuted(this, "Memeriksa status screenshot senyap...");
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        siLp.topMargin = dp(6);
        siLp.bottomMargin = dp(10);
        ssCard.addView(ssInfoTv, siLp);

        TextView ssHint = OsBoxAppFactory.makeMuted(this,
                "Tanpa bunyi, tanpa notifikasi, tanpa toast. Mode aman (tanpa ubah sentuhan): tekan lama tombol melayang atau ketuk SS Senyap di menu melayang.");
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.bottomMargin = dp(12);
        ssCard.addView(ssHint, shLp);

        LinearLayout ssRow = new LinearLayout(this);
        ssRow.setOrientation(LinearLayout.HORIZONTAL);
        ssRow.addView(makeButton("Tes SS Senyap", 0xFF4F46E5, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runSilentScreenshotTest();
            }
        }), halfLp(true));
        ssGestureBtn = makeButton("Gestur 3 Jari: OFF", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleThreeFingerToggle();
            }
        });
        ssRow.addView(ssGestureBtn, halfLp(false));
        ssCard.addView(ssRow);
        content.addView(ssCard, cardLp());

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
                "Mendeteksi pemutaran video otomatis & membuka jendela mini melayang di atas aplikasi.");
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = dp(4);
        pdLp.bottomMargin = dp(10);
        pipCard.addView(pipDesc, pdLp);

        LinearLayout pipRow = new LinearLayout(this);
        pipRow.setOrientation(LinearLayout.HORIZONTAL);
        pipRow.addView(makeButton("Tampilkan Mini PiP", 0xFF1E40AF, new View.OnClickListener() {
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
        gpsRow.addView(makeButton("Atur Lokasi", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                        new Intent(AccessibilityHubActivity.this, FakeGpsConfigActivity.class));
            }
        }), halfLp(false));
        gpsCard.addView(gpsRow);
        content.addView(gpsCard, cardLp());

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

    private void runSilentScreenshotTest() {
        if (!QuickAssistAccessibilityService.isConnected()) {
            if (ssInfoTv != null) {
                ssInfoTv.setText("Aktifkan Layanan Aksesibilitas terlebih dahulu agar screenshot senyap dapat berjalan.");
            }
            OsBoxAppFactory.safeStart(this, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        boolean started = QuickAssistAccessibilityService.triggerSilentScreenshotIfRunning(
                new SilentScreenshotHelper.CaptureListener() {
                    @Override
                    public void onCaptureFinished(boolean success, String statusMessage) {
                        if (isFinishing() || isDestroyed()) return;
                        refreshStatus();
                    }
                });
        if (!started && ssInfoTv != null) {
            ssInfoTv.setText("Layanan screenshot belum siap. Matikan lalu aktifkan ulang Aksesibilitas.");
        }
    }

    private void handleThreeFingerToggle() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ssInfoTv != null) {
                ssInfoTv.setText("Gestur 3 jari global membutuhkan Android 11 atau lebih baru.");
            }
            return;
        }
        boolean currentlyOn = SilentScreenshotHelper.isThreeFingerGlobalEnabled(this);
        if (currentlyOn) {
            SilentScreenshotHelper.setThreeFingerGlobalEnabled(this, false);
            QuickAssistAccessibilityService.setThreeFingerGlobalEnabledIfRunning(false);
            refreshStatus();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Aktifkan Gestur 3 Jari Global?")
                .setMessage("Android 11/12+ mewajibkan mode Eksplorasi Sentuh agar geser 3 jari ke bawah dapat dideteksi di seluruh layar.\n\n"
                        + "Saat aktif:\n"
                        + "• Geser 3 jari ke bawah = Screenshot senyap (tanpa bunyi & notifikasi)\n"
                        + "• Ketuk 1x memilih item, ketuk 2x untuk klik, geser 2 jari untuk scroll\n\n"
                        + "Jika ingin sentuhan HP tetap normal, gunakan saja tekan lama tombol melayang atau tombol SS Senyap di menu.")
                .setPositiveButton("Aktifkan", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        SilentScreenshotHelper.setThreeFingerGlobalEnabled(AccessibilityHubActivity.this, true);
                        boolean applied = QuickAssistAccessibilityService.setThreeFingerGlobalEnabledIfRunning(true);
                        refreshStatus();
                        if (!applied && !QuickAssistAccessibilityService.isConnected()) {
                            OsBoxAppFactory.safeStart(AccessibilityHubActivity.this,
                                    new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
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

        if (ssStatusBadge != null && ssInfoTv != null && ssGestureBtn != null) {
            boolean gesture3fOn = SilentScreenshotHelper.isThreeFingerGlobalEnabled(this);
            boolean api30 = SilentScreenshotHelper.isSilentApiSupported();
            String badgeText;
            int badgeColor;
            if (!accOn) {
                badgeText = "NONAKTIF";
                badgeColor = 0xFFD97706;
            } else if (gesture3fOn && api30) {
                badgeText = "3-JARI ON";
                badgeColor = 0xFF16A34A;
            } else if (api30) {
                badgeText = "SIAP";
                badgeColor = 0xFF4F46E5;
            } else {
                badgeText = "FALLBACK";
                badgeColor = 0xFFD97706;
            }
            ssStatusBadge.setText(badgeText);
            ssStatusBadge.setTextColor(Color.WHITE);
            ssStatusBadge.setBackground(OsBoxModels.roundRect(this, badgeColor, 12, 0, 0));

            int count = SilentScreenshotHelper.getCaptureCount(this);
            long lastMs = SilentScreenshotHelper.getLastCaptureTimeMs(this);
            String lastStatus = SilentScreenshotHelper.getLastStatus(this);
            String timePart = "";
            if (lastMs > 0L) {
                String hhmm = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(lastMs));
                timePart = " · Terakhir " + hhmm;
            }
            ssInfoTv.setText("Tersimpan: " + count + " foto" + timePart + "\n" + lastStatus);

            ssGestureBtn.setText(gesture3fOn ? "Gestur 3 Jari: ON" : "Gestur 3 Jari: OFF");
            ssGestureBtn.setBackground(OsBoxModels.roundRect(
                    this, gesture3fOn ? 0xFF16A34A : 0xFF334155, 14, 0x26FFFFFF, 1));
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
    }

    @Override
    public void onFakeGpsStateChanged(boolean active, String label, double lat, double lng) {
        if (isFinishing() || isDestroyed()) return;
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        FakeGpsManager.addListener(this);
        refreshStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        FakeGpsManager.removeListener(this);
    }
}
