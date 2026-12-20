package tv.zenhome.config;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

import tv.zenhome.mqtt.MqttBridge;
import tv.zenhome.web.Json;

/** Full Zen Home state for the web panel and MQTT (the API's JSON format, unchanged). */
public final class StatusJson {

    private StatusJson() {}

    public static String build(Context c) {
        return build(c, NetUtil.localIpv4());
    }

    /** Variant with a fixed address: tests do not depend on the machine's network. */
    static String build(Context c, String ip) {
        SharedPreferences p = Prefs.of(c);
        int interval = p.getInt("interval_sec", 60);
        String iv = GlobalSettings.get(c, "zenhome_interval");
        if (iv != null) {
            try {
                interval = Math.max(10, Integer.parseInt(iv.trim()));
            } catch (NumberFormatException ignored) {
                // unreadable setting: keep the preferences value
            }
        }
        List<String> files = WallStore.list(c);
        StringBuilder walls = new StringBuilder("[");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) walls.append(',');
            walls.append(Json.quote(files.get(i)));
        }
        walls.append(']');
        MqttBridge mqtt = MqttBridge.get(c);
        return "{"
                + "\"ok\":true,"
                + "\"version\":" + Json.quote(AppInfo.version(c)) + ","
                + "\"ip\":" + Json.quote(ip) + ","
                + "\"port\":" + AppInfo.PORT + ","
                + "\"url\":" + Json.quote(ip.isEmpty() ? "" : ("http://" + ip + ":" + AppInfo.PORT)) + ","
                + "\"title_mode\":" + Json.quote(p.getString("title_mode", "device")) + ","
                + "\"title\":" + Json.quote(p.getString("title", "")) + ","
                + "\"device_name\":" + Json.quote(AppInfo.deviceName(c)) + ","
                + "\"layout\":" + p.getString("layout", "4") + ","
                + "\"dock\":" + Json.quote(p.getString("dock", "")) + ","
                + "\"dock_auto\":" + (!p.getBoolean("dock_user_set", false)) + ","
                + "\"interval\":" + interval + ","
                + "\"walls\":" + walls + ","
                + "\"walls_custom\":" + (!files.isEmpty()) + ","
                + "\"has_factory\":" + (p.getBoolean("factory_saved", false) || p.contains("snap_factory_title_mode")) + ","
                + "\"has_backup\":" + p.contains("snap_manual_title_mode") + ","
                + "\"snapshots\":" + SnapshotStore.json(c) + ","
                + "\"mqtt\":{"
                + "\"enabled\":" + MqttConfig.enabled(c) + ","
                + "\"connected\":" + mqtt.isConnected() + ","
                + "\"host\":" + Json.quote(MqttConfig.host(c)) + ","
                + "\"port\":" + MqttConfig.port(c) + ","
                + "\"user\":" + Json.quote(MqttConfig.user(c)) + ","
                + "\"has_pass\":" + (MqttConfig.pass(c).length() > 0) + ","
                + "\"discovery\":" + MqttConfig.discovery(c) + ","
                + "\"prefix\":" + Json.quote(MqttConfig.discoveryPrefix(c)) + ","
                + "\"error\":" + Json.quote(mqtt.lastError())
                + "}"
                + "}";
    }
}
