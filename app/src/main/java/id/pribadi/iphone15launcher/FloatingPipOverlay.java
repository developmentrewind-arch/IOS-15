package id.pribadi.iphone15launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

/**
 * Real draggable, resizable Floating Mini Player / PiP Overlay Window rendered
 * via TYPE_ACCESSIBILITY_OVERLAY right on top of the active app — NEVER jumps
 * back to the iOS launcher when the user taps Mini PiP.
 */
final class FloatingPipOverlay {

    private static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_PIP_X = "floating_pip_x";
    private static final String KEY_PIP_Y = "floating_pip_y";
    private static final String KEY_LAST_VOL = "assist_last_volume";

    interface Host {
        String getForegroundPackage();
        boolean performAction(int globalAction);
        void onOpenStatusSheet();
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final AudioManager audioManager;
    private final SharedPreferences prefs;
    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Typeface fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface fontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private LinearLayout rootCard;
    private WindowManager.LayoutParams params;
    private boolean showing = false;
    private boolean expanded = false;

    private View statusDot;
    private TextView appLabel;
    private TextView resizeBtn;
    private ImageView artView;
    private TextView artPlaceholder;
    private TextView titleView;
    private TextView stateView;
    private ProgressBar progressBar;
    private TextView timeView;
    private TextView playPauseBtn;
    private TextView muteBtn;
    private TextView openAppBtn;

    private String currentPkg = "";
    private boolean launcherHitDuringNativePipCheck = false;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!showing) return;
            try {
                refresh();
            } catch (Exception ignored) {
            }
            if (showing) {
                handler.postDelayed(this, 1000L);
            }
        }
    };

    FloatingPipOverlay(AccessibilityService service, WindowManager wm, AudioManager am, Host host) {
        this.service = service;
        this.windowManager = wm;
        this.audioManager = am;
        this.prefs = service.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.host = host;
    }

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, service.getResources().getDisplayMetrics()));
    }

    boolean isShowing() {
        return showing;
    }

    void toggle() {
        if (showing) {
            hide();
        } else {
            show();
        }
    }

    void notifyLauncherEntered() {
        launcherHitDuringNativePipCheck = true;
    }

    void show() {
        if (windowManager == null) return;
        if (rootCard == null) {
            buildUi();
        }
        if (showing) {
            refresh();
            return;
        }
        refresh();
        try {
            windowManager.addView(rootCard, params);
            showing = true;
            AutoPipSuggestionNotifier.cancel(service);
            handler.removeCallbacks(tickRunnable);
            handler.postDelayed(tickRunnable, 1000L);
        } catch (Exception ignored) {
        }
    }

    void hide() {
        handler.removeCallbacks(tickRunnable);
        if (artView != null) {
            try {
                artView.setImageBitmap(null);
            } catch (Exception ignored) {
            }
        }
        if (!showing || windowManager == null || rootCard == null) return;
        try {
            windowManager.removeView(rootCard);
        } catch (Exception ignored) {
        }
        showing = false;
    }

    void destroy() {
        hide();
        handler.removeCallbacksAndMessages(null);
        rootCard = null;
    }

    private void buildUi() {
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        int width = dp(expanded ? 292 : 238);
        int defaultX = Math.max(dp(12), (dm.widthPixels - width) / 2);
        int defaultY = dp(96);

        params = new WindowManager.LayoutParams(
                width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = clamp(prefs.getInt(KEY_PIP_X, defaultX), dp(4), Math.max(dp(4), dm.widthPixels - width - dp(4)));
        params.y = clamp(prefs.getInt(KEY_PIP_Y, defaultY), dp(36), Math.max(dp(36), dm.heightPixels - dp(210)));

        rootCard = new LinearLayout(service);
        rootCard.setOrientation(LinearLayout.VERTICAL);
        rootCard.setPadding(dp(10), dp(8), dp(10), dp(10));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xEE0F172A);
        cardBg.setCornerRadius(dp(20));
        cardBg.setStroke(dp(1), 0x44FFFFFF);
        rootCard.setBackground(cardBg);
        rootCard.setElevation(dp(10));

        // --- Draggable Top Header ---
        LinearLayout header = new LinearLayout(service);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), 0, 0, dp(6));

        statusDot = new View(service);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        sdLp.rightMargin = dp(6);
        header.addView(statusDot, sdLp);

        appLabel = new TextView(service);
        appLabel.setTypeface(fontBold);
        appLabel.setTextColor(0xE6FFFFFF);
        appLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        appLabel.setSingleLine(true);
        appLabel.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(appLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        resizeBtn = makeMiniHeaderBtn("⤢", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSize();
            }
        });
        header.addView(resizeBtn, new LinearLayout.LayoutParams(dp(32), dp(32)));

        TextView closeBtn = makeMiniHeaderBtn("×", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hide();
            }
        });
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(32), dp(32)));

        attachDragListener(header);
        rootCard.addView(header);

        // --- Thumbnail + Title + Progress ---
        LinearLayout mediaRow = new LinearLayout(service);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout artWrap = new FrameLayout(service);
        GradientDrawable artBg = new GradientDrawable();
        artBg.setColor(0xFF1E293B);
        artBg.setCornerRadius(dp(12));
        artWrap.setBackground(artBg);
        artWrap.setClipToOutline(true);

        artPlaceholder = new TextView(service);
        artPlaceholder.setText("▶");
        artPlaceholder.setTextColor(0xAAFFFFFF);
        artPlaceholder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        artPlaceholder.setGravity(Gravity.CENTER);
        artWrap.addView(artPlaceholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        artView = new ImageView(service);
        artView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artWrap.addView(artView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams awLp = new LinearLayout.LayoutParams(dp(50), dp(50));
        awLp.rightMargin = dp(10);
        mediaRow.addView(artWrap, awLp);

        LinearLayout metaCol = new LinearLayout(service);
        metaCol.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(service);
        titleView.setTypeface(fontBold);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(titleView);

        stateView = new TextView(service);
        stateView.setTypeface(fontMedium);
        stateView.setTextColor(0xAAFFFFFF);
        stateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        stateView.setSingleLine(true);
        stateView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(2);
        metaCol.addView(stateView, stLp);

        mediaRow.addView(metaCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        attachDragListener(mediaRow);
        rootCard.addView(mediaRow);

        // Progress bar + elapsed time
        progressBar = new ProgressBar(service, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        pbLp.topMargin = dp(8);
        rootCard.addView(progressBar, pbLp);

        timeView = new TextView(service);
        timeView.setTextColor(0x88FFFFFF);
        timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        timeView.setGravity(Gravity.END);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.topMargin = dp(2);
        tvLp.bottomMargin = dp(6);
        rootCard.addView(timeView, tvLp);

        // --- Transport Controls Row ---
        LinearLayout ctrlRow = new LinearLayout(service);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);

        TextView prevBtn = makePill("⏮", 0x33FFFFFF, 13, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VideoPlaybackDetector.skipPrevious(service, currentPkg);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() { refresh(); }
                }, 220L);
            }
        });
        playPauseBtn = makePill("▶", 0xFF2563EB, 14, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VideoPlaybackDetector.togglePlayPause(service, currentPkg);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() { refresh(); }
                }, 220L);
            }
        });
        TextView nextBtn = makePill("⏭", 0x33FFFFFF, 13, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VideoPlaybackDetector.skipNext(service, currentPkg);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() { refresh(); }
                }, 220L);
            }
        });
        muteBtn = makePill("🔊", 0x33FFFFFF, 12, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleMute();
                refresh();
            }
        });

        ctrlRow.addView(prevBtn, makeRowLp(2));
        ctrlRow.addView(playPauseBtn, makeRowLp(2));
        ctrlRow.addView(nextBtn, makeRowLp(2));
        ctrlRow.addView(muteBtn, makeRowLp(2));
        rootCard.addView(ctrlRow);

        // --- Window Mode Actions Row (Native PiP / Split Screen / Open App) ---
        LinearLayout modeRow = new LinearLayout(service);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = dp(6);

        TextView smartPipBtn = makePill("PiP Otomatis", 0xFF16A34A, 10, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SmartAutoPipEngine.launch(service, currentPkg, "", false);
            }
        });
        TextView splitBtn = makePill("Layar Belah", 0x330F766E, 10, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean ok = host.performAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                if (!ok) {
                    Toast.makeText(service,
                            "Layar Belah tidak tersedia untuk aplikasi ini.",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        openAppBtn = makePill("Video HP", 0x26FFFFFF, 10, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(service, RealVideoPipActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    service.startActivity(i);
                    hide();
                } catch (Exception ignored) {
                    openDetectedOrStatus();
                }
            }
        });

        modeRow.addView(smartPipBtn, makeModeLp(2));
        modeRow.addView(splitBtn, makeModeLp(2));
        modeRow.addView(openAppBtn, makeModeLp(2));
        rootCard.addView(modeRow, mrLp);
    }

    private TextView makeMiniHeaderBtn(String text, View.OnClickListener click) {
        TextView tv = new TextView(service);
        tv.setTypeface(fontBold);
        tv.setText(text);
        tv.setTextColor(0xCCFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setOnClickListener(click);
        return tv;
    }

    private TextView makePill(String text, int bgColor, int sp, View.OnClickListener click) {
        TextView tv = new TextView(service);
        tv.setTypeface(fontBold);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(10));
        tv.setBackground(bg);
        tv.setOnClickListener(click);
        return tv;
    }

    private LinearLayout.LayoutParams makeRowLp(int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        lp.setMargins(dp(marginDp), 0, dp(marginDp), 0);
        return lp;
    }

    private LinearLayout.LayoutParams makeModeLp(int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        lp.setMargins(dp(marginDp), 0, dp(marginDp), 0);
        return lp;
    }

    private void attachDragListener(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (params == null || rootCard == null || !showing) return false;
                DisplayMetrics dm = service.getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = params.x;
                        startY = params.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        params.x = clamp(startX + dx, 0, Math.max(0, dm.widthPixels - params.width));
                        params.y = clamp(startY + dy, dp(24), Math.max(dp(24), dm.heightPixels - dp(120)));
                        try {
                            windowManager.updateViewLayout(rootCard, params);
                        } catch (Exception ignored) {
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        prefs.edit()
                                .putInt(KEY_PIP_X, params.x)
                                .putInt(KEY_PIP_Y, params.y)
                                .apply();
                        return true;
                }
                return false;
            }
        });
    }

    private void toggleSize() {
        expanded = !expanded;
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        int newW = dp(expanded ? 292 : 238);
        params.width = Math.min(newW, dm.widthPixels - dp(16));
        params.x = clamp(params.x, dp(4), Math.max(dp(4), dm.widthPixels - params.width - dp(4)));
        if (resizeBtn != null) resizeBtn.setText(expanded ? "⤡" : "⤢");
        if (showing) {
            try {
                windowManager.updateViewLayout(rootCard, params);
            } catch (Exception ignored) {
            }
        }
    }

    private void toggleMute() {
        if (audioManager == null) return;
        int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (cur > 0) {
            prefs.edit().putInt(KEY_LAST_VOL, cur).apply();
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        } else {
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int restore = prefs.getInt(KEY_LAST_VOL, Math.max(1, max / 2));
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, Math.min(max, restore)), 0);
        }
    }

    private void tryNativeSystemPip() {
        if (TextUtils.isEmpty(currentPkg)) {
            Toast.makeText(service,
                    "Putar video terlebih dahulu atau gunakan Layar Belah.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        launcherHitDuringNativePipCheck = false;
        boolean ok = host.performAction(AccessibilityService.GLOBAL_ACTION_HOME);
        if (!ok) {
            Toast.makeText(service, "Tidak bisa memicu PiP sistem.", Toast.LENGTH_SHORT).show();
            return;
        }
        // Check if HOME just dropped user into the launcher without the app shrinking into PiP
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (launcherHitDuringNativePipCheck) {
                    Toast.makeText(service,
                            "Jika video tidak mengecil otomatis, app ini belum mengizinkan PiP. Gunakan tombol Layar Belah atau jendela ini.",
                            Toast.LENGTH_LONG).show();
                }
            }
        }, 900L);
    }

    private void openDetectedOrStatus() {
        if (!TextUtils.isEmpty(currentPkg)) {
            try {
                Intent launch = service.getPackageManager().getLaunchIntentForPackage(currentPkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    service.startActivity(launch);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        host.onOpenStatusSheet();
    }

    void refresh() {
        if (rootCard == null) return;
        String fgPkg = host.getForegroundPackage();
        VideoPlaybackDetector.DetectedSession s =
                VideoPlaybackDetector.detectBestSession(service, fgPkg);

        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);

        if (s != null) {
            currentPkg = s.packageName;
            appLabel.setText(s.appName);
            titleView.setText(TextUtils.isEmpty(s.title) ? s.appName : s.title);

            if (s.artwork != null) {
                artView.setImageBitmap(s.artwork);
                artView.setVisibility(View.VISIBLE);
                artPlaceholder.setVisibility(View.GONE);
            } else {
                artView.setVisibility(View.GONE);
                artPlaceholder.setVisibility(View.VISIBLE);
            }

            if (s.isPlaying) {
                dotBg.setColor(0xFF22C55E);
                stateView.setText(s.fromMediaSession ? "Sedang memutar" : "Video aktif");
                playPauseBtn.setText("❚❚");
            } else {
                dotBg.setColor(0xFFF59E0B);
                stateView.setText(s.fromMediaSession ? "Dijeda" : "Terdeteksi di layar");
                playPauseBtn.setText("▶");
            }

            if (s.durationMs > 0) {
                int prog = (int) Math.min(1000L, Math.round((s.positionMs * 1000.0) / s.durationMs));
                progressBar.setProgress(prog);
                timeView.setText(formatMs(s.positionMs) + " / " + formatMs(s.durationMs));
            } else {
                progressBar.setProgress(s.isPlaying ? 1000 : 0);
                timeView.setText(s.fromMediaSession ? "Live / Stream" : "Kontrol media aktif");
            }
            openAppBtn.setText("Video HP");
        } else {
            currentPkg = "";
            dotBg.setColor(0xFF64748B);
            appLabel.setText("Mini PiP Melayang");
            artView.setVisibility(View.GONE);
            artPlaceholder.setVisibility(View.VISIBLE);
            titleView.setText("Siap mendeteksi video");
            stateView.setText(VideoPlaybackDetector.hasNotificationAccess(service)
                    ? "Putar video di aplikasi mana pun"
                    : "Aktifkan Akses Notifikasi agar judul tampil");
            progressBar.setProgress(0);
            timeView.setText("--:-- / --:--");
            playPauseBtn.setText("▶");
            openAppBtn.setText("Video HP");
        }
        statusDot.setBackground(dotBg);

        if (audioManager != null) {
            boolean muted = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
            muteBtn.setText(muted ? "🔇" : "🔊");
        }
    }

    private String formatMs(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    private int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
