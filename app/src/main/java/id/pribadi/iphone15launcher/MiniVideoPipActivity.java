package id.pribadi.iphone15launcher;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Automatic PiP Video Detection status dialog.
 * Never prompts the user to pick a file or type a URL — instead monitors active
 * playback via MediaSessionManager and AccessibilityService, and triggers PiP directly.
 */
public class MiniVideoPipActivity extends Activity {

    private final Typeface fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface fontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private TextView statusBadge;
    private TextView detectedTitle;
    private TextView detectedSubtitle;
    private TextView enterPipBtn;
    private TextView playPauseBtn;
    private static final int REQ_POST_NOTIFICATIONS = 302;

    private TextView accStatusBtn;
    private TextView notifStatusBtn;
    private TextView autoSuggestBtn;
    private TextView resetMutedBtn;

    private VideoPlaybackDetector.DetectedSession currentSession;

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setClickable(true);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xF2111827);
        cardBg.setCornerRadius(dp(26));
        cardBg.setStroke(dp(1), 0x33FFFFFF);
        card.setBackground(cardBg);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setTypeface(fontBold);
        title.setText("Deteksi Otomatis PiP");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        statusBadge = new TextView(this);
        statusBadge.setTypeface(fontBold);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        header.addView(statusBadge);
        card.addView(header);

        TextView subtitle = new TextView(this);
        subtitle.setText("Otomatis menyarankan Mini PiP saat video mulai diputar di situs web mana pun (semua browser) atau aplikasi video.");
        subtitle.setTextColor(0xB3FFFFFF);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subLp.bottomMargin = dp(14);
        card.addView(subtitle, subLp);

        // Active playback box
        LinearLayout sessionBox = new LinearLayout(this);
        sessionBox.setOrientation(LinearLayout.VERTICAL);
        sessionBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0x22FFFFFF);
        sbBg.setCornerRadius(dp(18));
        sbBg.setStroke(dp(1), 0x26FFFFFF);
        sessionBox.setBackground(sbBg);

        detectedTitle = new TextView(this);
        detectedTitle.setTypeface(fontBold);
        detectedTitle.setTextColor(Color.WHITE);
        detectedTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sessionBox.addView(detectedTitle);

        detectedSubtitle = new TextView(this);
        detectedSubtitle.setTextColor(0xBBFFFFFF);
        detectedSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dsLp.topMargin = dp(4);
        dsLp.bottomMargin = dp(12);
        sessionBox.addView(detectedSubtitle, dsLp);

        enterPipBtn = makeActionChip("Aktifkan Mode PiP Sekarang", 0xFF16A34A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerDetectedPip();
            }
        });
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        epLp.bottomMargin = dp(8);
        sessionBox.addView(enterPipBtn, epLp);

        playPauseBtn = makeActionChip("Putar / Jeda Media", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentSession == null || !currentSession.fromMediaSession) {
                    Toast.makeText(MiniVideoPipActivity.this,
                            "Aktifkan Akses Notifikasi agar tombol Putar/Jeda terhubung.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                VideoPlaybackDetector.togglePlayPause(
                        MiniVideoPipActivity.this, currentSession.packageName);
                refreshState();
            }
        });
        LinearLayout.LayoutParams ppsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ppsLp.bottomMargin = dp(8);
        sessionBox.addView(playPauseBtn, ppsLp);

        TextView realVideoBtn = makeActionChip("PiP Otomatis Sekarang", 0xFF0F766E, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SmartAutoPipEngine.launch(MiniVideoPipActivity.this,
                        currentSession != null ? currentSession.packageName : "",
                        currentSession != null ? currentSession.mediaUri : "",
                        false);
                finish();
            }
        });
        sessionBox.addView(realVideoBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.bottomMargin = dp(14);
        card.addView(sessionBox, boxLp);

        // Permissions section
        TextView permHeader = new TextView(this);
        permHeader.setTypeface(fontMedium);
        permHeader.setText("Izin Deteksi Otomatis");
        permHeader.setTextColor(0xDDFFFFFF);
        permHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.bottomMargin = dp(8);
        card.addView(permHeader, phLp);

        accStatusBtn = makeActionChip("Aksesibilitas", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSafeSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            }
        });
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        accLp.bottomMargin = dp(8);
        card.addView(accStatusBtn, accLp);

        notifStatusBtn = makeActionChip("Akses Notifikasi", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSafeSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            }
        });
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        nLp.bottomMargin = dp(8);
        card.addView(notifStatusBtn, nLp);

        autoSuggestBtn = makeActionChip("Notifikasi Saran Otomatis: ON", 0x9916A34A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !AutoPipSuggestionNotifier.isEnabled(MiniVideoPipActivity.this);
                AutoPipSuggestionNotifier.setEnabled(MiniVideoPipActivity.this, next);
                if (next && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(
                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            REQ_POST_NOTIFICATIONS);
                } else if (next) {
                    IosNotificationService.requestPipReevaluation();
                }
                refreshState();
            }
        });
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        asLp.bottomMargin = dp(8);
        card.addView(autoSuggestBtn, asLp);

        resetMutedBtn = makeActionChip("Reset Daftar Aplikasi Diabaikan", 0x44FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AutoPipSuggestionNotifier.clearMutedPackages(MiniVideoPipActivity.this);
                Toast.makeText(MiniVideoPipActivity.this,
                        "Semua situs & aplikasi akan kembali memberi saran Mini PiP.",
                        Toast.LENGTH_SHORT).show();
                refreshState();
            }
        });
        LinearLayout.LayoutParams rmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        rmLp.bottomMargin = dp(10);
        card.addView(resetMutedBtn, rmLp);

        TextView note = new TextView(this);
        note.setText("Catatan: Notifikasi saran otomatis muncul ketika video mulai diputar (bukan hanya lewat di layar) agar aman tanpa membaca isi halaman pribadi. Berlaku di semua browser & aplikasi video.");
        note.setTextColor(0x8FFFFFFF);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.bottomMargin = dp(12);
        card.addView(note, noteLp);

        // Footer buttons
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        TextView refreshBtn = makeActionChip("Perbarui", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshState();
            }
        });
        TextView closeBtn = makeActionChip("Tutup", 0x22FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, dp(48), 1f);
        fl.rightMargin = dp(6);
        LinearLayout.LayoutParams fr = new LinearLayout.LayoutParams(0, dp(48), 1f);
        fr.leftMargin = dp(6);
        footer.addView(refreshBtn, fl);
        footer.addView(closeBtn, fr);
        card.addView(footer);

        scroll.addView(card);
        FrameLayout.LayoutParams scLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.gravity = Gravity.CENTER;
        scLp.setMargins(dp(20), dp(36), dp(20), dp(36));
        root.addView(scroll, scLp);

        setContentView(root);
        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshState();
    }

    private void refreshState() {
        String fgPkg = QuickAssistAccessibilityService.getCurrentForegroundPackage();
        currentSession = VideoPlaybackDetector.detectBestSession(this, fgPkg);

        boolean accOn = QuickAssistAccessibilityService.isConnected();
        boolean notifOn = VideoPlaybackDetector.hasNotificationAccess(this);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(12));

        if (currentSession != null && currentSession.isPlaying) {
            badgeBg.setColor(0xFF16A34A);
            statusBadge.setText("MEMUTAR");
            detectedTitle.setText(currentSession.appName);
            detectedSubtitle.setText(TextUtils.isEmpty(currentSession.title)
                    ? "Pemutaran aktif terdeteksi. Siap masuk layar mini (PiP)."
                    : currentSession.title);
            enterPipBtn.setVisibility(View.VISIBLE);
            playPauseBtn.setVisibility(currentSession.fromMediaSession ? View.VISIBLE : View.GONE);
            playPauseBtn.setText("Jeda Media");
        } else if (currentSession != null) {
            badgeBg.setColor(0xFFD97706);
            statusBadge.setText("TERDETEKSI");
            detectedTitle.setText(currentSession.appName);
            detectedSubtitle.setText(currentSession.fromMediaSession
                    ? (TextUtils.isEmpty(currentSession.title)
                            ? "Media sedang dijeda. Ketuk PiP untuk melanjutkan ke layar mini."
                            : currentSession.title + " (Dijeda)")
                    : "Aplikasi video terdeteksi di layar aktif. Putar video lalu ketuk Mini PiP.");
            enterPipBtn.setVisibility(View.VISIBLE);
            playPauseBtn.setVisibility(currentSession.fromMediaSession ? View.VISIBLE : View.GONE);
            playPauseBtn.setText("Lanjutkan Putar");
        } else {
            badgeBg.setColor(0x44FFFFFF);
            statusBadge.setText("SIAGA");
            detectedTitle.setText("Belum ada video aktif");
            detectedSubtitle.setText("Putar video di aplikasi mana pun (YouTube, Chrome, VLC, dll.), lalu ketuk Mini PiP pada tombol melayang Aksesibilitas.");
            enterPipBtn.setVisibility(View.GONE);
            playPauseBtn.setVisibility(View.GONE);
        }
        statusBadge.setBackground(badgeBg);
        statusBadge.setTextColor(Color.WHITE);

        stylePermissionButton(accStatusBtn,
                accOn ? "Aksesibilitas: AKTIF" : "Aktifkan Aksesibilitas (Wajib)",
                accOn ? 0x9916A34A : 0xCC2563EB);
        stylePermissionButton(notifStatusBtn,
                notifOn ? "Akses Notifikasi: AKTIF" : "Aktifkan Akses Notifikasi (Deteksi Semua Situs)",
                notifOn ? 0x9916A34A : 0x33FFFFFF);
        boolean autoSuggestOn = AutoPipSuggestionNotifier.isEnabled(this);
        stylePermissionButton(autoSuggestBtn,
                autoSuggestOn ? "Saran Otomatis Semua Situs: ON" : "Saran Otomatis Semua Situs: OFF",
                autoSuggestOn ? 0x9916A34A : 0x44475569);
        int mutedCount = AutoPipSuggestionNotifier.getMutedPackageCount(this);
        if (mutedCount > 0) {
            resetMutedBtn.setVisibility(View.VISIBLE);
            resetMutedBtn.setText("Reset Aplikasi Diabaikan (" + mutedCount + ")");
        } else {
            resetMutedBtn.setVisibility(View.GONE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            IosNotificationService.requestPipReevaluation();
            refreshState();
        }
    }

    private void stylePermissionButton(TextView btn, String text, int color) {
        btn.setText(text);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x26FFFFFF);
        btn.setBackground(bg);
    }

    private TextView makeActionChip(String text, int color, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontMedium);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(48));
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x26FFFFFF);
        tv.setBackground(bg);
        tv.setOnClickListener(click);
        return tv;
    }

    private void triggerDetectedPip() {
        if (QuickAssistAccessibilityService.triggerAutoPipIfRunning()) {
            finish();
            return;
        }
        if (currentSession != null) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(currentSession.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    startActivity(launch);
                    Toast.makeText(this,
                            "Aktifkan Aksesibilitas agar PiP otomatis terpanggil saat tombol melayang diketuk.",
                            Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        openSafeSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }

    private void openSafeSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }
}
