package id.pribadi.iphone15launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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

/**
 * Live hardware/system apps streamed inside OS Box windows:
 * Monitor, Media/PiP, Clock/Stopwatch/Timer, Network/MiFi, Fake GPS, and Installed Android Apps.
 */
final class OsBoxAppsExtra {

    private static final String[] GPS_PRESETS_LABEL = new String[]{
            "Jakarta", "Bandung", "Surabaya", "Yogyakarta", "Denpasar", "Medan"
    };
    private static final double[] GPS_PRESETS_LAT = new double[]{
            -6.2088, -6.9175, -7.2575, -7.7956, -8.6705, 3.5952
    };
    private static final double[] GPS_PRESETS_LNG = new double[]{
            106.8456, 107.6191, 112.7521, 110.3695, 115.2126, 98.6722
    };

    private OsBoxAppsExtra() {}

    static View buildContent(Context act, OsBoxAppFactory.OsBoxHost host, OsBoxWindowView win, String appId) {
        if (OsBoxModels.APP_MONITOR.equals(appId)) {
            return buildMonitor(act, host, win);
        } else if (OsBoxModels.APP_MEDIA.equals(appId)) {
            return buildMedia(act, win);
        } else if (OsBoxModels.APP_CLOCK.equals(appId)) {
            return buildClock(act, win);
        } else if (OsBoxModels.APP_NETWORK.equals(appId)) {
            return buildNetwork(act, host, win);
        } else if (OsBoxModels.APP_GPS.equals(appId)) {
            return buildGps(act, win);
        } else if (OsBoxModels.APP_ANDROID_APPS.equals(appId)) {
            return buildAndroidApps(act, host);
        }
        TextView fallback = OsBoxAppFactory.makeMuted(act, "Modul tidak tersedia: " + appId);
        fallback.setGravity(Gravity.CENTER);
        return fallback;
    }

    private static ScrollView scrollWrap(Context ctx, LinearLayout inner) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(inner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private static TextView makeMetricCard(Context ctx, LinearLayout parent, String label, int accent) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(OsBoxModels.dp(ctx, 10), OsBoxModels.dp(ctx, 8),
                OsBoxModels.dp(ctx, 10), OsBoxModels.dp(ctx, 8));
        card.setBackground(OsBoxModels.roundRect(ctx, 0xFF132036, 12, accent & 0x44FFFFFF, 1));

        TextView lbl = OsBoxAppFactory.makeMuted(ctx, label);
        card.addView(lbl);

        TextView val = new TextView(ctx);
        val.setTypeface(OsBoxModels.fontBold());
        val.setTextColor(Color.WHITE);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        val.setText("-");
        card.addView(val);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = OsBoxModels.dp(ctx, 6);
        parent.addView(card, clp);
        return val;
    }

    // ---- 7. LIVE SYSTEM MONITOR ----
    private static View buildMonitor(final Context act, final OsBoxAppFactory.OsBoxHost host,
                                     final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 14));

        root.addView(OsBoxAppFactory.makeHeader(act, "Monitor Sistem Live"));
        TextView dev = OsBoxAppFactory.makeMuted(act,
                Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.bottomMargin = OsBoxModels.dp(act, 10);
        root.addView(dev, dlp);

        final TextView ramTv = makeMetricCard(act, root, "Memori RAM", 0xFF10B981);
        final ProgressBar ramBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        ramBar.setMax(100);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, OsBoxModels.dp(act, 6));
        rblp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(ramBar, rblp);

        final TextView storeTv = makeMetricCard(act, root, "Penyimpanan Internal", 0xFF38BDF8);
        final TextView batTv = makeMetricCard(act, root, "Baterai & Suhu", 0xFFF59E0B);
        final TextView statusTv = makeMetricCard(act, root, "Status OS Box & Jaringan", 0xFF818CF8);

        final Runnable update = new Runnable() {
            @Override
            public void run() {
                try {
                    ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
                    ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    if (am != null) {
                        am.getMemoryInfo(mi);
                        long totalMb = Math.max(1, mi.totalMem / (1024L * 1024L));
                        long usedMb = Math.max(0, (mi.totalMem - mi.availMem) / (1024L * 1024L));
                        int pct = (int) Math.min(100, (usedMb * 100L) / totalMb);
                        ramTv.setText(usedMb + " MB / " + totalMb + " MB (" + pct + "%)");
                        ramBar.setProgress(pct);
                    }
                    StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                    long totalGb = stat.getTotalBytes() / (1024L * 1024L * 1024L);
                    long freeGb = stat.getAvailableBytes() / (1024L * 1024L * 1024L);
                    storeTv.setText("Tersedia " + freeGb + " GB dari " + totalGb + " GB");

                    Intent bi = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    if (bi != null) {
                        int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                        int scale = Math.max(1, bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                        int temp = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                        int st = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                        boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING
                                || st == BatteryManager.BATTERY_STATUS_FULL;
                        batTv.setText(Math.round((lvl * 100f) / scale) + "% · "
                                + (temp / 10f) + "°C" + (chg ? " · Mengisi" : ""));
                    }
                    statusTv.setText(host.getOpenWindowCount() + " jendela aktif · "
                            + (host.isWifiConnected() ? "Wi-Fi ON" : "Non-Wi-Fi") + " · "
                            + (FakeGpsManager.isEnabled(act) ? "GPS Palsu ON" : "GPS Normal"));
                } catch (Exception ignored) {
                }
            }
        };
        update.run();
        win.onTickCallback = update;
        return scrollWrap(act, root);
    }

    // ---- 8. MEDIA & AUTO-PIP CONTROLLER ----
    private static View buildMedia(final Context act, final OsBoxWindowView win) {
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 14));

        root.addView(OsBoxAppFactory.makeHeader(act, "Media & Mini PiP"));
        final TextView appTv = OsBoxAppFactory.makeMuted(act, "Mendeteksi sesi pemutaran...");
        root.addView(appTv);

        LinearLayout nowCard = new LinearLayout(act);
        nowCard.setOrientation(LinearLayout.HORIZONTAL);
        nowCard.setGravity(Gravity.CENTER_VERTICAL);
        nowCard.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 10),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 10));
        nowCard.setBackground(OsBoxModels.roundRect(act, 0xFF1A1025, 14, 0x44FB7185, 1));

        final ImageView art = new ImageView(act);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(OsBoxModels.roundRect(act, 0xFF3F1D38, 10, 0, 0));
        LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(
                OsBoxModels.dp(act, 54), OsBoxModels.dp(act, 54));
        artLp.rightMargin = OsBoxModels.dp(act, 10);
        nowCard.addView(art, artLp);

        LinearLayout meta = new LinearLayout(act);
        meta.setOrientation(LinearLayout.VERTICAL);
        final TextView titleTv = new TextView(act);
        titleTv.setTypeface(OsBoxModels.fontBold());
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setText("Tidak ada media aktif");
        meta.addView(titleTv);

        final TextView stateTv = OsBoxAppFactory.makeMuted(act, "Putar video/musik untuk kontrol otomatis");
        meta.addView(stateTv);
        nowCard.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams ncLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ncLp.topMargin = OsBoxModels.dp(act, 8);
        ncLp.bottomMargin = OsBoxModels.dp(act, 10);
        root.addView(nowCard, ncLp);

        final String[] lastPkg = new String[]{""};
        LinearLayout controls = new LinearLayout(act);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.addView(OsBoxAppFactory.makeActionChip(act, "⏮", 0xFF334155, new View.OnClickListener() {
            @Override public void onClick(View v) { VideoPlaybackDetector.skipPrevious(act, lastPkg[0]); }
        }), chipLp(act, 42, 0));
        controls.addView(OsBoxAppFactory.makeActionChip(act, "▶ / ❚❚", 0xFFE11D48, new View.OnClickListener() {
            @Override public void onClick(View v) { VideoPlaybackDetector.togglePlayPause(act, lastPkg[0]); }
        }), chipLp(act, 42, 0));
        controls.addView(OsBoxAppFactory.makeActionChip(act, "⏭", 0xFF334155, new View.OnClickListener() {
            @Override public void onClick(View v) { VideoPlaybackDetector.skipNext(act, lastPkg[0]); }
        }), chipLp(act, 42, 0));
        controls.addView(OsBoxAppFactory.makeActionChip(act, "🔊", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (am == null) return;
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                am.setStreamVolume(AudioManager.STREAM_MUSIC, cur > 0 ? 0 : Math.max(1, max / 2), 0);
            }
        }), chipLp(act, 42, 0));
        root.addView(controls);

        TextView pipBtn = OsBoxAppFactory.makeActionChip(act, "Buka Jendela Mini PiP Melayang", 0xFF1D4ED8,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!QuickAssistAccessibilityService.triggerAutoPipIfRunning()) {
                            OsBoxAppFactory.safeStart(act, new Intent(act, MiniVideoPipActivity.class));
                        }
                    }
                });
        LinearLayout.LayoutParams pipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pipLp.topMargin = OsBoxModels.dp(act, 10);
        root.addView(pipBtn, pipLp);

        final Runnable update = new Runnable() {
            @Override
            public void run() {
                VideoPlaybackDetector.DetectedSession s = VideoPlaybackDetector.detectBestSession(
                        act, QuickAssistAccessibilityService.getCurrentForegroundPackage());
                if (s != null) {
                    lastPkg[0] = s.packageName != null ? s.packageName : "";
                    appTv.setText(s.appName + (s.isPlaying ? " · Sedang Diputar" : " · Terjeda"));
                    titleTv.setText(!TextUtils.isEmpty(s.title) ? s.title : s.appName);
                    stateTv.setText(s.isPlaying ? "Aktif" : "Dijeda");
                    if (s.artwork != null) {
                        art.setImageBitmap(s.artwork);
                    } else {
                        art.setImageBitmap(null);
                    }
                } else {
                    lastPkg[0] = "";
                    appTv.setText("Status: Menunggu pemutaran video/musik");
                    titleTv.setText("Tidak ada media aktif");
                    stateTv.setText("Kontrol tombol tetap mengirim media key");
                    art.setImageBitmap(null);
                }
            }
        };
        update.run();
        win.onTickCallback = update;
        return scrollWrap(act, root);
    }

    // ---- 9. CLOCK, STOPWATCH & TIMER ----
    private static View buildClock(final Context act, final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 14));

        final TextView clockTv = new TextView(act);
        clockTv.setTypeface(OsBoxModels.fontBold());
        clockTv.setTextColor(Color.WHITE);
        clockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        root.addView(clockTv);

        final TextView dateTv = OsBoxAppFactory.makeMuted(act, "");
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.bottomMargin = OsBoxModels.dp(act, 14);
        root.addView(dateTv, dLp);

        // Stopwatch card
        LinearLayout swCard = new LinearLayout(act);
        swCard.setOrientation(LinearLayout.VERTICAL);
        swCard.setGravity(Gravity.CENTER_HORIZONTAL);
        swCard.setPadding(OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10),
                OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10));
        swCard.setBackground(OsBoxModels.roundRect(act, 0xFF15203A, 14, 0x33818CF8, 1));
        swCard.addView(OsBoxAppFactory.makeMuted(act, "STOPWATCH"));

        final TextView swDisplay = new TextView(act);
        swDisplay.setTypeface(OsBoxModels.fontMono());
        swDisplay.setText("00:00");
        swDisplay.setTextColor(0xFFA5B4FC);
        swDisplay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        swCard.addView(swDisplay);

        final boolean[] running = new boolean[]{false};
        final long[] elapsedBefore = new long[]{0};
        final long[] startedAt = new long[]{0};

        LinearLayout swBtns = new LinearLayout(act);
        swBtns.setOrientation(LinearLayout.HORIZONTAL);
        final TextView startBtn = OsBoxAppFactory.makeActionChip(act, "Mulai", 0xFF4F46E5, null);
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!running[0]) {
                    startedAt[0] = SystemClock.elapsedRealtime();
                    running[0] = true;
                    startBtn.setText("Jeda");
                } else {
                    elapsedBefore[0] += SystemClock.elapsedRealtime() - startedAt[0];
                    running[0] = false;
                    startBtn.setText("Lanjut");
                }
            }
        });
        swBtns.addView(startBtn, chipLp(act, 40, 6));

        swBtns.addView(OsBoxAppFactory.makeActionChip(act, "Reset", 0xFF334155, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                running[0] = false;
                elapsedBefore[0] = 0;
                startBtn.setText("Mulai");
                swDisplay.setText("00:00");
            }
        }), chipLp(act, 40, 6));
        swCard.addView(swBtns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(swCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final long[] timerEndAt = new long[]{0};
        final TextView timerTv = OsBoxAppFactory.makeMuted(act, "Timer: Siap");
        LinearLayout.LayoutParams ttLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttLp.topMargin = OsBoxModels.dp(act, 12);
        root.addView(timerTv, ttLp);

        LinearLayout tPresets = new LinearLayout(act);
        tPresets.setOrientation(LinearLayout.HORIZONTAL);
        for (final int mins : new int[]{1, 3, 5}) {
            tPresets.addView(OsBoxAppFactory.makeActionChip(act, mins + "m", 0xFF1E293B, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    timerEndAt[0] = SystemClock.elapsedRealtime() + mins * 60_000L;
                }
            }), chipLp(act, 40, 6));
        }
        root.addView(tPresets, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Locale idLoc = Locale.forLanguageTag("id-ID");
        final Runnable update = new Runnable() {
            @Override
            public void run() {
                Date now = new Date();
                clockTv.setText(new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now));
                dateTv.setText(new SimpleDateFormat("EEEE, d MMMM yyyy", idLoc).format(now));

                long swMs = elapsedBefore[0] + (running[0] ? (SystemClock.elapsedRealtime() - startedAt[0]) : 0);
                long sec = swMs / 1000L;
                swDisplay.setText(String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L));

                if (timerEndAt[0] > 0) {
                    long left = timerEndAt[0] - SystemClock.elapsedRealtime();
                    if (left <= 0) {
                        timerEndAt[0] = 0;
                        timerTv.setText("Timer: Selesai!");
                        Toast.makeText(act, "Timer OS Box selesai!", Toast.LENGTH_SHORT).show();
                    } else {
                        long s = left / 1000L;
                        timerTv.setText(String.format(Locale.US, "Timer: %02d:%02d", s / 60L, s % 60L));
                    }
                }
            }
        };
        update.run();
        win.onTickCallback = update;
        return scrollWrap(act, root);
    }

    // ---- 10. NETWORK & MIFI INSPECTOR ----
    private static View buildNetwork(final Context act, final OsBoxAppFactory.OsBoxHost host,
                                     final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 14));

        root.addView(OsBoxAppFactory.makeHeader(act, "Wi-Fi & Jaringan (OS Box)"));
        final TextView connTv = makeMetricCard(act, root, "Status Koneksi", 0xFF14B8A6);
        final TextView ipTv = makeMetricCard(act, root, "Alamat IP & Kecepatan", 0xFF38BDF8);
        final TextView secTv = makeMetricCard(act, root, "Gateway & Keamanan Wi-Fi", 0xFF818CF8);

        final Runnable update = new Runnable() {
            @Override
            public void run() {
                boolean wifi = host.isWifiConnected();
                connTv.setText(wifi ? "Wi-Fi Terhubung" : "Seluler / Offline");
                try {
                    ConnectivityManager cm = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
                    Network n = cm != null ? cm.getActiveNetwork() : null;
                    LinkProperties lp = (cm != null && n != null) ? cm.getLinkProperties(n) : null;
                    String ip = (lp != null && !lp.getLinkAddresses().isEmpty())
                            ? lp.getLinkAddresses().get(0).getAddress().getHostAddress() : "-";
                    String gw = "-";
                    if (lp != null) {
                        for (android.net.RouteInfo ri : lp.getRoutes()) {
                            if (ri.isDefaultRoute() && ri.getGateway() != null) {
                                gw = ri.getGateway().getHostAddress();
                                break;
                            }
                        }
                    }
                    String speed = "";
                    String freq = "";
                    String sec = wifi ? "WPA/Standar" : "-";
                    WifiManager wm = (WifiManager) act.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    if (wifi && wm != null) {
                        WifiInfo wi = wm.getConnectionInfo();
                        if (wi != null) {
                            if (wi.getLinkSpeed() > 0) speed = " · " + wi.getLinkSpeed() + " Mbps";
                            if (wi.getFrequency() > 0) freq = " · " + wi.getFrequency() + " MHz";
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                int st = wi.getCurrentSecurityType();
                                if (st == WifiInfo.SECURITY_TYPE_OPEN) sec = "Terbuka (Open)";
                                else if (st == WifiInfo.SECURITY_TYPE_WEP) sec = "WEP (Lemah)";
                                else if (st == WifiInfo.SECURITY_TYPE_PSK) sec = "WPA2-PSK";
                                else if (st == WifiInfo.SECURITY_TYPE_SAE) sec = "WPA3-SAE";
                                else if (st == WifiInfo.SECURITY_TYPE_OWE) sec = "OWE Enhanced Open";
                                else if (st == WifiInfo.SECURITY_TYPE_EAP) sec = "Enterprise EAP";
                            }
                        }
                    }
                    ipTv.setText(ip + speed + freq);
                    secTv.setText("GW: " + gw + " · " + sec);
                } catch (Exception e) {
                    ipTv.setText("-");
                    secTv.setText("-");
                }
            }
        };
        update.run();
        win.onTickCallback = update;

        LinearLayout btns1 = new LinearLayout(act);
        btns1.setOrientation(LinearLayout.HORIZONTAL);
        btns1.addView(OsBoxAppFactory.makeActionChip(act, "Panel Wi-Fi", 0xFF2563EB,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            OsBoxAppFactory.safeStart(act, new Intent(Settings.Panel.ACTION_WIFI));
                        } else {
                            OsBoxAppFactory.safeStart(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
                        }
                    }
                }), chipLp(act, 42, 6));
        btns1.addView(OsBoxAppFactory.makeActionChip(act, "Audit MiFi", 0xFF0F766E,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OsBoxAppFactory.safeStart(act, new Intent(act, NetworkMifiActivity.class));
                    }
                }), chipLp(act, 42, 6));
        root.addView(btns1);

        LinearLayout btns2 = new LinearLayout(act);
        btns2.setOrientation(LinearLayout.HORIZONTAL);
        btns2.addView(OsBoxAppFactory.makeActionChip(act, "Setelan Wi-Fi", 0xFF334155,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OsBoxAppFactory.safeStart(act, new Intent(Settings.ACTION_WIFI_SETTINGS));
                    }
                }), chipLp(act, 42, 6));
        btns2.addView(OsBoxAppFactory.makeActionChip(act, "Hotspot / Tether", 0xFF475569,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OsBoxAppFactory.safeStart(act, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                    }
                }), chipLp(act, 42, 6));
        root.addView(btns2);
        return scrollWrap(act, root);
    }

    private static LinearLayout.LayoutParams chipLp(Context ctx, int heightDp, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, OsBoxModels.dp(ctx, heightDp), 1f);
        lp.setMargins(OsBoxModels.dp(ctx, 3), OsBoxModels.dp(ctx, topMarginDp), OsBoxModels.dp(ctx, 3), 0);
        return lp;
    }

    // ---- 11. FAKE GPS MINI CONSOLE ----
    private static View buildGps(final Context act, final OsBoxWindowView win) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 12),
                OsBoxModels.dp(act, 14), OsBoxModels.dp(act, 14));

        root.addView(OsBoxAppFactory.makeHeader(act, "Fake GPS Control"));
        final TextView stateTv = makeMetricCard(act, root, "Status Lokasi Saat Ini", 0xFF22C55E);

        final TextView toggleBtn = OsBoxAppFactory.makeActionChip(act, "Aktifkan Fake GPS", 0xFF15803D, null);
        final Runnable update = new Runnable() {
            @Override
            public void run() {
                boolean on = FakeGpsManager.isEnabled(act);
                stateTv.setText((on ? "ON · " : "OFF · ") + FakeGpsManager.getSavedLabel(act)
                        + "\n" + String.format(Locale.US, "%.4f, %.4f",
                        FakeGpsManager.getSavedLat(act), FakeGpsManager.getSavedLng(act)));
                toggleBtn.setText(on ? "Matikan Fake GPS" : "Aktifkan Fake GPS");
                toggleBtn.setBackground(OsBoxModels.roundRect(act, on ? 0xFFDC2626 : 0xFF15803D, 12, 0x28FFFFFF, 1));
            }
        };
        toggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FakeGpsManager.Result r = FakeGpsManager.toggle(act);
                if (r == FakeGpsManager.Result.NEEDS_MOCK_SETTING) {
                    Toast.makeText(act, "Pilih aplikasi ini di Opsi Pengembang → Lokasi palsu.", Toast.LENGTH_LONG).show();
                    OsBoxAppFactory.safeStart(act, new Intent(act, FakeGpsConfigActivity.class));
                }
                update.run();
            }
        });
        root.addView(toggleBtn);

        TextView presetLbl = OsBoxAppFactory.makeMuted(act, "PRESET KOTA CEPAT");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = OsBoxModels.dp(act, 10);
        plp.bottomMargin = OsBoxModels.dp(act, 6);
        root.addView(presetLbl, plp);

        for (int i = 0; i < GPS_PRESETS_LABEL.length; i += 2) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 2 && (i + k) < GPS_PRESETS_LABEL.length; k++) {
                final int idx = i + k;
                TextView btn = OsBoxAppFactory.makeActionChip(act, GPS_PRESETS_LABEL[idx], 0xFF1E293B,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                FakeGpsManager.saveLocation(act,
                                        GPS_PRESETS_LABEL[idx],
                                        GPS_PRESETS_LAT[idx],
                                        GPS_PRESETS_LNG[idx]);
                                Toast.makeText(act, "Lokasi diatur: " + GPS_PRESETS_LABEL[idx], Toast.LENGTH_SHORT).show();
                                update.run();
                            }
                        });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, OsBoxModels.dp(act, 38), 1f);
                blp.setMargins(OsBoxModels.dp(act, 3), OsBoxModels.dp(act, 3),
                        OsBoxModels.dp(act, 3), OsBoxModels.dp(act, 3));
                row.addView(btn, blp);
            }
            root.addView(row);
        }

        TextView cfgBtn = OsBoxAppFactory.makeActionChip(act, "Pengaturan Koordinat Lengkap", 0xFF334155,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OsBoxAppFactory.safeStart(act, new Intent(act, FakeGpsConfigActivity.class));
                    }
                });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = OsBoxModels.dp(act, 8);
        root.addView(cfgBtn, clp);

        update.run();
        win.onTickCallback = update;
        return scrollWrap(act, root);
    }

    // ---- 12. REAL INSTALLED ANDROID APPS LAUNCHER ----
    private static View buildAndroidApps(final Context act, final OsBoxAppFactory.OsBoxHost host) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10),
                OsBoxModels.dp(act, 12), OsBoxModels.dp(act, 10));

        final EditText search = new EditText(act);
        search.setHint("Cari aplikasi Android...");
        search.setHintTextColor(0x66FFFFFF);
        search.setTextColor(Color.WHITE);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        search.setSingleLine(true);
        search.setPadding(OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8),
                OsBoxModels.dp(act, 10), OsBoxModels.dp(act, 8));
        search.setBackground(OsBoxModels.roundRect(act, 0xFF152238, 10, 0x22FFFFFF, 1));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = OsBoxModels.dp(act, 8);
        root.addView(search, slp);

        final LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        final TextView loading = OsBoxAppFactory.makeMuted(act, "Memuat daftar aplikasi...");
        list.addView(loading);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final List<AppEntry> allEntries = new ArrayList<>();

        final Runnable renderFiltered = new Runnable() {
            @Override
            public void run() {
                String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                list.removeAllViews();
                int shown = 0;
                for (final AppEntry e : allEntries) {
                    if (!q.isEmpty() && !e.label.toLowerCase(Locale.ROOT).contains(q)) continue;
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6),
                            OsBoxModels.dp(act, 8), OsBoxModels.dp(act, 6));
                    row.setBackground(OsBoxModels.roundRect(act, 0xFF132036, 10, 0x1AFFFFFF, 1));

                    ImageView iv = new ImageView(act);
                    iv.setImageDrawable(e.icon);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                            OsBoxModels.dp(act, 30), OsBoxModels.dp(act, 30));
                    ilp.rightMargin = OsBoxModels.dp(act, 10);
                    row.addView(iv, ilp);

                    TextView tv = new TextView(act);
                    tv.setTypeface(OsBoxModels.fontMedium());
                    tv.setText(e.label);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    row.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            host.launchAndroidPackage(e.pkg);
                        }
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = OsBoxModels.dp(act, 5);
                    list.addView(row, rlp);
                    shown++;
                    if (shown >= 60) break;
                }
                if (shown == 0) {
                    list.addView(OsBoxAppFactory.makeMuted(act, "Tidak ada aplikasi cocok."));
                }
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { renderFiltered.run(); }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> loaded = new ArrayList<>();
                try {
                    final PackageManager pm = act.getPackageManager();
                    Intent main = new Intent(Intent.ACTION_MAIN, null);
                    main.addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> resolved = pm.queryIntentActivities(main, 0);
                    String self = act.getPackageName();
                    if (resolved != null) {
                        for (ResolveInfo ri : resolved) {
                            if (ri == null || ri.activityInfo == null) continue;
                            String pkg = ri.activityInfo.packageName;
                            if (TextUtils.isEmpty(pkg) || self.equals(pkg)) continue;
                            try {
                                String label = String.valueOf(ri.loadLabel(pm));
                                Drawable icon = ri.loadIcon(pm);
                                loaded.add(new AppEntry(label, pkg, icon));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    Collections.sort(loaded, new Comparator<AppEntry>() {
                        @Override
                        public int compare(AppEntry a, AppEntry b) {
                            return a.label.compareToIgnoreCase(b.label);
                        }
                    });
                } catch (Exception ignored) {
                }
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            allEntries.clear();
                            allEntries.addAll(loaded);
                            renderFiltered.run();
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }).start();

        return root;
    }

    private static final class AppEntry {
        final String label;
        final String pkg;
        final Drawable icon;

        AppEntry(String label, String pkg, Drawable icon) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
        }
    }
}
