package tv.zenhome.actions;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

import tv.zenhome.config.Validators;

/** Launches apps and system screens: the web panel, MQTT and the home screen all go through here. */
public final class AppLauncher {

    public static final String PLAY_STORE = "com.android.vending";
    private static final String NO_STORE = "Play Store not found on this TV";

    /** Brand-specific "TV inputs / channels" apps: {package, activity or null}. */
    static final String[][] KNOWN_INPUTS = {
            {"com.tcl.tv", "com.tcl.tv.TVActivity"},
            {"com.mediatek.wwtv.tvcenter", null},
            {"org.droidtv.playtv", null},
            {"com.sony.dtv.tvx", null},
            {"com.mitv.tvplayer", null},
            {"com.mitv.livetv", null},
            {"com.hisense.tv", null},
            {"com.google.android.tv", null},
            {"com.android.tv", null},
    };

    /** Apps never removed from the panel (same list as the toolkit: system, Google, launcher). */
    static final String[] PROTECTED = {
            "android", "com.android.systemui", "com.android.settings", "com.android.tv.settings",
            PLAY_STORE, "com.google.android.gms", "com.google.android.gsf", "com.android.providers.settings",
            "com.android.providers.tv", "com.google.android.webview", "com.android.webview",
            "com.android.bluetooth", "com.android.phone", "com.android.shell", "com.android.packageinstaller",
            "com.google.android.packageinstaller", "com.android.inputdevices", "com.android.externalstorage",
            "com.android.providers.media", "com.android.providers.downloads",
            "com.google.android.inputmethod.latin",
    };

    private AppLauncher() {}

    /** True for a sensitive app: the list above, Zen Home itself or any system app. */
    public static boolean isProtected(Context c, String pkg) {
        if (pkg.equals(c.getPackageName())) return true;
        for (String p : PROTECTED) if (p.equals(pkg)) return true;
        try {
            return (c.getPackageManager().getApplicationInfo(pkg, 0).flags
                    & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Asks Android to remove the app: the TV shows its own confirmation. Refuses sensitive apps. */
    public static void uninstall(Context c, String pkg) {
        if (!Validators.isValidPackageName(pkg)) throw new IllegalArgumentException("invalid package");
        pkg = pkg.trim();
        if (isProtected(c, pkg)) throw new IllegalArgumentException("protected app: " + pkg);
        try {
            c.getPackageManager().getApplicationInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalArgumentException("app not found: " + pkg);
        }
        Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            throw new IllegalArgumentException("cannot uninstall: " + pkg);
        }
    }

    /** Launch intent (Leanback first), or null if the app has none. */
    public static Intent launchIntent(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    private static boolean isEnabled(Context c, String pkg) {
        try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0);
            return ai.enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** True if the app is installed, enabled and launchable. */
    public static boolean isUsable(Context c, String pkg) {
        return isEnabled(c, pkg) && launchIntent(c, pkg) != null;
    }

    public static void launch(Context c, String pkg) {
        if (!Validators.isValidPackageName(pkg)) throw new IllegalArgumentException("invalid package");
        pkg = pkg.trim();
        Intent i = launchIntent(c, pkg);
        if (i == null) throw new IllegalArgumentException("app not found: " + pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            throw new IllegalArgumentException("cannot open: " + pkg);
        }
    }

    /**
     * Opens the TV's Play Store (already signed in to the Google account): the app page if
     * {@code pkg} is given, else the Play Store home. No credentials go through Zen Home:
     * version checks and updates are done by the Play Store itself.
     */
    public static void openStore(Context c, String pkg) {
        Intent i;
        if (pkg != null && pkg.length() > 0) {
            if (!Validators.isValidPackageName(pkg)) throw new IllegalArgumentException("invalid package");
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg.trim()));
            i.setPackage(PLAY_STORE);
        } else {
            i = launchIntent(c, PLAY_STORE);
            if (i == null) throw new IllegalArgumentException(NO_STORE);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            throw new IllegalArgumentException(NO_STORE);
        }
    }

    public static void openAccessibilitySettings(Context c) {
        startNewTask(c, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    public static void openSettings(Context c) {
        startNewTask(c, new Intent(Settings.ACTION_SETTINGS));
    }

    private static void startNewTask(Context c, Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** The system inputs menu if it exists, else the brand's TV app. Throws if nothing can be opened. */
    public static void openInputs(Context c) {
        Intent vi = new Intent("com.android.tv.action.VIEW_INPUTS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (vi.resolveActivity(c.getPackageManager()) != null) {
            c.startActivity(vi);
            return;
        }
        String[] in = findInput(c);
        if (in == null) throw new IllegalArgumentException("no inputs menu found");
        openInput(c, in);
    }

    /** First known inputs app that is installed and usable, or null. */
    public static String[] findInput(Context c) {
        for (String[] in : KNOWN_INPUTS) {
            // a known activity is enough: some inputs apps have no launch intent
            if (isEnabled(c, in[0]) && (in[1] != null || launchIntent(c, in[0]) != null)) return in;
        }
        return null;
    }

    /** Opens the brand's known activity, else launches the app. */
    public static void openInput(Context c, String[] in) {
        if (in[1] != null) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(in[0], in[1]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            } catch (RuntimeException ignored) {
                // activity missing or refused: fall back to the normal launch
            }
        }
        launch(c, in[0]);
    }
}
