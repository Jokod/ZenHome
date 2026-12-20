package tv.zenhome.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Routing table: exact "METHOD path" first, then prefixes. */
public final class Routes {

    private final Map<String, Route> exact = new HashMap<>();
    private final List<String> prefixKeys = new ArrayList<>();
    private final List<Route> prefixRoutes = new ArrayList<>();

    public Routes add(String method, String path, Route route) {
        exact.put(method + " " + path, route);
        return this;
    }

    /** Any {@code method} request whose path starts with {@code prefix}. */
    public Routes addPrefix(String method, String prefix, Route route) {
        prefixKeys.add(method + " " + prefix);
        prefixRoutes.add(route);
        return this;
    }

    /** The route to call, or null. */
    public Route find(String method, String path) {
        String key = method + " " + path;
        Route r = exact.get(key);
        if (r != null) return r;
        for (int i = 0; i < prefixKeys.size(); i++) {
            if (key.startsWith(prefixKeys.get(i))) return prefixRoutes.get(i);
        }
        return null;
    }
}
