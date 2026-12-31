package id.pribadi.iphone15launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Real geocoding search helper for Fake GPS.
 * Supports searching by place name, street address, district, city, landmark,
 * postal code, or pasted "lat, lng" coordinates.
 * Uses Android Geocoder first, with OpenStreetMap Nominatim HTTPS fallback.
 */
final class LocationSearchHelper {

    static final class SearchResult {
        final String title;
        final String subtitle;
        final double lat;
        final double lng;
        final String source;

        SearchResult(String title, String subtitle, double lat, double lng, String source) {
            this.title = title;
            this.subtitle = subtitle;
            this.lat = lat;
            this.lng = lng;
            this.source = source;
        }
    }

    interface Callback {
        void onResults(List<SearchResult> results, String statusMessage);
    }

    private static final int MAX_RESULTS = 6;
    private static final int HTTP_TIMEOUT_MS = 6000;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicInteger searchSeq = new AtomicInteger(0);
    private volatile boolean closed = false;

    LocationSearchHelper(Context context) {
        this.appContext = context.getApplicationContext();
    }

    void search(String rawQuery, final Callback callback) {
        if (callback == null || closed) return;
        final String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.isEmpty()) {
            callback.onResults(new ArrayList<SearchResult>(),
                    "Masukkan nama tempat, alamat, kota, atau kode pos.");
            return;
        }

        // Fast path: user pasted coordinates directly (e.g. "-6.1754, 106.8272")
        SearchResult direct = parseDirectCoordinates(query);
        if (direct != null) {
            List<SearchResult> list = new ArrayList<>();
            list.add(direct);
            callback.onResults(list, "Koordinat terdeteksi — ketuk hasil untuk memilih.");
            return;
        }

        final int seq = searchSeq.incrementAndGet();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                List<SearchResult> results = new ArrayList<>();
                boolean hadNetworkOrServiceError = false;

                // 1) Try native Android Geocoder first
                try {
                    if (Geocoder.isPresent()) {
                        results = queryAndroidGeocoder(query);
                    }
                } catch (Exception ignored) {
                    hadNetworkOrServiceError = true;
                }

                // 2) Fallback to OpenStreetMap Nominatim HTTPS API if Geocoder returned empty
                if (results.isEmpty() && !closed && seq == searchSeq.get()) {
                    try {
                        results = queryNominatim(query);
                    } catch (Exception ignored) {
                        hadNetworkOrServiceError = true;
                    }
                }

                if (closed || seq != searchSeq.get()) return;

                final List<SearchResult> finalResults = results;
                final String msg;
                if (!finalResults.isEmpty()) {
                    String src = finalResults.get(0).source;
                    msg = "Ditemukan " + finalResults.size() + " lokasi (" + src + ") · Ketuk untuk memilih.";
                } else if (hadNetworkOrServiceError) {
                    msg = "Gagal mencari lokasi. Pastikan koneksi internet aktif lalu coba lagi.";
                } else {
                    msg = "Lokasi tidak ditemukan untuk \"" + query + "\". Coba tambah nama kota atau kode pos.";
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!closed && seq == searchSeq.get()) {
                            callback.onResults(finalResults, msg);
                        }
                    }
                });
            }
        });
    }

    private SearchResult parseDirectCoordinates(String input) {
        String[] parts = input.split("\\s*[,;]\\s*|\\s+");
        if (parts.length != 2) return null;
        try {
            double lat = Double.parseDouble(parts[0].replace(',', '.'));
            double lng = Double.parseDouble(parts[1].replace(',', '.'));
            if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) return null;
            String label = String.format(Locale.US, "Titik %.4f, %.4f", lat, lng);
            return new SearchResult(label, "Input koordinat langsung", lat, lng, "Koordinat");
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<SearchResult> queryAndroidGeocoder(String query) throws Exception {
        Geocoder geocoder = new Geocoder(appContext, new Locale("id", "ID"));
        List<Address> addresses;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            addresses = Api33GeocoderHelper.getFromLocationName(geocoder, query, MAX_RESULTS);
        } else {
            addresses = queryLegacyGeocoder(geocoder, query);
        }

        List<SearchResult> out = new ArrayList<>();
        if (addresses == null) return out;
        for (Address a : addresses) {
            if (a == null || !a.hasLatitude() || !a.hasLongitude()) continue;
            String title = buildShortTitle(a, query);
            String subtitle = buildFullAddress(a);
            out.add(new SearchResult(title, subtitle, a.getLatitude(), a.getLongitude(), "Geocoder"));
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private List<Address> queryLegacyGeocoder(Geocoder geocoder, String query) throws Exception {
        return geocoder.getFromLocationName(query, MAX_RESULTS);
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33GeocoderHelper {
        private Api33GeocoderHelper() {}

        static List<Address> getFromLocationName(Geocoder geocoder, String query, int maxResults)
                throws Exception {
            final List<Address> holder = new ArrayList<>();
            final CountDownLatch latch = new CountDownLatch(1);
            geocoder.getFromLocationName(query, maxResults, new Geocoder.GeocodeListener() {
                @Override
                public void onGeocode(List<Address> addresses) {
                    if (addresses != null) {
                        synchronized (holder) {
                            holder.addAll(addresses);
                        }
                    }
                    latch.countDown();
                }

                @Override
                public void onError(String errorMessage) {
                    latch.countDown();
                }
            });
            latch.await(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            synchronized (holder) {
                return new ArrayList<>(holder);
            }
        }
    }

    private List<SearchResult> queryNominatim(String query) throws Exception {
        String encoded = URLEncoder.encode(query, "UTF-8");
        String urlStr = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit="
                + MAX_RESULTS + "&addressdetails=1&accept-language=id&q=" + encoded;
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(HTTP_TIMEOUT_MS);
        conn.setReadTimeout(HTTP_TIMEOUT_MS);
        conn.setRequestProperty("User-Agent", "iPhone15LauncherPribadi/1.0 (Android FakeGpsSearch)");
        conn.setRequestProperty("Accept", "application/json");

        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code);
            }
            String body = readStream(conn.getInputStream());
            JSONArray arr = new JSONArray(body);
            List<SearchResult> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String latStr = obj.optString("lat", "");
                String lonStr = obj.optString("lon", "");
                if (TextUtils.isEmpty(latStr) || TextUtils.isEmpty(lonStr)) continue;
                double lat = Double.parseDouble(latStr);
                double lng = Double.parseDouble(lonStr);
                String displayName = obj.optString("display_name", "");
                String shortName = obj.optString("name", "");
                if (TextUtils.isEmpty(shortName) && !TextUtils.isEmpty(displayName)) {
                    int comma = displayName.indexOf(',');
                    shortName = comma > 0 ? displayName.substring(0, comma).trim() : displayName;
                }
                if (TextUtils.isEmpty(shortName)) {
                    shortName = query;
                }
                String sub = !TextUtils.isEmpty(displayName)
                        ? displayName
                        : String.format(Locale.US, "%.4f, %.4f", lat, lng);
                out.add(new SearchResult(shortName, sub, lat, lng, "OpenStreetMap"));
            }
            return out;
        } finally {
            conn.disconnect();
        }
    }

    private String readStream(InputStream is) throws Exception {
        if (is == null) return "[]";
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        } finally {
            try { br.close(); } catch (Exception ignored) {}
            try { is.close(); } catch (Exception ignored) {}
        }
        return sb.toString();
    }

    private String buildShortTitle(Address a, String fallback) {
        if (!TextUtils.isEmpty(a.getFeatureName()) && !isPureDigits(a.getFeatureName())) {
            return a.getFeatureName();
        }
        if (!TextUtils.isEmpty(a.getSubLocality())) return a.getSubLocality();
        if (!TextUtils.isEmpty(a.getLocality())) return a.getLocality();
        if (!TextUtils.isEmpty(a.getSubAdminArea())) return a.getSubAdminArea();
        if (!TextUtils.isEmpty(a.getAdminArea())) return a.getAdminArea();
        return fallback;
    }

    private String buildFullAddress(Address a) {
        String line0 = a.getAddressLine(0);
        if (!TextUtils.isEmpty(line0)) return line0;
        StringBuilder sb = new StringBuilder();
        appendPart(sb, a.getThoroughfare());
        appendPart(sb, a.getSubLocality());
        appendPart(sb, a.getLocality());
        appendPart(sb, a.getSubAdminArea());
        appendPart(sb, a.getAdminArea());
        appendPart(sb, a.getPostalCode());
        appendPart(sb, a.getCountryName());
        return sb.length() > 0
                ? sb.toString()
                : String.format(Locale.US, "%.4f, %.4f", a.getLatitude(), a.getLongitude());
    }

    private void appendPart(StringBuilder sb, String part) {
        if (TextUtils.isEmpty(part)) return;
        if (sb.length() > 0) sb.append(", ");
        sb.append(part.trim());
    }

    private boolean isPureDigits(String s) {
        if (TextUtils.isEmpty(s)) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isDigit(c) && c != '-' && c != ' ') return false;
        }
        return true;
    }

    void shutdown() {
        closed = true;
        searchSeq.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
    }
}
