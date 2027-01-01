package id.pribadi.iphone15launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;
import com.google.firebase.FirebaseApp;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory;
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory;

/**
 * Configures Firebase App Check before any UI or Firebase AI Logic call.
 * Debug builds persist FIREBASE_APPCHECK_DEBUG_TOKEN synchronously with commit().
 * Release builds safely resolve recaptcha_site_key via getIdentifier().
 */
public final class AppCheckHelper {

    private static final String TAG = "AppCheckInit";
    private static final String DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN";
    private static final String DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store.";
    private static final String DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET";
    private static final String RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key";

    private static volatile boolean configured = false;

    private AppCheckHelper() {}

    public static void configureAppCheck(Context context, Intent intent) {
        if (configured || context == null) return;
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp initialized = FirebaseApp.initializeApp(context);
                if (initialized == null && FirebaseApp.getApps(context).isEmpty()) {
                    Log.w(TAG, "Firebase belum dikonfigurasi pada build ini (google-services.json tidak ditemukan).");
                    return;
                }
            }

            if (BuildConfig.DEBUG) {
                String debugToken = intent != null ? intent.getStringExtra(DEBUG_TOKEN_EXTRA) : null;
                if (!TextUtils.isEmpty(debugToken)) {
                    String persistenceKey = FirebaseApp.getInstance().getPersistenceKey();
                    SharedPreferences prefs = context.getSharedPreferences(
                            DEBUG_STORE_PREFIX + persistenceKey,
                            Context.MODE_PRIVATE);
                    // CRITICAL: MUST use synchronous commit() before installing DebugAppCheckProviderFactory.
                    prefs.edit()
                            .putString(DEBUG_SECRET_KEY, debugToken)
                            .commit();
                    Log.d(TAG, "App Check debug secret configured successfully.");
                } else {
                    Log.w(TAG, "No debug token found in Intent extra.");
                }

                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance());
                Log.d(TAG, "DebugAppCheckProviderFactory installed.");
            } else {
                int resId = context.getResources().getIdentifier(
                        RECAPTCHA_SITE_KEY_RES, "string", context.getPackageName());
                if (resId != 0) {
                    String siteKey = context.getString(resId);
                    if (!TextUtils.isEmpty(siteKey) && !siteKey.trim().isEmpty()) {
                        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                                RecaptchaAppCheckProviderFactory.getInstance(siteKey));
                        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.");
                    } else {
                        Log.e(TAG, "recaptcha_site_key resource string is blank.");
                    }
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found in package.");
                }
            }
            configured = true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize Firebase App Check", e);
        }
    }
}
