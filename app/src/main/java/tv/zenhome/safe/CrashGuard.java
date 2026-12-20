package tv.zenhome.safe;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

/**
 * Detects a crash loop of the home screen and switches to safe mode.
 *
 * Principle: each {@code Home} start increments a counter; it drops back to zero once the home screen
 * has held for {@link #STABLE_MS} or left the screen normally (onPause). A process that dies earlier
 * therefore leaves the counter as it is. After {@link #MAX_FAILS} failed starts within
 * {@link #WINDOW_MS}, the next start is in safe mode, locked until the versionCode changes
 * (a fix has arrived), the user leaves it, or {@code settings put global zenhome_safe 0}
 * is sent over adb.
 *
 * {@code zenhome_safe = 1} forces safe mode (without counting), which is also handy for testing it.
 * Separate preferences file from the configuration: a corrupted config cannot stop the guard from working.
 */
public final class CrashGuard {

    public static final String PREFS = "zenhome_guard";
    public static final String SETTING = "zenhome_safe";
    public static final int MAX_FAILS = 3;
    public static final long WINDOW_MS = 120_000L;
    public static final long STABLE_MS = 10_000L;

    private static final String TAG = "ZenGuard";
    private static final String K_FAILS = "fails";
    private static final String K_FIRST = "first";
    private static final String K_VERSION = "version";
    private static final String K_SAFE = "safe";
    private static final String K_FORCE_SEEN = "force_seen";
    private static final String K_FORCE_OFF = "force_off";

    private CrashGuard() { }

    /** Call at the very start of Home.onCreate. true = start in safe mode. */
    public static boolean begin(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            int version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
            String force = Settings.Global.getString(c.getContentResolver(), SETTING);
            return begin(p, System.currentTimeMillis(), version, force);
        } catch (Throwable t) {
            Log.w(TAG, "guard unavailable, starting normally", t);
            return false;
        }
    }

    /** The home screen is stable: the failure counter restarts from zero (a locked safe mode is not left). */
    public static void markStable(Context c) {
        try {
            markStable(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
        } catch (Throwable t) {
            Log.w(TAG, "markStable failed", t);
        }
    }

    /**
     * "Normal mode" button: leaves safe mode and clears the counter. A {@code zenhome_safe = 1} setting
     * still in place is ignored until its value changes (otherwise the button would be useless).
     */
    public static void leaveSafeMode(Context c) {
        try {
            String force = Settings.Global.getString(c.getContentResolver(), SETTING);
            leaveSafeMode(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), force);
        } catch (Throwable t) {
            Log.w(TAG, "leaveSafeMode failed", t);
        }
    }

    static boolean begin(SharedPreferences p, long now, int versionCode, String force) {
        int fails = p.getInt(K_FAILS, 0);
        long first = p.getLong(K_FIRST, 0L);
        boolean safe = p.getBoolean(K_SAFE, false);
        SharedPreferences.Editor e = p.edit();

        if (p.getInt(K_VERSION, -1) != versionCode) {   // new version: try normal mode again
            fails = 0; first = 0L; safe = false;
            e.putInt(K_VERSION, versionCode);
        }
        String seen = p.getString(K_FORCE_SEEN, null);
        if (force == null ? seen != null : !force.equals(seen)) {
            if ("0".equals(force)) { fails = 0; first = 0L; safe = false; }   // "0": reset, once only
            e.putString(K_FORCE_SEEN, force);
            e.remove(K_FORCE_OFF);
        }
        if ("1".equals(force) && !"1".equals(p.getString(K_FORCE_OFF, null))) {
            e.putInt(K_FAILS, fails).putLong(K_FIRST, first).putBoolean(K_SAFE, safe).commit();
            return true;
        }
        if (!safe) {
            if (fails > 0 && now - first > WINDOW_MS) fails = 0;
            if (fails >= MAX_FAILS) {
                safe = true;
            } else {
                if (fails == 0) first = now;
                fails++;
            }
        }
        // synchronous commit: the process may die right after
        e.putInt(K_FAILS, fails).putLong(K_FIRST, first).putBoolean(K_SAFE, safe).commit();
        return safe;
    }

    static void markStable(SharedPreferences p) {
        if (p.getBoolean(K_SAFE, false)) return;
        p.edit().putInt(K_FAILS, 0).putLong(K_FIRST, 0L).commit();
    }

    static void leaveSafeMode(SharedPreferences p) {
        leaveSafeMode(p, null);
    }

    static void leaveSafeMode(SharedPreferences p, String force) {
        SharedPreferences.Editor e = p.edit().putInt(K_FAILS, 0).putLong(K_FIRST, 0L).putBoolean(K_SAFE, false);
        if ("1".equals(force)) e.putString(K_FORCE_OFF, "1");
        e.commit();
    }
}
