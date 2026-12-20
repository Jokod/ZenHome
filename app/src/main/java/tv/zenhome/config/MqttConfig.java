package tv.zenhome.config;

import android.content.Context;
import android.content.SharedPreferences;

import tv.zenhome.mqtt.MqttBridge;

/** MQTT (Home Assistant) settings in the private preferences. */
public final class MqttConfig {

    private MqttConfig() {}

    public static boolean enabled(Context c) { return Prefs.of(c).getBoolean("mqtt_enabled", false); }
    public static String host(Context c) { return Prefs.of(c).getString("mqtt_host", ""); }
    public static int port(Context c) { return Prefs.of(c).getInt("mqtt_port", 1883); }
    public static String user(Context c) { return Prefs.of(c).getString("mqtt_user", ""); }
    public static String pass(Context c) { return Prefs.of(c).getString("mqtt_pass", ""); }
    public static boolean discovery(Context c) { return Prefs.of(c).getBoolean("mqtt_discovery", true); }
    public static String discoveryPrefix(Context c) { return Prefs.of(c).getString("mqtt_prefix", "homeassistant"); }

    /** Saves the non-null values (port clamped to 1-65535) then restarts the MQTT bridge. */
    public static void apply(Context c, Boolean enabled, String host, Integer port,
                             String user, String pass, Boolean discovery, String prefix) {
        SharedPreferences.Editor e = Prefs.of(c).edit();
        if (enabled != null) e.putBoolean("mqtt_enabled", enabled);
        if (host != null) e.putString("mqtt_host", host.trim());
        if (port != null) e.putInt("mqtt_port", Math.max(1, Math.min(65535, port)));
        if (user != null) e.putString("mqtt_user", user);
        if (pass != null) e.putString("mqtt_pass", pass);
        if (discovery != null) e.putBoolean("mqtt_discovery", discovery);
        if (prefix != null && prefix.trim().length() > 0) e.putString("mqtt_prefix", prefix.trim());
        e.apply();
        MqttBridge.get(c).restart();
    }
}
