package tv.zenhome.mqtt;

import android.content.Context;

import tv.zenhome.actions.AppLauncher;
import tv.zenhome.actions.KeyInjector;
import tv.zenhome.config.DockConfig;
import tv.zenhome.config.SnapshotStore;
import tv.zenhome.web.Json;

/**
 * Commands received on the topic zenhome/{id}/cmd. Accepted forms:
 * {@code home}, {@code key:home}, {@code launch:com.package}, {@code {"key":"home"}},
 * {@code {"action":"launch","pkg":"..."}}, {@code {"action":"config",...}}, {@code {"action":"inputs"}} (or settings, restore).
 */
final class MqttCommands {

    private MqttCommands() {}

    /** Runs the command; throws if it is invalid or fails. */
    static void run(Context app, String body) throws Exception {
        Json json = Json.parse(body);
        String key = json.str("key");
        String action = json.str("action");
        String pkg = json.str("pkg");
        if (key == null && body.indexOf('{') < 0) {
            if (body.startsWith("launch:")) {
                action = "launch";
                pkg = body.substring(7).trim();
            } else if (body.startsWith("key:")) {
                key = body.substring(4).trim();
            } else {
                key = body;
            }
        }
        if (action == null) action = json.str("cmd");
        if ("launch".equalsIgnoreCase(action) || pkg != null && key == null) {
            AppLauncher.launch(app, pkg);
        } else if ("inputs".equalsIgnoreCase(action) || "inputs".equalsIgnoreCase(key)) {
            AppLauncher.openInputs(app);
        } else if ("settings".equalsIgnoreCase(action) || "settings".equalsIgnoreCase(key)) {
            AppLauncher.openSettings(app);
        } else if ("restore".equalsIgnoreCase(action) || "restore".equalsIgnoreCase(key)) {
            SnapshotStore.restore(app);
        } else if ("config".equalsIgnoreCase(action)) {
            DockConfig.apply(app, json.str("title_mode"), json.str("title"), toInt(json.str("layout")),
                    json.str("dock"), toInt(json.str("interval")));
        } else if (key != null) {
            if (!key.matches("(?i)[a-z0-9_]{1,32}")) throw new IllegalArgumentException("invalid key");
            KeyInjector.send(app, key);
        }
    }

    /** Integer parsed from a text, or null when absent or unreadable. */
    static Integer toInt(String s) {
        if (s == null) return null;
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
