package tv.zenhome.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

import tv.zenhome.actions.AppLauncher;
import tv.zenhome.config.AppInfo;
import tv.zenhome.config.GlobalSettings;
import tv.zenhome.config.Prefs;

/**
 * Dock state: chosen apps, layout, title. Read from the preferences; settings pushed by the kit
 * (Settings.Global, tracked by zenhome_rev) replace them when they are newer.
 */
public final class DockModel {

    /** Known streaming apps, in priority order for the automatic dock. */
    public static final String[] KNOWN_DOCK = {
            "com.netflix.ninja", "com.google.android.youtube.tv", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "com.canal.android.canal", "com.wbd.stream",
            "com.apple.atve.androidtv.appletv", "com.spotify.tv.android", "com.plexapp.android",
            "fr.francetv.pluzz", "fr.tf1.mytf1", "fr.m6.m6replay", "tv.arte.plus7", "tv.molotov.app",
            "com.cbs.ott", "com.dazn", "tv.twitch.android.app", "org.xbmc.kodi", "com.google.android.youtube.tvkids",
    };

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final Context ctx;
    private final SharedPreferences prefs;
    public final List<String> pkgs = new ArrayList<>();
    public int layout = 4;               // 4, 6 or 8 apps
    public String titleMode = "device";  // device | none | custom
    public String titleText = "";
    public int moveIndex = -1;           // >= 0: app being moved

    public DockModel(Context ctx) {
        this.ctx = ctx;
        this.prefs = Prefs.of(ctx);
    }

    public SharedPreferences prefs() { return prefs; }

    public boolean isMoving() { return moveIndex >= 0; }

    /** True if the kit or the web panel published a newer configuration than the one read. */
    public boolean kitChanged() {
        String rev = GlobalSettings.get(ctx, "zenhome_rev");
        return rev != null && !rev.equals(prefs.getString("rev", null));
    }

    private void syncFromKit() {
        if (!kitChanged()) return;
        SharedPreferences.Editor e = prefs.edit().putString("rev", GlobalSettings.get(ctx, "zenhome_rev"));
        String mode = GlobalSettings.get(ctx, "zenhome_title_mode");
        if (mode != null) e.putString("title_mode", mode.trim());
        String b64 = GlobalSettings.get(ctx, "zenhome_title_b64");
        if (b64 != null && b64.trim().length() > 0) {
            try {
                e.putString("title", new String(Base64.decode(b64.trim(), Base64.DEFAULT), UTF8).trim());
            } catch (IllegalArgumentException ignored) {
                // unreadable base64: keep the previous title
            }
        }
        String lay = GlobalSettings.get(ctx, "zenhome_layout");
        if (lay != null) e.putString("layout", lay.trim());
        String d = GlobalSettings.get(ctx, "zenhome_dock");
        if (d != null) {
            // "auto": the kit asks for automatic app selection
            boolean auto = "auto".equalsIgnoreCase(d.trim());
            e.putString("dock", auto ? "" : d.trim()).putBoolean("dock_user_set", !auto);
        }
        e.apply();
    }

    /** Reads the configuration (kit, then preferences) and rebuilds the app list. */
    public void load() {
        syncFromKit();
        titleMode = prefs.getString("title_mode", "device");
        titleText = prefs.getString("title", "");
        try {
            layout = Integer.parseInt(prefs.getString("layout", "4"));
        } catch (NumberFormatException ex) {
            layout = 4;
        }
        if (layout != 6 && layout != 8) layout = 4;
        pkgs.clear();
        String csv = prefs.getString("dock", "");
        for (String p : csv.split("[,;\\s]+")) {
            if (p.length() > 0 && AppLauncher.isUsable(ctx, p) && !pkgs.contains(p)) pkgs.add(p);
        }
        if (pkgs.isEmpty() && !prefs.getBoolean("dock_user_set", false)) fillFromKnown();
        shrinkToLayout();
    }

    /** Like load(), but a missing or corrupt configuration yields the defaults instead of an exception. */
    public void loadOrDefaults() {
        try {
            load();
        } catch (RuntimeException e) {
            Log.w("ZenHome", "loadConfig failed, using defaults", e);
            titleMode = "device";
            titleText = "";
            layout = 4;
            pkgs.clear();
        }
    }

    private void fillFromKnown() {
        for (String p : KNOWN_DOCK) {
            if (pkgs.size() >= layout) break;
            if (!pkgs.contains(p) && AppLauncher.isUsable(ctx, p)) pkgs.add(p);
        }
    }

    private void shrinkToLayout() {
        while (pkgs.size() > layout) pkgs.remove(pkgs.size() - 1);
    }

    public void save() {
        prefs.edit()
                .putString("dock", TextUtils.join(",", pkgs))
                .putBoolean("dock_user_set", true)
                .putString("layout", String.valueOf(layout))
                .putString("title_mode", titleMode)
                .putString("title", titleText)
                .apply();
    }

    /** Changes the layout: drops extra apps, completes the automatic dock, saves. */
    public void setLayout(int n) {
        layout = n;
        shrinkToLayout();
        if (pkgs.size() < layout && !prefs.getBoolean("dock_user_set", false)) fillFromKnown();
        save();
    }

    /** Title text: the chosen title, nothing, or the TV's name. */
    public String title() {
        if ("custom".equals(titleMode)) return titleText;
        return "none".equals(titleMode) ? "" : AppInfo.deviceName(ctx);
    }
}
