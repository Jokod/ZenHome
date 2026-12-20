package tv.zenhome.config;

import android.content.Context;
import android.os.Build;

/** App constants and identity information. */
public final class AppInfo {

    public static final String ACTION_RELOAD = "tv.zenhome.RELOAD";
    public static final int PORT = 8080;

    private AppInfo() {}

    /** Displayed version like "2.7 (16)": the manifest's versionName and versionCode. Empty if unreadable. */
    public static String version(Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) {
            return "";
        }
    }

    /** TV name chosen in Android settings, else the model. */
    public static String deviceName(Context c) {
        String n = GlobalSettings.get(c, "device_name");
        if (n == null || n.trim().isEmpty() || "null".equals(n)) n = Build.MODEL;
        return n.trim();
    }
}
