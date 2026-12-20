package tv.zenhome.config;

import android.content.Context;
import android.content.SharedPreferences;

/** Access to Zen Home's private preferences (the name "zenhome" never changes: it is already on TVs). */
public final class Prefs {

    public static final String NAME = "zenhome";

    private Prefs() {}

    public static SharedPreferences of(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
