package tv.zenhome.config;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.Charset;

import tv.zenhome.mqtt.MqttBridge;

/** Writes the home screen layout (title, grid, dock, rotation) and notifies the home screen. */
public final class DockConfig {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private DockConfig() {}

    /** Bumps the revision number: the home screen reloads and MQTT republishes the state. */
    public static void bumpRev(Context c) {
        String rev = String.valueOf(System.currentTimeMillis() / 1000L);
        GlobalSettings.put(c, "zenhome_rev", rev);
        Prefs.of(c).edit().putString("rev", rev).apply();
        c.sendBroadcast(new Intent(AppInfo.ACTION_RELOAD));
        MqttBridge.get(c).publishState();
    }

    /** Applies the non-null values. Grid: 4, 6 or 8 (anything else is 4). Rotation: 10 to 600 s. */
    public static void apply(Context c, String titleMode, String title, Integer layout, String dockCsv, Integer intervalSec) {
        SnapshotStore.ensureFactory(c);
        SharedPreferences.Editor e = Prefs.of(c).edit();
        if (titleMode != null) {
            e.putString("title_mode", titleMode.trim());
            GlobalSettings.put(c, "zenhome_title_mode", titleMode.trim());
        }
        if (title != null) {
            e.putString("title", title);
            if (title.length() > 0) {
                GlobalSettings.put(c, "zenhome_title_b64", Base64.encodeToString(title.getBytes(UTF8), Base64.NO_WRAP));
            } else {
                GlobalSettings.delete(c, "zenhome_title_b64");
            }
        }
        if (layout != null) {
            int lay = layout;
            if (lay != 6 && lay != 8) lay = 4;
            e.putString("layout", String.valueOf(lay));
            GlobalSettings.put(c, "zenhome_layout", String.valueOf(lay));
        }
        if (dockCsv != null) {
            String dock = dockCsv.trim();
            boolean auto = "auto".equalsIgnoreCase(dock);
            e.putString("dock", auto ? "" : dock).putBoolean("dock_user_set", !auto);
            GlobalSettings.put(c, "zenhome_dock", auto ? "auto" : dock);
        }
        if (intervalSec != null) {
            int iv = Math.max(10, Math.min(600, intervalSec));
            GlobalSettings.put(c, "zenhome_interval", String.valueOf(iv));
            e.putInt("interval_sec", iv);
        }
        e.apply();
        bumpRev(c);
    }

    /** Resets the home screen to factory values (MQTT and the PIN are untouched). */
    public static void resetDefaults(Context c, boolean clearWalls) {
        if (clearWalls) WallStore.clear(c);
        apply(c, "device", "", 4, "auto", 60);
    }
}
