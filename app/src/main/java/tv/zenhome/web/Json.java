package tv.zenhome.web;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * JSON reading and writing for the web panel, on top of Android's {@code org.json}.
 * A missing, unreadable or too deeply nested input gives an empty object: every read then returns null.
 */
public final class Json {

    /** Maximum nesting accepted: beyond it, Android's parser would overflow its stack. */
    public static final int MAX_DEPTH = 32;

    private static final Json EMPTY = new Json(new JSONObject());

    private final JSONObject obj;

    private Json(JSONObject obj) {
        this.obj = obj;
    }

    /** Parses a JSON object; anything else (or anything too deep) gives an empty object. */
    public static Json parse(String text) {
        if (text == null || tooDeep(text)) return EMPTY;
        try {
            return new Json(new JSONObject(text));
        } catch (JSONException e) {
            return EMPTY;
        }
    }

    /**
     * The key's value as text: a string as is, a number or boolean as text ("12", "true");
     * null if the key is missing or null.
     */
    public String str(String key) {
        Object v = obj.opt(key);
        if (v == null || v == JSONObject.NULL) return null;
        return v instanceof String ? (String) v : String.valueOf(v);
    }

    /** True if the text nests objects or arrays deeper than {@link #MAX_DEPTH} levels. */
    static boolean tooDeep(String text) {
        int depth = 0;
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') i++;                 // the next character is escaped
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                if (++depth > MAX_DEPTH) return true;
            } else if (c == '}' || c == ']') {
                if (depth > 0) depth--;
            }
        }
        return false;
    }

    /** Quoted JSON string (null becomes {@code null}). */
    public static String quote(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '"': b.append("\\\""); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        b.append('"');
        return b.toString();
    }
}
