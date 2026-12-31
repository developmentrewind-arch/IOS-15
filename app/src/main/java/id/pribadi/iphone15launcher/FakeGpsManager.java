package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.CopyOnWriteArrayList;

public final class FakeGpsManager {

    public static final String PREFS_NAME = "iphone15_launcher_prefs";
    private static final String KEY_ENABLED = "fake_gps_enabled";
    private static final String KEY_LABEL = "fake_gps_label";
    private static final String KEY_LAT = "fake_gps_lat";
    private static final String KEY_LNG = "fake_gps_lng";

    public static final String DEFAULT_LABEL = "Jakarta";
    public static final double DEFAULT_LAT = -6.2088;
    public static final double DEFAULT_LNG = 106.8456;

    public static class PresetLocation {
        public final String label;
        public final double lat;
        public final double lng;

        public PresetLocation(String label, double lat, double lng) {
            this.label = label;
            this.lat = lat;
            this.lng = lng;
        }
    }

    public static final PresetLocation[] PRESETS = new PresetLocation[] {
            new PresetLocation("Jakarta", -6.2088, 106.8456),
            new PresetLocation("Bandung", -6.9175, 107.6191),
            new PresetLocation("Surabaya", -7.2575, 112.7521),
            new PresetLocation("Yogyakarta", -7.7956, 110.3695),
            new PresetLocation("Denpasar", -8.6705, 115.2126),
            new PresetLocation("Medan", 3.5952, 98.6722)
    };

    public enum Result {
        OK,
        NEEDS_MOCK_SETTING,
        UNAVAILABLE
    }

    public interface StatusListener {
        void onFakeGpsStateChanged(boolean active, String label, double lat, double lng);
    }

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<StatusListener> listeners = new CopyOnWriteArrayList<>();
    private static volatile boolean running = false;
    private static volatile Context appContext;
    private static volatile double activeLat = DEFAULT_LAT;
    private static volatile double activeLng = DEFAULT_LNG;
    private static volatile String activeLabel = DEFAULT_LABEL;
    private static volatile boolean gpsProviderAdded = false;
    private static volatile boolean netProviderAdded = false;

    private static final Runnable pushRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running || appContext == null) return;
            pushMockLocations(appContext, activeLat, activeLng);
            handler.postDelayed(this, 1500L);
        }
    };

    private FakeGpsManager() {}

    public static void addListener(StatusListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(StatusListener listener) {
        listeners.remove(listener);
    }

    private static void notifyListeners() {
        final boolean isRunning = running;
        final String label = activeLabel;
        final double lat = activeLat;
        final double lng = activeLng;
        handler.post(new Runnable() {
            @Override
            public void run() {
                for (StatusListener l : listeners) {
                    try {
                        l.onFakeGpsStateChanged(isRunning, label, lat, lng);
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void loadSavedState(Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = prefs(ctx);
            activeLabel = sp.getString(KEY_LABEL, DEFAULT_LABEL);
            activeLat = Double.parseDouble(sp.getString(KEY_LAT, String.valueOf(DEFAULT_LAT)));
            activeLng = Double.parseDouble(sp.getString(KEY_LNG, String.valueOf(DEFAULT_LNG)));
        } catch (Exception e) {
            if (activeLabel == null || activeLabel.trim().isEmpty()) {
                activeLabel = DEFAULT_LABEL;
            }
            activeLat = DEFAULT_LAT;
            activeLng = DEFAULT_LNG;
        }
    }

    public static boolean isEnabled(Context ctx) {
        return running;
    }

    public static String getSavedLabel(Context ctx) {
        loadSavedState(ctx);
        return activeLabel;
    }

    public static double getSavedLat(Context ctx) {
        loadSavedState(ctx);
        return activeLat;
    }

    public static double getSavedLng(Context ctx) {
        loadSavedState(ctx);
        return activeLng;
    }

    public static void saveLocation(Context ctx, String label, double lat, double lng) {
        double clampedLat = Math.max(-90.0, Math.min(90.0, lat));
        double clampedLng = Math.max(-180.0, Math.min(180.0, lng));
        String safeLabel = (label == null || label.trim().isEmpty()) ? "Kustom" : label.trim();

        activeLabel = safeLabel;
        activeLat = clampedLat;
        activeLng = clampedLng;
        prefs(ctx).edit()
                .putString(KEY_LABEL, safeLabel)
                .putString(KEY_LAT, String.valueOf(clampedLat))
                .putString(KEY_LNG, String.valueOf(clampedLng))
                .apply();

        if (running && appContext != null) {
            pushMockLocations(appContext, activeLat, activeLng);
        }
        notifyListeners();
    }

    public static Result toggle(Context ctx) {
        if (running) {
            stop(ctx);
            return Result.OK;
        } else {
            return start(ctx);
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean addProviderSafely(LocationManager lm, String provider) {
        try {
            try {
                lm.removeTestProvider(provider);
            } catch (IllegalArgumentException ignored) {
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ProviderProperties props = new ProviderProperties.Builder()
                        .setHasNetworkRequirement(false)
                        .setHasSatelliteRequirement(false)
                        .setHasCellRequirement(false)
                        .setHasMonetaryCost(false)
                        .setHasAltitudeSupport(true)
                        .setHasSpeedSupport(true)
                        .setHasBearingSupport(true)
                        .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                        .setAccuracy(ProviderProperties.ACCURACY_FINE)
                        .build();
                lm.addTestProvider(provider, props);
            } else {
                addLegacyTestProvider(lm, provider);
            }
            lm.setTestProviderEnabled(provider, true);
            return true;
        } catch (SecurityException se) {
            return false;
        } catch (IllegalArgumentException iae) {
            return false;
        }
    }

    @android.annotation.SuppressLint("WrongConstant")
    @SuppressWarnings("deprecation")
    private static void addLegacyTestProvider(LocationManager lm, String provider) {
        lm.addTestProvider(
                provider,
                false, false, false, false,
                true, true, true,
                Criteria.POWER_LOW,
                Criteria.ACCURACY_FINE
        );
    }

    public static Result start(Context ctx) {
        appContext = ctx.getApplicationContext();
        loadSavedState(appContext);

        LocationManager lm = (LocationManager) appContext.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            return Result.UNAVAILABLE;
        }

        gpsProviderAdded = addProviderSafely(lm, LocationManager.GPS_PROVIDER);
        if (!gpsProviderAdded) {
            running = false;
            prefs(appContext).edit().putBoolean(KEY_ENABLED, false).apply();
            notifyListeners();
            return Result.NEEDS_MOCK_SETTING;
        }

        netProviderAdded = addProviderSafely(lm, LocationManager.NETWORK_PROVIDER);
        running = true;
        prefs(appContext).edit().putBoolean(KEY_ENABLED, true).apply();

        handler.removeCallbacks(pushRunnable);
        pushMockLocations(appContext, activeLat, activeLng);
        handler.postDelayed(pushRunnable, 1500L);
        notifyListeners();
        return Result.OK;
    }

    public static void stop(Context ctx) {
        handler.removeCallbacks(pushRunnable);
        running = false;
        Context c = ctx != null ? ctx.getApplicationContext() : appContext;
        if (c != null) {
            prefs(c).edit().putBoolean(KEY_ENABLED, false).apply();
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                removeProviderSafely(lm, LocationManager.GPS_PROVIDER);
                removeProviderSafely(lm, LocationManager.NETWORK_PROVIDER);
            }
        }
        gpsProviderAdded = false;
        netProviderAdded = false;
        notifyListeners();
    }

    private static void removeProviderSafely(LocationManager lm, String provider) {
        try {
            lm.setTestProviderEnabled(provider, false);
        } catch (Exception ignored) {
        }
        try {
            lm.removeTestProvider(provider);
        } catch (Exception ignored) {
        }
    }

    private static void pushMockLocations(Context ctx, double lat, double lng) {
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        if (gpsProviderAdded) {
            pushSingleLocation(lm, LocationManager.GPS_PROVIDER, lat, lng);
        }
        if (netProviderAdded) {
            pushSingleLocation(lm, LocationManager.NETWORK_PROVIDER, lat, lng);
        }
    }

    private static void pushSingleLocation(LocationManager lm, String provider, double lat, double lng) {
        try {
            Location loc = new Location(provider);
            loc.setLatitude(lat);
            loc.setLongitude(lng);
            loc.setAltitude(10.0);
            loc.setAccuracy(3.0f);
            loc.setSpeed(0.0f);
            loc.setBearing(0.0f);
            loc.setTime(System.currentTimeMillis());
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            loc.setVerticalAccuracyMeters(1.0f);
            loc.setSpeedAccuracyMetersPerSecond(0.1f);
            loc.setBearingAccuracyDegrees(0.1f);
            lm.setTestProviderLocation(provider, loc);
        } catch (SecurityException se) {
            stop(appContext);
        } catch (Exception ignored) {
        }
    }
}
