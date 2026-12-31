package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real configurable outbound network access gateway for the OS Box Terminal.
 * Supports persistent HTTP proxy, timeout, and DNS preference settings, live Android
 * interface/route inspection, and real asynchronous outbound diagnostics:
 * ping (TCP reachability), nslookup, curl/head (via configured Proxy), probe (single host:port),
 * and myip.
 */
final class OsBoxNetworkTerminal {

    private static final String KEY_PROXY_HOST = "gw_proxy_host";
    private static final String KEY_PROXY_PORT = "gw_proxy_port";
    private static final String KEY_TIMEOUT_MS = "gw_timeout_ms";
    private static final String KEY_PREF_DNS = "gw_preferred_dns";

    private static final int DEFAULT_TIMEOUT_MS = 5000;
    private static final int MAX_BODY_CHARS = 900;

    interface OutputListener {
        void onLine(String text);
        void onGatewayChanged();
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean disposed = false;

    OsBoxNetworkTerminal(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(OsBoxModels.PREFS_NAME, Context.MODE_PRIVATE);
    }

    void dispose() {
        disposed = true;
        executor.shutdownNow();
    }

    String getProxyHost() {
        return prefs.getString(KEY_PROXY_HOST, "");
    }

    int getProxyPort() {
        return prefs.getInt(KEY_PROXY_PORT, 0);
    }

    boolean isProxyEnabled() {
        return !TextUtils.isEmpty(getProxyHost()) && getProxyPort() > 0;
    }

    int getTimeoutMs() {
        return prefs.getInt(KEY_TIMEOUT_MS, DEFAULT_TIMEOUT_MS);
    }

    String getPreferredDns() {
        return prefs.getString(KEY_PREF_DNS, "sistem");
    }

    String getBadgeText() {
        String transport = getTransportLabel();
        if (isProxyEnabled()) {
            return "GW: Proxy " + getProxyHost() + ":" + getProxyPort() + " · " + transport;
        }
        return "GW: Direct · " + transport + " · " + (getTimeoutMs() / 1000.0) + "s";
    }

    String getHelpSection() {
        return "--- Gerbang Jaringan Keluar (Real) ---\n"
                + "  gateway / config        - status gerbang aktif\n"
                + "  ifconfig / ip / route   - antarmuka, IP, GW, DNS\n"
                + "  netstat                 - kapabilitas jaringan\n"
                + "  proxy set <host>:<port> - set proxy HTTP keluar\n"
                + "  proxy off / show        - matikan / cek proxy\n"
                + "  dns set <ip> / show     - catat DNS preferensi\n"
                + "  timeout set <ms>        - batas waktu (500-30000)\n"
                + "  ping <host> [n]         - cek latensi keluar\n"
                + "  nslookup <domain>       - resolusi DNS asli\n"
                + "  curl <url>              - HTTP/HTTPS GET (via GW)\n"
                + "  head <url>              - header HTTP saja\n"
                + "  probe <host> <port>     - cek 1 port TCP tujuan\n"
                + "  myip                    - cek IP publik keluar\n"
                + "  wifi panel / settings   - buka setelan Wi-Fi\n"
                + "  mifi                    - buka Panel MiFi & Audit";
    }

    /** Returns true if this command was handled by the network gateway engine. */
    boolean tryHandle(String rawCmd, final OutputListener listener) {
        String cmd = rawCmd.trim();
        String lower = cmd.toLowerCase(Locale.ROOT);
        String[] parts = cmd.split("\\s+");
        if (parts.length == 0) return false;
        String head = parts[0].toLowerCase(Locale.ROOT);

        if ("gateway".equals(head) || "config".equals(head) || "gw".equals(head)) {
            post(listener, buildGatewaySummary());
            return true;
        }
        if ("ifconfig".equals(head) || "ip".equals(head) || "route".equals(head)) {
            post(listener, buildInterfaceReport());
            return true;
        }
        if ("netstat".equals(head)) {
            post(listener, buildNetstatReport());
            return true;
        }
        if ("proxy".equals(head)) {
            handleProxyCommand(parts, listener);
            return true;
        }
        if ("dns".equals(head)) {
            handleDnsCommand(parts, listener);
            return true;
        }
        if ("timeout".equals(head)) {
            handleTimeoutCommand(parts, listener);
            return true;
        }
        if ("wifi".equals(head) && parts.length >= 2) {
            if ("panel".equalsIgnoreCase(parts[1]) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                OsBoxAppFactory.safeStart(ctx, new Intent(Settings.Panel.ACTION_WIFI));
                post(listener, "Membuka Panel Wi-Fi sistem...");
            } else {
                OsBoxAppFactory.safeStart(ctx, new Intent(Settings.ACTION_WIFI_SETTINGS));
                post(listener, "Membuka Setelan Wi-Fi sistem...");
            }
            return true;
        }
        if ("mifi".equals(head)) {
            OsBoxAppFactory.safeStart(ctx, new Intent(ctx, NetworkMifiActivity.class));
            post(listener, "Membuka Panel MiFi & Diagnostik Wi-Fi...");
            return true;
        }
        if ("ping".equals(head)) {
            final String host = parts.length >= 2 ? parts[1] : "1.1.1.1";
            int count = 3;
            if (parts.length >= 3) {
                try { count = Math.max(1, Math.min(6, Integer.parseInt(parts[2]))); }
                catch (Exception ignored) {}
            }
            runPingAsync(host, count, listener);
            return true;
        }
        if ("nslookup".equals(head) || "resolve".equals(head)) {
            if (parts.length < 2) {
                post(listener, "Format: nslookup <domain>");
                return true;
            }
            runDnsLookupAsync(parts[1], listener);
            return true;
        }
        if ("curl".equals(head) || "http".equals(head) || "head".equals(head)) {
            if (parts.length < 2) {
                post(listener, "Format: " + head + " https://example.com");
                return true;
            }
            runHttpAsync(parts[1], "head".equals(head), listener);
            return true;
        }
        if ("probe".equals(head) || "nc".equals(head)) {
            if (parts.length < 3) {
                post(listener, "Format: probe <host> <port>");
                return true;
            }
            runProbeAsync(parts[1], parts[2], listener);
            return true;
        }
        if ("myip".equals(head) || lower.equals("ip public")) {
            runHttpAsync("https://api.ipify.org?format=text", false, listener);
            return true;
        }
        return false;
    }

    private void handleProxyCommand(String[] parts, OutputListener listener) {
        if (parts.length < 2 || "show".equalsIgnoreCase(parts[1])) {
            post(listener, isProxyEnabled()
                    ? "Proxy keluar aktif: HTTP " + getProxyHost() + ":" + getProxyPort()
                    : "Proxy keluar: OFF (mode Direct)");
            return;
        }
        if ("off".equalsIgnoreCase(parts[1]) || "direct".equalsIgnoreCase(parts[1])) {
            prefs.edit().remove(KEY_PROXY_HOST).remove(KEY_PROXY_PORT).apply();
            post(listener, "Proxy dimatikan. Jalur keluar kembali Direct.");
            notifyGwChanged(listener);
            return;
        }
        if ("set".equalsIgnoreCase(parts[1]) && parts.length >= 3) {
            String spec = parts[2].trim();
            int colon = spec.lastIndexOf(':');
            if (colon <= 0 || colon >= spec.length() - 1) {
                post(listener, "Format salah. Contoh: proxy set 127.0.0.1:8080");
                return;
            }
            String host = spec.substring(0, colon).trim();
            int port;
            try {
                port = Integer.parseInt(spec.substring(colon + 1).trim());
            } catch (Exception e) {
                post(listener, "Port tidak valid.");
                return;
            }
            if (host.isEmpty() || port < 1 || port > 65535) {
                post(listener, "Host tidak boleh kosong dan port harus 1-65535.");
                return;
            }
            prefs.edit().putString(KEY_PROXY_HOST, host).putInt(KEY_PROXY_PORT, port).apply();
            post(listener, "Proxy HTTP disimpan: " + host + ":" + port
                    + "\nDigunakan oleh perintah curl, head, dan myip.");
            notifyGwChanged(listener);
            return;
        }
        post(listener, "Format: proxy show | proxy off | proxy set <host>:<port>");
    }

    private void handleDnsCommand(String[] parts, OutputListener listener) {
        if (parts.length < 2 || "show".equalsIgnoreCase(parts[1])) {
            post(listener, "DNS preferensi OS Box: " + getPreferredDns()
                    + "\nDNS aktif sistem Android:\n  " + getSystemDnsSummary()
                    + "\n(Perubahan DNS global Android: Setelan -> Private DNS)");
            return;
        }
        if ("set".equalsIgnoreCase(parts[1]) && parts.length >= 3) {
            String ip = parts[2].trim();
            if ("system".equalsIgnoreCase(ip) || "sistem".equalsIgnoreCase(ip) || "auto".equalsIgnoreCase(ip)) {
                prefs.edit().remove(KEY_PREF_DNS).apply();
                post(listener, "DNS preferensi dikembalikan ke sistem Android.");
            } else {
                prefs.edit().putString(KEY_PREF_DNS, ip).apply();
                post(listener, "DNS preferensi dicatat: " + ip
                        + "\nCatatan: Tanpa root/VPN, resolver OS memakai DNS sistem (" + getSystemDnsSummary() + ").");
            }
            notifyGwChanged(listener);
            return;
        }
        post(listener, "Format: dns show | dns set <ip|sistem>");
    }

    private void handleTimeoutCommand(String[] parts, OutputListener listener) {
        if (parts.length < 2 || "show".equalsIgnoreCase(parts[1])) {
            post(listener, "Timeout gerbang keluar: " + getTimeoutMs() + " ms");
            return;
        }
        if ("set".equalsIgnoreCase(parts[1]) && parts.length >= 3) {
            try {
                int ms = Integer.parseInt(parts[2].trim());
                if (ms < 500 || ms > 30000) {
                    post(listener, "Timeout harus antara 500 dan 30000 ms.");
                    return;
                }
                prefs.edit().putInt(KEY_TIMEOUT_MS, ms).apply();
                post(listener, "Timeout diperbarui: " + ms + " ms");
                notifyGwChanged(listener);
            } catch (Exception e) {
                post(listener, "Format: timeout set <ms> (contoh: timeout set 4000)");
            }
            return;
        }
        post(listener, "Format: timeout show | timeout set <500-30000>");
    }

    private Proxy activeProxy() {
        if (!isProxyEnabled()) return Proxy.NO_PROXY;
        return new Proxy(Proxy.Type.HTTP, new InetSocketAddress(getProxyHost(), getProxyPort()));
    }

    private String getTransportLabel() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Offline";
            Network n = cm.getActiveNetwork();
            if (n == null) return "Offline";
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps == null) return "Offline";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "VPN";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Seluler";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            return "Terhubung";
        } catch (Exception e) {
            return "Offline";
        }
    }

    private String getSystemDnsSummary() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm != null ? cm.getActiveNetwork() : null;
            LinkProperties lp = (cm != null && n != null) ? cm.getLinkProperties(n) : null;
            if (lp == null || lp.getDnsServers().isEmpty()) return "-";
            StringBuilder sb = new StringBuilder();
            for (InetAddress dns : lp.getDnsServers()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(dns.getHostAddress());
            }
            return sb.toString();
        } catch (Exception e) {
            return "-";
        }
    }

    private String buildGatewaySummary() {
        return "=== Gerbang Jaringan OS Box ===\n"
                + "Transport  : " + getTransportLabel() + "\n"
                + "Mode       : " + (isProxyEnabled()
                ? "HTTP Proxy (" + getProxyHost() + ":" + getProxyPort() + ")" : "Direct") + "\n"
                + "Timeout    : " + getTimeoutMs() + " ms\n"
                + "DNS Pref   : " + getPreferredDns() + "\n"
                + "DNS Sistem : " + getSystemDnsSummary();
    }

    private String buildInterfaceReport() {
        StringBuilder sb = new StringBuilder();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm != null ? cm.getActiveNetwork() : null;
            LinkProperties lp = (cm != null && n != null) ? cm.getLinkProperties(n) : null;
            sb.append("Transport : ").append(getTransportLabel()).append("\n");
            if (lp == null) {
                return sb.append("Tidak ada antarmuka jaringan aktif.").toString();
            }
            sb.append("Interface : ").append(lp.getInterfaceName() != null ? lp.getInterfaceName() : "-").append("\n");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && lp.getMtu() > 0) {
                sb.append("MTU       : ").append(lp.getMtu()).append("\n");
            }
            for (LinkAddress la : lp.getLinkAddresses()) {
                sb.append("IP        : ").append(la.toString()).append("\n");
            }
            for (RouteInfo ri : lp.getRoutes()) {
                if (ri.isDefaultRoute() && ri.getGateway() != null) {
                    sb.append("Gateway   : ").append(ri.getGateway().getHostAddress()).append("\n");
                }
            }
            sb.append("DNS       : ").append(getSystemDnsSummary()).append("\n");
            if ("Wi-Fi".equals(getTransportLabel())) {
                WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
                WifiInfo wi = wm != null ? wm.getConnectionInfo() : null;
                if (wi != null) {
                    sb.append("Link      : ").append(wi.getLinkSpeed()).append(" Mbps");
                    if (wi.getFrequency() > 0) {
                        sb.append(" · ").append(wi.getFrequency()).append(" MHz");
                    }
                    sb.append("\nRSSI      : ").append(wi.getRssi()).append(" dBm");
                }
            }
        } catch (Exception e) {
            sb.append("Gagal membaca antarmuka: ").append(e.getMessage());
        }
        return sb.toString().trim();
    }

    private String buildNetstatReport() {
        StringBuilder sb = new StringBuilder();
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm != null ? cm.getActiveNetwork() : null;
            NetworkCapabilities caps = (cm != null && n != null) ? cm.getNetworkCapabilities(n) : null;
            sb.append("Jalur Aktif : ").append(getTransportLabel()).append("\n");
            if (caps != null) {
                sb.append("INTERNET    : ").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)).append("\n");
                sb.append("VALIDATED   : ").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)).append("\n");
                sb.append("NOT_METERED : ").append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)).append("\n");
                sb.append("Down/Up Est : ").append(caps.getLinkDownstreamBandwidthKbps() / 1000)
                        .append(" / ").append(caps.getLinkUpstreamBandwidthKbps() / 1000).append(" Mbps\n");
            } else {
                sb.append("Tidak ada koneksi aktif.\n");
            }
            sb.append("Proxy GW    : ").append(isProxyEnabled() ? getProxyHost() + ":" + getProxyPort() : "Direct");
        } catch (Exception e) {
            sb.append("Gagal membaca status: ").append(e.getMessage());
        }
        return sb.toString();
    }

    private void runPingAsync(final String host, final int count, final OutputListener listener) {
        final int timeout = getTimeoutMs();
        post(listener, "PING " + host + " (" + count + "x, timeout " + timeout + "ms)...");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    InetAddress addr = InetAddress.getByName(host);
                    String ip = addr.getHostAddress();
                    int ok = 0;
                    long min = Long.MAX_VALUE;
                    long max = 0;
                    long sum = 0;
                    StringBuilder out = new StringBuilder();
                    out.append("Tujuan: ").append(host).append(" [").append(ip).append("]\n");
                    for (int i = 1; i <= count && !disposed; i++) {
                        long t0 = System.currentTimeMillis();
                        boolean hit = tcpReach(ip, 443, Math.min(timeout, 3500))
                                || tcpReach(ip, 80, Math.min(timeout, 3500))
                                || addr.isReachable(Math.min(timeout, 2500));
                        long ms = Math.max(1, System.currentTimeMillis() - t0);
                        if (hit) {
                            ok++;
                            if (ms < min) min = ms;
                            if (ms > max) max = ms;
                            sum += ms;
                            out.append("seq=").append(i).append(" OK  ").append(ms).append(" ms\n");
                        } else {
                            out.append("seq=").append(i).append(" RTO / tidak terjangkau\n");
                        }
                    }
                    out.append("Hasil: ").append(ok).append("/").append(count).append(" terjangkau");
                    if (ok > 0) {
                        out.append(" · min/avg/max = ").append(min).append("/")
                                .append(sum / ok).append("/").append(max).append(" ms");
                    }
                    post(listener, out.toString());
                } catch (Exception e) {
                    post(listener, "PING gagal: " + safeMsg(e));
                }
            }
        });
    }

    private boolean tcpReach(String ip, int port, int timeoutMs) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(ip, port), timeoutMs);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void runDnsLookupAsync(final String domain, final OutputListener listener) {
        post(listener, "NSLOOKUP " + domain + "...");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    long t0 = System.currentTimeMillis();
                    InetAddress[] addrs = InetAddress.getAllByName(domain);
                    long ms = System.currentTimeMillis() - t0;
                    StringBuilder sb = new StringBuilder();
                    sb.append("Domain: ").append(domain).append(" (").append(ms).append(" ms)\n");
                    for (InetAddress a : addrs) {
                        sb.append("  -> ").append(a.getHostAddress()).append("\n");
                    }
                    post(listener, sb.toString().trim());
                } catch (Exception e) {
                    post(listener, "DNS gagal: " + safeMsg(e));
                }
            }
        });
    }

    private void runProbeAsync(final String host, final String portStr, final OutputListener listener) {
        final int port;
        try {
            port = Integer.parseInt(portStr.trim());
        } catch (Exception e) {
            post(listener, "Port tidak valid: " + portStr);
            return;
        }
        if (port < 1 || port > 65535) {
            post(listener, "Port harus antara 1 dan 65535.");
            return;
        }
        final int timeout = getTimeoutMs();
        post(listener, "PROBE " + host + ":" + port + "...");
        executor.execute(new Runnable() {
            @Override
            public void run() {
                long t0 = System.currentTimeMillis();
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(host, port), timeout);
                    long ms = System.currentTimeMillis() - t0;
                    post(listener, host + ":" + port + " -> OPEN (" + ms + " ms)");
                } catch (java.net.SocketTimeoutException te) {
                    post(listener, host + ":" + port + " -> TIMEOUT (" + timeout + " ms)");
                } catch (Exception e) {
                    long ms = System.currentTimeMillis() - t0;
                    post(listener, host + ":" + port + " -> CLOSED/REFUSED (" + ms + " ms)");
                }
            }
        });
    }

    private void runHttpAsync(final String rawUrl, final boolean headOnly, final OutputListener listener) {
        String normalized = rawUrl.trim();
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            normalized = "https://" + normalized;
        }
        final String targetUrl = normalized;
        final Proxy proxy = activeProxy();
        final int timeout = getTimeoutMs();
        post(listener, (headOnly ? "HEAD " : "GET ") + targetUrl
                + (isProxyEnabled() ? " [via Proxy]" : " [Direct]") + "...");

        executor.execute(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    long t0 = System.currentTimeMillis();
                    URL url = new URL(targetUrl);
                    String scheme = url.getProtocol().toLowerCase(Locale.ROOT);
                    if (!"http".equals(scheme) && !"https".equals(scheme)) {
                        post(listener, "Hanya protokol http:// dan https:// yang diizinkan.");
                        return;
                    }
                    conn = (HttpURLConnection) url.openConnection(proxy);
                    conn.setRequestMethod(headOnly ? "HEAD" : "GET");
                    conn.setConnectTimeout(timeout);
                    conn.setReadTimeout(timeout);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("User-Agent", "OSBox-Gateway/1.0 Android");

                    int code = conn.getResponseCode();
                    String msg = conn.getResponseMessage();
                    long ms = System.currentTimeMillis() - t0;
                    StringBuilder sb = new StringBuilder();
                    sb.append("HTTP ").append(code).append(" ").append(msg != null ? msg : "")
                            .append(" (").append(ms).append(" ms)\n");
                    String ct = conn.getContentType();
                    String srv = conn.getHeaderField("Server");
                    if (ct != null) sb.append("Content-Type: ").append(ct).append("\n");
                    if (srv != null) sb.append("Server: ").append(srv).append("\n");

                    if (!headOnly) {
                        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                        if (is != null) {
                            BufferedReader br = new BufferedReader(
                                    new InputStreamReader(is, StandardCharsets.UTF_8));
                            StringBuilder body = new StringBuilder();
                            char[] buf = new char[256];
                            int read;
                            while ((read = br.read(buf)) != -1 && body.length() < MAX_BODY_CHARS) {
                                body.append(buf, 0, Math.min(read, MAX_BODY_CHARS - body.length()));
                            }
                            br.close();
                            String text = body.toString().trim();
                            if (!text.isEmpty()) {
                                sb.append("---\n").append(text);
                                if (text.length() >= MAX_BODY_CHARS) {
                                    sb.append("\n... (dipotong ").append(MAX_BODY_CHARS).append(" char)");
                                }
                            }
                        }
                    }
                    post(listener, sb.toString().trim());
                } catch (Exception e) {
                    post(listener, "Request gagal: " + safeMsg(e));
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    private void post(final OutputListener listener, final String text) {
        if (disposed || listener == null) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!disposed) {
                    listener.onLine(text);
                }
            }
        });
    }

    private void notifyGwChanged(final OutputListener listener) {
        if (disposed || listener == null) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!disposed) {
                    listener.onGatewayChanged();
                }
            }
        });
    }

    private String safeMsg(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty()) ? e.getClass().getSimpleName() : m;
    }
}
