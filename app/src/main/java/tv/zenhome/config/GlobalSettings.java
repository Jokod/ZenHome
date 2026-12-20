package tv.zenhome.config;

import android.content.Context;
import android.provider.Settings;

/**
 * System settings (Settings.Global): the adb toolkit and the home screen read them without going through the app.
 * A refused read or write must never crash the caller: the value is simply absent.
 */
public final class GlobalSettings {

    private GlobalSettings() {}

    public static String get(Context c, String key) {
        try {
            return Settings.Global.getString(c.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void put(Context c, String key, String value) {
        try {
            Settings.Global.putString(c.getContentResolver(), key, value);
        } catch (RuntimeException ignored) {
            // WRITE_SECURE_SETTINGS permission missing: the private preferences remain the reference
        }
    }

    public static void delete(Context c, String key) {
        put(c, key, null);
    }
}
