package tv.zenhome.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/** The web panel's 4-digit PIN: created on first need, regenerable. */
public final class PinStore {

    private static final String KEY = "web_pin";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final SecureRandom RANDOM = new SecureRandom();

    private PinStore() {}

    private static String newPin() {
        return String.format(Locale.US, "%04d", RANDOM.nextInt(10000));
    }

    /** Returns the PIN, creating it if missing or corrupted. */
    public static String get(Context c) {
        SharedPreferences p = Prefs.of(c);
        String pin = p.getString(KEY, null);
        if (pin == null || !pin.matches("\\d{4}")) {
            pin = newPin();
            p.edit().putString(KEY, pin).apply();
        }
        return pin;
    }

    public static void regenerate(Context c) {
        Prefs.of(c).edit().putString(KEY, newPin()).apply();
    }

    /** Constant-time comparison: no leak through response time. */
    public static boolean check(Context c, String provided) {
        if (provided == null) return false;
        return MessageDigest.isEqual(get(c).getBytes(UTF8), provided.trim().getBytes(UTF8));
    }
}
