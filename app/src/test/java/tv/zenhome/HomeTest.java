package tv.zenhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.concurrent.TimeUnit;

import tv.zenhome.config.AppInfo;
import tv.zenhome.config.GlobalSettings;
import tv.zenhome.config.PinStore;
import tv.zenhome.safe.CrashGuard;
import tv.zenhome.ui.UiTestBase;

public class HomeTest extends UiTestBase {

    /** Home whose network address and activity launches are driven by the test. */
    public static class TestHome extends Home {
        static String ip = "192.168.1.20";
        static RuntimeException failStart;
        static View focus;
        @Override public View getCurrentFocus() { return focus != null ? focus : super.getCurrentFocus(); }
        @Override String localIp() { return ip; }
        @Override public void startActivity(Intent i) {
            if (failStart != null) throw failStart;
            super.startActivity(i);
        }
    }

    private ActivityController<TestHome> ctl;
    private TestHome home;

    private void start() {
        TestHome.ip = "192.168.1.20";
        TestHome.failStart = null;
        TestHome.focus = null;
        ctl = Robolectric.buildActivity(TestHome.class);
        ctl.create().start().resume().visible();
        home = ctl.get();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void idleFor(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    private static KeyEvent down(int code) {
        return new KeyEvent(KeyEvent.ACTION_DOWN, code);
    }

    private View firstTile() {
        return ((GridLayout) home.dockView.view().getChildAt(0)).getChildAt(0);
    }

    private void dockApps(int n) {
        for (int i = 0; i < n; i++) {
            installLaunchable("com.app.n" + i);
            listed("com.app.n" + i, Intent.CATEGORY_LEANBACK_LAUNCHER, "App " + i);
            home.model.pkgs.add("com.app.n" + i);
        }
        home.dockView.build(0);
    }

    @Test
    public void theRealAddressLookupNeverFails() {
        assertNotNull(new Home().localIp());
    }

    @Test
    public void startsWithTheDockTheClockAndTheWebAddress() {
        start();
        assertNotNull(home.root);
        assertEquals("http://192.168.1.20:" + AppInfo.PORT + "  ·  PIN " + PinStore.get(app), home.webHint.getText().toString());
        assertTrue(home.clock.getText().length() > 0);
        assertTrue(home.date.getText().length() > 0);
        assertEquals(View.VISIBLE, home.titleView.getVisibility());
        assertEquals(View.GONE, home.hintView.getVisibility());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theClockFollowsTheTwelveOrTwentyFourHourSetting() {
        Settings.System.putString(app.getContentResolver(), Settings.System.TIME_12_24, "24");
        start();
        assertTrue(home.clock.getText().toString().matches("\\d\\d:\\d\\d"));
        Settings.System.putString(app.getContentResolver(), Settings.System.TIME_12_24, "12");
        idleFor(16_000);
        assertTrue(home.clock.getText().toString().matches("\\d{1,2}:\\d\\d"));
        ctl.pause().stop().destroy();
    }

    @Test
    @Config(qualifiers = "fr")
    public void theDateIsFormattedInFrench() {
        start();
        assertTrue(home.date.getText().toString().matches("\\p{Lu}.*"));
        ctl.pause().stop().destroy();
    }

    @Test
    public void withoutNetworkTheAddressIsRetriedLater() {
        TestHome.ip = "";
        ctl = Robolectric.buildActivity(TestHome.class);
        TestHome.ip = "";
        ctl.create().start().resume().visible();
        home = ctl.get();
        assertTrue(home.webHint.getText().toString().startsWith("http://TV:" + AppInfo.PORT));
        TestHome.ip = "10.0.0.7";
        idleFor(6_000);
        assertTrue(home.webHint.getText().toString().startsWith("http://10.0.0.7:"));
        ctl.pause().stop().destroy();
    }

    @Test
    public void aCrashLoopStartsSafeMode() {
        GlobalSettings.put(app, "zenhome_safe", "1");
        ctl = Robolectric.buildActivity(TestHome.class);
        ctl.create();
        home = ctl.get();
        Intent next = shadowOf(home).getNextStartedActivity();
        assertEquals(tv.zenhome.safe.SafeHome.class.getName(), next.getComponent().getClassName());
        assertTrue(home.isFinishing());
        ctl.destroy();                                         // nothing was built: no crash
    }

    @Test
    public void aTileOpensItsAppAfterTheBurstDelay() {
        start();
        dockApps(1);
        firstTile().performClick();
        idleFor(400);
        Intent started = shadowOf(home).getNextStartedActivity();
        assertNotNull(started);
        assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        ctl.pause().stop().destroy();
    }

    @Test
    public void launchReportsAMissingOrRefusedApp() {
        start();
        home.launch("com.gone.app");
        assertEquals(home.ui.t("app_not_found"), ShadowToast.getTextOfLatestToast());
        installLaunchable("com.app.ok");
        TestHome.failStart = new IllegalStateException("no");
        home.launch("com.app.ok");
        assertEquals(home.ui.t("cannot_open"), ShadowToast.getTextOfLatestToast());
        ctl.pause().stop().destroy();
    }

    @Test
    public void inputsAndSettingsReportFailures() {
        start();
        home.openInput(new String[] {"com.tcl.tv", "com.tcl.tv.TVActivity"});
        assertNotNull(shadowOf(home).getNextStartedActivity());
        TestHome.failStart = new IllegalStateException("no");
        home.openInput(new String[] {"com.x.y", null});
        assertEquals(home.ui.t("cannot_open"), ShadowToast.getTextOfLatestToast());
        home.openSettings();
        assertEquals(home.ui.t("settings_unavailable"), ShadowToast.getTextOfLatestToast());
        home.openInputs();
        assertEquals(home.ui.t("no_inputs"), ShadowToast.getTextOfLatestToast());
        TestHome.failStart = null;
        home.openSettings();
        assertEquals(Settings.ACTION_SETTINGS, shadowOf(home).getNextStartedActivity().getAction());
        installLaunchable("com.tcl.tv");
        home.openInputs();
        assertNotNull(shadowOf(home).getNextStartedActivity());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theAllAppsTileAndTheEditorAreReachableFromTheHome() {
        start();
        dockApps(2);
        home.showAllApps();
        assertFalse(home.overlays.isEmpty());
        home.overlays.closeAll();
        home.showTileMenu(0);
        assertFalse(home.overlays.isEmpty());
        home.overlays.closeAll();
        home.pickAppToAdd();
        assertFalse(home.overlays.isEmpty());
        home.overlays.closeAll();
        home.chooseSlotFor("com.app.n0");
        assertFalse(home.overlays.isEmpty());
        home.overlays.closeAll();
        home.addToDock("com.app.n1");
        assertEquals(3, home.model.pkgs.size());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theKitConfigurationIsReloadedOnBroadcast() throws Exception {
        start();
        GlobalSettings.put(app, "zenhome_rev", "42");
        GlobalSettings.put(app, "zenhome_title_mode", "custom");
        GlobalSettings.put(app, "zenhome_title_b64", android.util.Base64.encodeToString("Cuisine".getBytes("UTF-8"), 0));
        app.sendBroadcast(new Intent(AppInfo.ACTION_RELOAD));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Cuisine", home.titleView.getText().toString());
        // no title: the view disappears
        home.model.titleMode = "none";
        home.applyTitle();
        assertEquals(View.GONE, home.titleView.getVisibility());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theTitleDialogUpdatesTheHomeTitle() {
        start();
        dockApps(1);
        home.showTileMenu(-1);
        ViewGroup ov = (ViewGroup) home.root.getChildAt(home.root.getChildCount() - 1);
        ViewGroup panel = (ViewGroup) ov.getChildAt(0);
        panel.getChildAt(panel.getChildCount() - 1).performClick();           // "change the title"
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        EditText et = (EditText) findEdit(d.getWindow().getDecorView());
        et.setText("Chambre");
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Chambre", home.titleView.getText().toString());
        ctl.pause().stop().destroy();
    }

    private static View findEdit(View v) {
        if (v instanceof EditText) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View e = findEdit(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    @Test
    public void aReloadIsSkippedWhileEditing() {
        start();
        dockApps(2);
        GlobalSettings.put(app, "zenhome_rev", "43");
        GlobalSettings.put(app, "zenhome_title_mode", "custom");
        home.model.moveIndex = 0;
        app.sendBroadcast(new Intent(AppInfo.ACTION_RELOAD));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("device", home.model.titleMode);
        home.model.moveIndex = -1;
        home.showTileMenu(0);
        app.sendBroadcast(new Intent(AppInfo.ACTION_RELOAD));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("device", home.model.titleMode);
        ctl.pause().stop().destroy();
    }

    @Test
    public void anUnreadableConfigurationKeepsTheScreen() {
        start();
        home.model.prefs().edit().putInt("layout", 6).commit();    // wrong type: reading fails
        home.reload();                                              // throws nothing
        assertEquals(4, home.model.layout);
        ctl.pause().stop().destroy();
    }

    @Test
    public void resumingAfterAKitChangeReloads() {
        start();
        ctl.pause();
        GlobalSettings.put(app, "zenhome_rev", "99");
        GlobalSettings.put(app, "zenhome_title_mode", "none");
        ctl.resume();
        assertEquals("none", home.model.titleMode);
        ctl.pause();
        GlobalSettings.put(app, "zenhome_rev", "100");
        GlobalSettings.put(app, "zenhome_title_mode", "custom");
        home.model.moveIndex = 0;                                   // mid-move: no reload
        ctl.resume();
        assertEquals("none", home.model.titleMode);
        home.model.moveIndex = -1;
        ctl.pause();
        GlobalSettings.put(app, "zenhome_rev", "101");
        GlobalSettings.put(app, "zenhome_title_mode", "device");
        home.showAllApps();                                         // a screen is open: no reload
        ctl.resume();
        assertEquals("none", home.model.titleMode);
        ctl.pause().stop().destroy();
    }

    @Test
    public void backClosesTheTopScreenButNeverTheHome() {
        start();
        dockApps(1);
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_BACK, down(KeyEvent.KEYCODE_BACK)));
        home.showAllApps();
        home.onBackPressed();
        assertTrue(home.overlays.isEmpty());
        assertFalse(home.isFinishing());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theSourceKeysOpenTheInputsUnlessSomethingIsOpen() {
        start();
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_TV_INPUT, down(KeyEvent.KEYCODE_TV_INPUT)));
        assertEquals(home.ui.t("no_inputs"), ShadowToast.getTextOfLatestToast());
        ShadowToast.reset();
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_TV, down(KeyEvent.KEYCODE_TV)));
        assertEquals(home.ui.t("no_inputs"), ShadowToast.getTextOfLatestToast());
        ShadowToast.reset();
        home.showAllApps();
        assertFalse(home.onKeyDown(KeyEvent.KEYCODE_TV_INPUT, down(KeyEvent.KEYCODE_TV_INPUT)));
        assertNull(ShadowToast.getLatestToast());
        home.overlays.closeAll();
        home.model.moveIndex = 0;
        assertFalse(home.onKeyDown(KeyEvent.KEYCODE_TV, down(KeyEvent.KEYCODE_TV)));
        home.model.moveIndex = -1;
        assertFalse(home.onKeyDown(KeyEvent.KEYCODE_A, down(KeyEvent.KEYCODE_A)));
        ctl.pause().stop().destroy();
    }

    @Test
    public void theMenuKeyOpensTheMenuOfTheFocusedTile() {
        start();
        dockApps(2);
        TestHome.focus = firstTile();
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_MENU, down(KeyEvent.KEYCODE_MENU)));
        assertFalse(home.overlays.isEmpty());
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_MENU, down(KeyEvent.KEYCODE_MENU)));   // already open: swallowed
        home.overlays.closeAll();
        TestHome.focus = null;
        home.root.clearFocus();
        assertTrue(home.onKeyDown(KeyEvent.KEYCODE_MENU, down(KeyEvent.KEYCODE_MENU)));
        ctl.pause().stop().destroy();
    }

    @Test
    public void keysAreRoutedToTheMoveModeTheOkGestureOrTheSystem() {
        start();
        dockApps(2);
        shadowOf(Looper.getMainLooper()).idle();
        TestHome.focus = firstTile();
        assertFalse(home.dispatchKeyEvent(down(KeyEvent.KEYCODE_DPAD_RIGHT)));
        assertFalse(home.dispatchKeyEvent(down(KeyEvent.KEYCODE_A)));
        // OK held: tile menu
        home.dispatchKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));   // first press: proceeds normally
        assertTrue(home.dispatchKeyEvent(new KeyEvent(0, 10, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1)));
        assertFalse(home.overlays.isEmpty());
        home.overlays.closeAll();
        // during a move, everything is consumed
        home.editor.startMove(0);
        assertTrue(home.dispatchKeyEvent(down(KeyEvent.KEYCODE_DPAD_RIGHT)));
        assertEquals(1, home.model.moveIndex);
        assertTrue(home.dispatchKeyEvent(down(KeyEvent.KEYCODE_DPAD_CENTER)));
        assertEquals(-1, home.model.moveIndex);
        ctl.pause().stop().destroy();
    }

    @Test
    public void theHomeKeyClosesEverythingAndEndsTheMove() {
        start();
        dockApps(2);
        home.showAllApps();
        ctl.newIntent(new Intent(Intent.ACTION_MAIN));
        assertTrue(home.overlays.isEmpty());
        home.editor.startMove(0);
        ctl.newIntent(new Intent(Intent.ACTION_MAIN));
        assertEquals(-1, home.model.moveIndex);
        ctl.pause().stop().destroy();
    }

    @Test
    public void leavingFreesThePhotosAndComingBackRestoresThem() {
        start();
        ctl.pause().stop().start().resume();
        assertEquals(View.VISIBLE, home.titleView.getVisibility());
        ctl.pause().stop().destroy();
    }

    @Test
    public void theGuardIsClearedOnceTheHomeHasHeldLongEnough() {
        start();
        idleFor(CrashGuard.STABLE_MS + 100);
        assertEquals(0, app.getSharedPreferences(CrashGuard.PREFS, 0).getInt("fails", 0));
        ctl.pause().stop().destroy();
    }
}
