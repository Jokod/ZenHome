package tv.zenhome.actions;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.provider.Settings;

import org.junit.Test;
import org.robolectric.Shadows;

public class AppLauncherTest extends ActionsTestBase {

    private Intent started() { return Shadows.shadowOf(app).getNextStartedActivity(); }

    private void assertRefused(Runnable r, String message) {
        try {
            r.run();
            fail("exception expected: " + message);
        } catch (IllegalArgumentException e) {
            assertEquals(message, e.getMessage());
        }
    }

    @Test
    public void launchIntentPrefersLeanbackThenFallsBackToTheNormalLauncher() {
        assertNull(AppLauncher.launchIntent(app, "com.absent.app"));
        installLaunchable("com.tv.app");
        assertTrue(sameComponent(AppLauncher.launchIntent(app, "com.tv.app"), "com.tv.app", "com.tv.app.Main"));
        install("com.phone.app", true, "1");
        Intent phone = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("com.phone.app");
        pm().addResolveInfoForIntent(phone, activity("com.phone.app", "x"));
        assertNotNull(AppLauncher.launchIntent(app, "com.phone.app"));
    }

    @Test
    public void usableMeansInstalledEnabledAndLaunchable() {
        assertFalse(AppLauncher.isUsable(app, "com.absent.app"));
        installLaunchable("com.ok.app");
        assertTrue(AppLauncher.isUsable(app, "com.ok.app"));
        install("com.nolaunch.app", true, "1");
        assertFalse(AppLauncher.isUsable(app, "com.nolaunch.app"));
        installLaunchable("com.off.app");
        install("com.off.app", false, "1");
        assertFalse(AppLauncher.isUsable(app, "com.off.app"));
    }

    @Test
    public void launchStartsTheAppInANewTask() {
        installLaunchable("com.tv.app");
        AppLauncher.launch(app, " com.tv.app ");
        Intent i = started();
        assertTrue(sameComponent(i, "com.tv.app", "com.tv.app.Main"));
        assertTrue((i.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void launchRefusesBadOrUnknownOrUnopenableApps() {
        assertRefused(new Runnable() { public void run() { AppLauncher.launch(app, "not a package"); } }, "invalid package");
        assertRefused(new Runnable() { public void run() { AppLauncher.launch(app, "com.absent.app"); } },
                "app not found: com.absent.app");
        installLaunchable("com.tv.app");
        final android.content.Context failing = failingStarts(app, new ActivityNotFoundException());
        assertRefused(new Runnable() { public void run() { AppLauncher.launch(failing, "com.tv.app"); } },
                "cannot open: com.tv.app");
    }

    @Test
    public void openStoreShowsTheAppPageOrTheStoreHome() {
        AppLauncher.openStore(app, " com.netflix.ninja ");
        Intent page = started();
        assertEquals(Intent.ACTION_VIEW, page.getAction());
        assertEquals("market://details?id=com.netflix.ninja", page.getDataString());
        assertEquals(AppLauncher.PLAY_STORE, page.getPackage());
        assertTrue((page.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        installLaunchable(AppLauncher.PLAY_STORE);
        AppLauncher.openStore(app, null);
        assertTrue(sameComponent(started(), AppLauncher.PLAY_STORE, AppLauncher.PLAY_STORE + ".Main"));
        AppLauncher.openStore(app, "");
        assertTrue(sameComponent(started(), AppLauncher.PLAY_STORE, AppLauncher.PLAY_STORE + ".Main"));
    }

    @Test
    public void openStoreExplainsWhatIsMissing() {
        assertRefused(new Runnable() { public void run() { AppLauncher.openStore(app, "bad package"); } }, "invalid package");
        assertRefused(new Runnable() { public void run() { AppLauncher.openStore(app, null); } },
                "Play Store not found on this TV");
        final android.content.Context failing = failingStarts(app, new ActivityNotFoundException());
        assertRefused(new Runnable() { public void run() { AppLauncher.openStore(failing, "com.a.b"); } },
                "Play Store not found on this TV");
    }

    @Test
    public void protectedAppsAreTheKitListOwnAppAndSystemApps() {
        assertTrue(AppLauncher.isProtected(app, AppLauncher.PLAY_STORE));
        assertTrue(AppLauncher.isProtected(app, app.getPackageName()));
        assertFalse(AppLauncher.isProtected(app, "com.absent.app"));
        install("com.user.app", true, "1");
        assertFalse(AppLauncher.isProtected(app, "com.user.app"));
        android.content.pm.PackageInfo vendor = install("com.vendor.tv", true, "1");
        vendor.applicationInfo.flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM;
        pm().installPackage(vendor);
        assertTrue(AppLauncher.isProtected(app, "com.vendor.tv"));
        android.content.pm.PackageInfo updated = install("com.updated.tv", true, "1");
        updated.applicationInfo.flags = android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
        pm().installPackage(updated);
        assertTrue(AppLauncher.isProtected(app, "com.updated.tv"));
    }

    @Test
    public void uninstallAsksAndroidToDeleteAnOrdinaryApp() {
        install("com.user.app", true, "1");
        AppLauncher.uninstall(app, " com.user.app ");
        Intent i = started();
        assertEquals(Intent.ACTION_DELETE, i.getAction());
        assertEquals("package:com.user.app", i.getDataString());
        assertTrue((i.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void uninstallRefusesBadSensitiveUnknownOrUnopenableApps() {
        assertRefused(new Runnable() { public void run() { AppLauncher.uninstall(app, "not a package"); } }, "invalid package");
        assertRefused(new Runnable() { public void run() { AppLauncher.uninstall(app, AppLauncher.PLAY_STORE); } },
                "protected app: com.android.vending");
        assertRefused(new Runnable() { public void run() { AppLauncher.uninstall(app, "com.absent.app"); } },
                "app not found: com.absent.app");
        install("com.user.app", true, "1");
        final android.content.Context failing = failingStarts(app, new ActivityNotFoundException());
        assertRefused(new Runnable() { public void run() { AppLauncher.uninstall(failing, "com.user.app"); } },
                "cannot uninstall: com.user.app");
    }

    @Test
    public void systemScreens() {
        AppLauncher.openSettings(app);
        Intent settings = started();
        assertEquals(Settings.ACTION_SETTINGS, settings.getAction());
        assertTrue((settings.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        AppLauncher.openAccessibilitySettings(app);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, started().getAction());
    }

    @Test
    public void openInputsPrefersTheSystemMenu() {
        pm().addResolveInfoForIntent(new Intent("com.android.tv.action.VIEW_INPUTS"), activity("com.android.tv", "x"));
        AppLauncher.openInputs(app);
        assertEquals("com.android.tv.action.VIEW_INPUTS", started().getAction());
    }

    @Test
    public void openInputsFallsBackToABrandAppOrFails() {
        assertRefused(new Runnable() { public void run() { AppLauncher.openInputs(app); } }, "no inputs menu found");
        installLaunchable("com.hisense.tv");
        AppLauncher.openInputs(app);
        assertTrue(sameComponent(started(), "com.hisense.tv", "com.hisense.tv.Main"));
    }

    @Test
    public void findInputSkipsMissingDisabledAndNotLaunchableApps() {
        assertNull(AppLauncher.findInput(app));
        install("com.mediatek.wwtv.tvcenter", false, "1");                 // disabled
        install("org.droidtv.playtv", true, "1");                          // installed but without a launch intent
        assertNull(AppLauncher.findInput(app));
        installLaunchable("com.sony.dtv.tvx");
        assertEquals("com.sony.dtv.tvx", AppLauncher.findInput(app)[0]);
        install("com.tcl.tv", true, "1");                                  // known activity: enough without a launch intent
        assertArrayEquals(new String[] {"com.tcl.tv", "com.tcl.tv.TVActivity"}, AppLauncher.findInput(app));
    }

    @Test
    public void openInputUsesTheKnownActivityThenTheNormalLaunch() {
        AppLauncher.openInput(app, new String[] {"com.tcl.tv", "com.tcl.tv.TVActivity"});
        assertTrue(sameComponent(started(), "com.tcl.tv", "com.tcl.tv.TVActivity"));

        installLaunchable("com.hisense.tv");
        AppLauncher.openInput(app, new String[] {"com.hisense.tv", null});
        assertTrue(sameComponent(started(), "com.hisense.tv", "com.hisense.tv.Main"));

        // activity refused: back to the app's normal launch
        installLaunchable("com.tcl.tv");
        final int[] calls = {0};
        android.content.Context firstFails = new android.content.ContextWrapper(app) {
            @Override public void startActivity(Intent intent) {
                if (calls[0]++ == 0) throw new SecurityException("refused");
                app.startActivity(intent);
            }
        };
        AppLauncher.openInput(firstFails, new String[] {"com.tcl.tv", "com.tcl.tv.TVActivity"});
        assertEquals(2, calls[0]);
        assertTrue(sameComponent(started(), "com.tcl.tv", "com.tcl.tv.Main"));
    }
}
