package tv.zenhome.ui;

import android.content.Context;

/** UI texts: res/values (English) and res/values-fr (French), looked up by name. */
public final class Str {

    private Str() {}

    /** Text of the key, in the TV's language. An unknown key is returned as is rather than crashing. */
    public static String get(Context c, String key, Object... args) {
        int id = c.getResources().getIdentifier(key, "string", c.getPackageName());
        if (id == 0) return key;
        return args.length == 0 ? c.getString(id) : c.getString(id, args);
    }
}
