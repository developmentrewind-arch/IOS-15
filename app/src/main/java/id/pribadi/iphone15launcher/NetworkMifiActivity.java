package id.pribadi.iphone15launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Native Android MiFi Manager & Defensive Wi-Fi Security Diagnostics.
 *
 * Adapted safely from the unified airsnitch + mifi-manager reference:
 * - mifi-manager: live connection monitor, gateway/router admin panel launcher,
 *   hotspot/tethering shortcuts, and native Wi-Fi sharing.
 * - airsnitch (defensive only): read-only security diagnostics of the user's OWN
 *   connected Wi-Fi network (security protocol, signal, gateway, DNS, and advisory).
 *
 * Raw monitor-mode/Scapy packet injection tools are intentionally not included as
 * they require root/Linux monitor interfaces and are outside safe device diagnostics.
 */
public class NetworkMifiActivity extends Activity {

    private static final int REQ_LOCATION_FOR_SSID = 5021;

    private final Typeface fontMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface fontBold = Typeface.create("sans-serif-medium", Typeface.BOLD);
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();

    private TextView statusBadge;
    private TextView netSummaryText;
    private TextView securityBadge;
    private TextView securityAdviceText;
    private TextView gatewayStatusText;
    private TextView locPermBtn;
    private EditText routerUrlInput;

    private String lastSummaryReport = "";
    private String detectedGatewayIp = "";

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
        title.setText("MiFi & Diagnostik Wi-Fi");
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
        subtitle.setText("Pengelola MiFi & audit keamanan pasif untuk jaringan Anda sendiri.");
        subtitle.setTextColor(0xB3FFFFFF);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subLp.bottomMargin = dp(12);
        card.addView(subtitle, subLp);

        // Section 1: Live Network Telemetry
        LinearLayout infoBox = makeSectionBox();
        TextView infoHeader = makeSectionTitle("Info Jaringan Aktif");
        infoBox.addView(infoHeader);

        netSummaryText = new TextView(this);
        netSummaryText.setTextColor(0xE6FFFFFF);
        netSummaryText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        netSummaryText.setLineSpacing(dp(2), 1.08f);
        LinearLayout.LayoutParams nsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nsLp.topMargin = dp(6);
        infoBox.addView(netSummaryText, nsLp);

        locPermBtn = makeActionChip("Izinkan Lokasi untuk Membaca SSID", 0x552563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION }, REQ_LOCATION_FOR_SSID);
            }
        });
        LinearLayout.LayoutParams lpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lpLp.topMargin = dp(10);
        infoBox.addView(locPermBtn, lpLp);
        card.addView(infoBox, makeSectionMargin());

        // Section 2: Defensive Security Audit (airsnitch-adapted safe check)
        LinearLayout secBox = makeSectionBox();
        LinearLayout secRow = new LinearLayout(this);
        secRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView secTitle = makeSectionTitle("Audit Keamanan Pasif");
        secRow.addView(secTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        securityBadge = new TextView(this);
        securityBadge.setTypeface(fontBold);
        securityBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        securityBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        secRow.addView(securityBadge);
        secBox.addView(secRow);

        securityAdviceText = new TextView(this);
        securityAdviceText.setTextColor(0xCCFFFFFF);
        securityAdviceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        securityAdviceText.setLineSpacing(dp(2), 1.08f);
        LinearLayout.LayoutParams saLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saLp.topMargin = dp(6);
        secBox.addView(securityAdviceText, saLp);

        gatewayStatusText = new TextView(this);
        gatewayStatusText.setTextColor(0x99FFFFFF);
        gatewayStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams gsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gsLp.topMargin = dp(6);
        secBox.addView(gatewayStatusText, gsLp);
        card.addView(secBox, makeSectionMargin());

        // Section 3: MiFi / Router Admin & Controls
        LinearLayout mifiBox = makeSectionBox();
        mifiBox.addView(makeSectionTitle("Panel Admin MiFi / Router"));

        routerUrlInput = new EditText(this);
        routerUrlInput.setHint("http://192.168.0.1");
        routerUrlInput.setHintTextColor(0x77FFFFFF);
        routerUrlInput.setTextColor(Color.WHITE);
        routerUrlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        routerUrlInput.setSingleLine(true);
        routerUrlInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(0x26FFFFFF);
        inBg.setCornerRadius(dp(14));
        inBg.setStroke(dp(1), 0x33FFFFFF);
        routerUrlInput.setBackground(inBg);
        LinearLayout.LayoutParams ruLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        ruLp.topMargin = dp(8);
        ruLp.bottomMargin = dp(8);
        mifiBox.addView(routerUrlInput, ruLp);

        TextView openAdminBtn = makeActionChip("Buka Halaman Admin MiFi", 0xFF2563EB, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openRouterAdmin();
            }
        });
        LinearLayout.LayoutParams oaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        oaLp.bottomMargin = dp(8);
        mifiBox.addView(openAdminBtn, oaLp);

        LinearLayout quickRow1 = new LinearLayout(this);
        quickRow1.setOrientation(LinearLayout.HORIZONTAL);
        quickRow1.addView(makeActionChip("Hotspot / Tethering", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openTetherSettings();
            }
        }), makeHalfLp(true));
        quickRow1.addView(makeActionChip("Setelan Wi-Fi", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSafeSettings(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
            }
        }), makeHalfLp(false));
        LinearLayout.LayoutParams qr1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qr1Lp.bottomMargin = dp(8);
        mifiBox.addView(quickRow1, qr1Lp);

        LinearLayout quickRow2 = new LinearLayout(this);
        quickRow2.setOrientation(LinearLayout.HORIZONTAL);
        quickRow2.addView(makeActionChip("QR Wi-Fi Sistem", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWifiQrScanner();
            }
        }), makeHalfLp(true));
        quickRow2.addView(makeActionChip("Salin Laporan", 0x33FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyReport();
            }
        }), makeHalfLp(false));
        mifiBox.addView(quickRow2);
        card.addView(mifiBox, makeSectionMargin());

        TextView note = new TextView(this);
        note.setText("Catatan: Skrip Python/Scapy & injeksi paket (mode monitor) pada airsnitch tidak didukung di Android non-root dan tidak disertakan; fitur ini difokuskan pada keamanan pasif & manajemen MiFi.");
        note.setTextColor(0x88FFFFFF);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.bottomMargin = dp(12);
        card.addView(note, noteLp);

        // Footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.addView(makeActionChip("Periksa Ulang", 0xFF16A34A, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshDiagnostics();
            }
        }), makeHalfLp(true));
        footer.addView(makeActionChip("Tutup", 0x22FFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }), makeHalfLp(false));
        card.addView(footer);

        scroll.addView(card);
        FrameLayout.LayoutParams scLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.gravity = Gravity.CENTER;
        scLp.setMargins(dp(20), dp(36), dp(20), dp(36));
        root.addView(scroll, scLp);

        setContentView(root);
        refreshDiagnostics();
    }

    private LinearLayout makeSectionBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1EFFFFFF);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0x22FFFFFF);
        box.setBackground(bg);
        return box;
    }

    private LinearLayout.LayoutParams makeSectionMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        return lp;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontBold);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        return tv;
    }

    private LinearLayout.LayoutParams makeHalfLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        if (left) lp.rightMargin = dp(4);
        else lp.leftMargin = dp(4);
        return lp;
    }

    private TextView makeActionChip(String text, int color, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setTypeface(fontMedium);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(48));
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x26FFFFFF);
        tv.setBackground(bg);
        tv.setOnClickListener(click);
        return tv;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDiagnostics();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION_FOR_SSID) {
            refreshDiagnostics();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bgExecutor.shutdownNow();
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("deprecation")
    private void refreshDiagnostics() {
        if (isFinishing() || isDestroyed()) return;
        locPermBtn.setVisibility(hasLocationPermission() ? View.GONE : View.VISIBLE);

        boolean onWifi = false;
        boolean onCell = false;
        WifiManager wm = null;
        String ipAddr = "-";
        String dnsList = "-";
        detectedGatewayIp = "";

        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);

            Network activeNet = cm != null ? cm.getActiveNetwork() : null;
            NetworkCapabilities caps = (cm != null && activeNet != null)
                    ? cm.getNetworkCapabilities(activeNet) : null;
            LinkProperties lp = (cm != null && activeNet != null)
                    ? cm.getLinkProperties(activeNet) : null;

            onWifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            onCell = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);

            if (lp != null) {
                for (LinkAddress la : lp.getLinkAddresses()) {
                    if (la.getAddress() instanceof Inet4Address) {
                        ipAddr = la.getAddress().getHostAddress();
                        break;
                    }
                }
                for (RouteInfo ri : lp.getRoutes()) {
                    if (ri.isDefaultRoute() && ri.getGateway() instanceof Inet4Address) {
                        detectedGatewayIp = ri.getGateway().getHostAddress();
                        break;
                    }
                }
                StringBuilder dnsSb = new StringBuilder();
                List<InetAddress> dns = lp.getDnsServers();
                for (int i = 0; i < dns.size(); i++) {
                    if (i > 0) dnsSb.append(", ");
                    dnsSb.append(dns.get(i).getHostAddress());
                }
                if (dnsSb.length() > 0) dnsList = dnsSb.toString();
            }
        } catch (Exception ignored) {
        }

        StringBuilder summary = new StringBuilder();
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(12));

        if (onWifi && wm != null) {
            badgeBg.setColor(0xFF16A34A);
            statusBadge.setText("WI-FI AKTIF");

            WifiInfo info = null;
            try {
                info = wm.getConnectionInfo();
            } catch (Exception ignored) {
            }
            String ssid = (info != null && info.getSSID() != null)
                    ? info.getSSID().replace("\"", "") : "-";
            if ("<unknown ssid>".equalsIgnoreCase(ssid)) {
                ssid = hasLocationPermission() ? "Tersembunyi / Tidak terbaca" : "(Perlu izin lokasi)";
            }
            String bssid = (info != null && !TextUtils.isEmpty(info.getBSSID())
                    && !"02:00:00:00:00:00".equals(info.getBSSID()))
                    ? info.getBSSID() : "(Terlindungi / Perlu izin lokasi)";
            int rssi = info != null ? info.getRssi() : -127;
            String quality = rssi >= -55 ? "Sangat Baik"
                    : rssi >= -67 ? "Baik"
                    : rssi >= -78 ? "Cukup" : "Lemah";
            int speed = info != null ? info.getLinkSpeed() : 0;
            int freq = info != null ? info.getFrequency() : 0;
            String band = freq >= 4900 ? "5 GHz" : freq >= 2400 ? "2.4 GHz" : "-";

            summary.append("SSID: ").append(ssid)
                    .append("\nBSSID: ").append(bssid)
                    .append("\nSinyal: ").append(rssi).append(" dBm (").append(quality).append(")")
                    .append("\nLink: ").append(speed).append(" Mbps · ").append(band)
                    .append("\nIP Perangkat: ").append(ipAddr)
                    .append("\nGateway / MiFi: ").append(TextUtils.isEmpty(detectedGatewayIp) ? "-" : detectedGatewayIp)
                    .append("\nDNS: ").append(dnsList);

            updateSecurityAudit(info, rssi, detectedGatewayIp);
            summary.append("\nKeamanan: ").append(securityBadge.getText());
            if (!TextUtils.isEmpty(detectedGatewayIp)) {
                routerUrlInput.setText("http://" + detectedGatewayIp);
                checkLocalGatewayReachability(detectedGatewayIp);
            } else {
                routerUrlInput.setText("http://192.168.0.1");
                gatewayStatusText.setText("Gateway tidak terdeteksi — Anda tetap bisa memasukkan IP MiFi manual.");
            }
        } else if (onCell) {
            badgeBg.setColor(0xFFD97706);
            statusBadge.setText("SELULER");
            summary.append("Terhubung lewat Data Seluler.")
                    .append("\nIP Perangkat: ").append(ipAddr)
                    .append("\nDNS: ").append(dnsList)
                    .append("\nSambungkan ke Wi-Fi / MiFi untuk audit keamanan & akses halaman admin router.");
            setSecurityBadge("NON WI-FI", 0x44FFFFFF,
                    "Tidak ada jaringan Wi-Fi aktif. Gunakan Hotspot / Tethering di bawah jika ingin berbagi koneksi dari OPPO A17.");
            gatewayStatusText.setText("Status admin gateway: tidak aktif.");
            if (TextUtils.isEmpty(routerUrlInput.getText().toString())) {
                routerUrlInput.setText("http://192.168.0.1");
            }
        } else {
            badgeBg.setColor(0xFFDC2626);
            statusBadge.setText("OFFLINE");
            summary.append("Perangkat tidak terhubung ke Wi-Fi maupun data seluler.");
            setSecurityBadge("OFFLINE", 0x44FFFFFF,
                    "Aktifkan Wi-Fi atau sambungkan ke MiFi terlebih dahulu lalu ketuk Periksa Ulang.");
            gatewayStatusText.setText("Status admin gateway: offline.");
        }

        statusBadge.setBackground(badgeBg);
        statusBadge.setTextColor(Color.WHITE);
        lastSummaryReport = summary.toString();
        netSummaryText.setText(lastSummaryReport);
    }

    private void updateSecurityAudit(WifiInfo info, int rssi, String gateway) {
        if (info == null) {
            setSecurityBadge("PERLU CEK", 0xFFD97706, "Tidak dapat membaca detail keamanan Wi-Fi.");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            int sec;
            try {
                sec = info.getCurrentSecurityType();
            } catch (Exception e) {
                setSecurityBadge("PERLU CEK", 0xFFD97706, "Detail keamanan Wi-Fi tidak dapat dibaca.");
                return;
            }
            switch (sec) {
                case WifiInfo.SECURITY_TYPE_SAE:
                case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE:
                case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT:
                    setSecurityBadge("AMAN · WPA3", 0xFF16A34A,
                            "Enkripsi modern WPA3 aktif. Tetap pastikan Client/AP Isolation aktif & WPS dimatikan di admin MiFi.");
                    break;
                case WifiInfo.SECURITY_TYPE_PSK:
                case WifiInfo.SECURITY_TYPE_EAP:
                    setSecurityBadge("AMAN · WPA2", 0xFF16A34A,
                            "Enkripsi WPA/WPA2 aktif. Rekomendasi keamanan: gunakan kata sandi kuat, matikan WPS, dan aktifkan Client/AP Isolation di halaman admin MiFi.");
                    break;
                case WifiInfo.SECURITY_TYPE_OWE:
                    setSecurityBadge("TERENKRIPSI", 0xFF2563EB,
                            "Menggunakan OWE (Enhanced Open). Hindari akses sensitif tanpa HTTPS/VPN.");
                    break;
                case WifiInfo.SECURITY_TYPE_OPEN:
                    setSecurityBadge("RENTAN · OPEN", 0xFFDC2626,
                            "Peringatan: jaringan ini TANPA kata sandi! Hindari transaksi penting dan aktifkan WPA2/WPA3 jika ini jaringan MiFi Anda.");
                    break;
                case WifiInfo.SECURITY_TYPE_WEP:
                    setSecurityBadge("RENTAN · WEP", 0xFFDC2626,
                            "Peringatan: enkripsi WEP sudah usang dan mudah dibobol. Segera ganti ke WPA2/WPA3 di admin MiFi.");
                    break;
                default:
                    setSecurityBadge("PERLU CEK", 0xFFD97706,
                            "Tipe keamanan tidak dikenali (" + sec + "). Periksa setelan WPA2/WPA3 di panel admin MiFi.");
                    break;
            }
        } else {
            setSecurityBadge("ANDROID < 12", 0x44FFFFFF,
                    "Detail protokol enkripsi otomatis memerlukan Android 12+. Cek status WPA2/WPA3 di Setelan Wi-Fi & aktifkan AP Isolation di admin MiFi.");
        }
        if (rssi < -78) {
            securityAdviceText.append("\n• Sinyal lemah (" + rssi + " dBm) dapat membuat koneksi MiFi tidak stabil.");
        }
    }

    private void setSecurityBadge(String badgeText, int color, String advice) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(color);
        securityBadge.setBackground(bg);
        securityBadge.setTextColor(Color.WHITE);
        securityBadge.setText(badgeText);
        securityAdviceText.setText(advice);
    }

    // Passive single-host reachability check ONLY to the user's own connected gateway (no scanning).
    private void checkLocalGatewayReachability(final String gatewayIp) {
        gatewayStatusText.setText("Memeriksa akses panel admin MiFi (" + gatewayIp + ")...");
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final boolean httpOpen = isLocalPortOpen(gatewayIp, 80);
                final boolean httpsOpen = !httpOpen && isLocalPortOpen(gatewayIp, 443);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (httpOpen) {
                            gatewayStatusText.setText("Panel admin MiFi terdeteksi di http://" + gatewayIp);
                        } else if (httpsOpen) {
                            gatewayStatusText.setText("Panel admin MiFi terdeteksi di https://" + gatewayIp);
                            routerUrlInput.setText("https://" + gatewayIp);
                        } else {
                            gatewayStatusText.setText("Panel admin web tidak merespons di port 80/443 (" + gatewayIp + ").");
                        }
                    }
                });
            }
        });
    }

    private boolean isLocalPortOpen(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 1000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void openRouterAdmin() {
        String raw = routerUrlInput.getText().toString().trim();
        if (raw.isEmpty()) {
            raw = TextUtils.isEmpty(detectedGatewayIp) ? "http://192.168.0.1" : "http://" + detectedGatewayIp;
        }
        if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            raw = "http://" + raw;
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(raw));
            startActivity(view);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada browser untuk membuka " + raw, Toast.LENGTH_SHORT).show();
        }
    }

    private void openTetherSettings() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.android.settings", "com.android.settings.TetherSettings"));
            startActivity(i);
        } catch (Exception e) {
            openSafeSettings(Settings.ACTION_WIRELESS_SETTINGS);
        }
    }

    private void openWifiQrScanner() {
        try {
            Intent qr = new Intent("android.settings.WIFI_DPP_ENROLLEE_QR_CODE_SCANNER");
            startActivity(qr);
        } catch (Exception e) {
            openSafeSettings(Settings.ACTION_WIFI_SETTINGS);
        }
    }

    private void copyReport() {
        ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cb != null) {
            cb.setPrimaryClip(ClipData.newPlainText("Diagnostik Wi-Fi", lastSummaryReport));
            Toast.makeText(this, "Laporan jaringan disalin ke papan klip.", Toast.LENGTH_SHORT).show();
        }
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
