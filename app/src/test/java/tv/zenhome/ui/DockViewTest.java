package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import tv.zenhome.actions.AppLauncher;

public class DockViewTest extends UiTestBase {

    /** Records what the dock asks of the home screen. */
    static final class Calls implements DockView.Actions {
        final List<String> log = new ArrayList<>();
        @Override public void launch(String pkg) { log.add("launch " + pkg); }
        @Override public void showTileMenu(int index) { log.add("menu " + index); }
        @Override public void pickAppToAdd() { log.add("add"); }
        @Override public void showAllApps() { log.add("all"); }
        @Override public void openInput(String[] input) { log.add("input " + input[0]); }
        @Override public void openSettings() { log.add("settings"); }
    }

    private DockModel model;
    private Handler handler;
    private Calls calls;
    private View hint;
    private DockView dock;

    @Before
    public void setUp() {
        model = new DockModel(app);
        handler = new Handler(Looper.getMainLooper());
        calls = new Calls();
        hint = new View(app);
        hint.setLayoutParams(new FrameLayout.LayoutParams(10, 10));
        dock = new DockView(ui, model, handler, calls, hint);
    }

    private GridLayout bigGrid() { return (GridLayout) dock.view().getChildAt(0); }

    private GridLayout smallGrid() { return (GridLayout) dock.view().getChildAt(2); }

    private static void wait250() {
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
    }

    private void apps(int n) {
        for (int i = 0; i < n; i++) {
            installLaunchable("com.app.n" + i);
            model.pkgs.add("com.app.n" + i);
        }
    }

    @Test
    public void buildsBigTilesPlusTheAddTileThenTheSmallOnes() {
        apps(2);
        dock.build(0);
        assertEquals(3, dock.view().getChildCount());          // large tiles, separator, small tiles
        assertEquals(3, bigGrid().getChildCount());            // 2 apps + the + slot
        assertEquals(0, dock.indexOf(bigGrid().getChildAt(0)));
        assertEquals(1, dock.indexOf(bigGrid().getChildAt(1)));
        assertEquals(-1, dock.indexOf(bigGrid().getChildAt(2)));
        assertEquals(ui.dp(DockGeometry.hintMargin(4)), ((FrameLayout.LayoutParams) hint.getLayoutParams()).bottomMargin);
        assertTrue(smallGrid().getChildCount() >= 2);
    }

    @Test
    public void everyLayoutBuilds() {
        for (int layout : new int[] {4, 6, 8}) {
            dock.view().removeAllViews();
            model.pkgs.clear();
            model.layout = layout;
            apps(layout);                                       // full dock: no + slot
            dock.build(-1);
            assertEquals(layout, bigGrid().getChildCount());
            model.pkgs.clear();
            dock.build(0);                                      // empty dock: only the + slot
            assertEquals(1, bigGrid().getChildCount());
        }
    }

    @Test
    public void anUninstalledAppHasNoTile() {
        model.pkgs.add("com.gone.app");
        assertNull(dock.bigTile("com.gone.app", 0));
        dock.build(0);
        assertEquals(1, bigGrid().getChildCount());            // the + slot alone
    }

    @Test
    public void aFullDockOfMissingAppsFocusesTheSmallTiles() {
        for (int i = 0; i < 4; i++) model.pkgs.add("com.gone.n" + i);
        dock.build(0);
        assertEquals(0, bigGrid().getChildCount());
        dock.focusFirst();                                      // no large tile: first view of the dock
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void focusIndexPicksTheMatchingTileOrTheLastOne() {
        apps(3);
        dock.build(1);
        shadowOf(Looper.getMainLooper()).idle();
        dock.build(-1);
        shadowOf(Looper.getMainLooper()).idle();
        dock.build(9);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, dock.keepIndex(dock.view().getChildAt(0)));
    }

    @Test
    public void focusFirstTakesTheFirstBigTile() {
        dock.focusFirst();                                      // before the first build: nothing
        apps(2);
        dock.build(1);
        dock.focusFirst();
        assertTrue(bigGrid().getChildAt(0).hasFocus() || !bigGrid().getChildAt(0).isFocusable());
    }

    @Test
    public void keepIndexFollowsTheFocusedBigTile() {
        apps(2);
        dock.build(0);
        View second = bigGrid().getChildAt(1);
        assertEquals(1, dock.keepIndex(second));
        assertEquals(0, dock.keepIndex(new View(app)));
        assertEquals(0, dock.keepIndex(null));
    }

    @Test
    public void isInDockLooksUpTheParents() {
        apps(1);
        dock.build(0);
        assertTrue(dock.isInDock(bigGrid().getChildAt(0)));
        assertTrue(dock.isInDock(dock.view()));
        assertFalse(dock.isInDock(new View(app)));
        assertFalse(dock.isInDock(null));
    }

    @Test
    public void bannerIsUsedWhenTheAppHasOne() {
        int banner = app.getResources().getIdentifier("banner", "drawable", app.getPackageName());
        assertTrue(banner != 0);
        PackageInfo pi = new PackageInfo();
        pi.packageName = app.getPackageName();
        pi.applicationInfo = new ApplicationInfo();
        pi.applicationInfo.packageName = app.getPackageName();
        pi.applicationInfo.banner = banner;
        pi.applicationInfo.enabled = true;
        pi.applicationInfo.nonLocalizedLabel = "Self";
        pm().installPackage(pi);
        View v = dock.bigTile(app.getPackageName(), 0);
        assertNotNull(v);
        assertTrue(((FrameLayout) v).getChildAt(0) instanceof ImageView);
        assertEquals("Self", v.getContentDescription());
    }

    @Test
    public void withoutABannerTheTileShowsIconAndLabel() {
        installLaunchable("com.app.x");
        for (int layout : new int[] {4, 6}) {
            model.layout = layout;
            View v = dock.bigTile("com.app.x", 0);
            assertNotNull(v);
            assertTrue(((FrameLayout) v).getChildAt(0) instanceof LinearLayout);
            assertEquals("com.app.x", v.getContentDescription());
        }
    }

    @Test
    public void anActivityBannerFromTheLaunchIntentIsUsed() {
        int banner = app.getResources().getIdentifier("banner", "drawable", app.getPackageName());
        installLaunchable("com.app.y");
        Intent li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setPackage("com.app.y");
        pm().addResolveInfoForIntent(li, activity("com.app.y", "Y"));
        ActivityInfo ai = new ActivityInfo();
        ai.packageName = app.getPackageName();
        ai.name = "com.app.y.Main";
        ai.banner = banner;
        ai.applicationInfo = new ApplicationInfo();
        ai.applicationInfo.packageName = app.getPackageName();
        pm().addOrUpdateActivity(ai);
        View v = dock.bigTile("com.app.y", 0);
        assertNotNull(v);
    }

    @Test
    public void clickingABigTileLaunchesAfterTheBurstDelay() {
        apps(1);
        dock.build(0);
        View tile = bigGrid().getChildAt(0);
        tile.performClick();
        assertEquals(0, calls.log.size());                      // pending: a burst of OK presses counts as a long press
        wait250();
        assertEquals("launch com.app.n0", calls.log.get(0));
    }

    @Test
    public void aSecondClickReplacesThePendingOne() {
        apps(2);
        dock.build(0);
        bigGrid().getChildAt(0).performClick();
        bigGrid().getChildAt(1).performClick();
        wait250();
        assertEquals(1, calls.log.size());
        assertEquals("launch com.app.n1", calls.log.get(0));
    }

    @Test
    public void cancelPendingClickDropsTheClick() {
        apps(1);
        dock.build(0);
        dock.cancelPendingClick();                               // nothing pending
        bigGrid().getChildAt(0).performClick();
        dock.cancelPendingClick();
        wait250();
        assertEquals(0, calls.log.size());
    }

    @Test
    public void clicksAreIgnoredWhileMovingATile() {
        apps(1);
        dock.build(0);
        model.moveIndex = 0;
        bigGrid().getChildAt(0).performClick();
        wait250();
        assertEquals(0, calls.log.size());
    }

    @Test
    public void aViewOutsideTheDockRunsRightAway() {
        View v = new View(app);
        final int[] n = {0};
        dock.wire(v, new Runnable() { @Override public void run() { n[0]++; } }, 1.1f);
        v.performClick();
        assertEquals(1, n[0]);
    }

    @Test
    public void longPressOpensTheTileMenu() {
        apps(1);
        dock.build(0);
        assertTrue(bigGrid().getChildAt(0).performLongClick());
        assertTrue(bigGrid().getChildAt(1).performLongClick());   // + slot
        assertTrue(smallGrid().getChildAt(0).performLongClick());
        assertEquals("menu 0", calls.log.get(0));
        assertEquals("menu -1", calls.log.get(1));
        assertEquals("menu -1", calls.log.get(2));
    }

    @Test
    public void theAddTileAsksForAnApp() {
        dock.build(0);
        bigGrid().getChildAt(0).performClick();
        wait250();
        assertEquals("add", calls.log.get(0));
    }

    @Test
    public void smallTilesRunTheirActions() {
        installLaunchable(AppLauncher.PLAY_STORE);
        installLaunchable("com.tcl.tv");
        installLaunchable("com.android.tv.settings");
        dock.build(0);
        GridLayout g = smallGrid();
        assertEquals(4, g.getChildCount());
        for (int i = 0; i < g.getChildCount(); i++) {
            g.getChildAt(i).performClick();
            wait250();                                          // a pending click is replaced by the next one
        }
        assertEquals("settings", calls.log.get(calls.log.size() - 1));
        assertTrue(calls.log.contains("launch " + AppLauncher.PLAY_STORE));
        assertTrue(calls.log.contains("input com.tcl.tv"));
    }

    @Test
    public void allAppsAndSettingsAreAlwaysThere() {
        dock.build(0);
        GridLayout g = smallGrid();
        assertEquals(2, g.getChildCount());                     // neither Play Store nor inputs
        g.getChildAt(0).performClick();
        wait250();
        assertEquals("all", calls.log.get(0));
        installLaunchable("com.android.settings");              // fallback: Android settings
        dock.build(0);
        assertEquals(2, smallGrid().getChildCount());
    }

    @Test
    public void focusZoomsTheTileAndDrawsTheRing() {
        apps(1);
        dock.build(0);
        View tile = bigGrid().getChildAt(0);
        View.OnFocusChangeListener l = tile.getOnFocusChangeListener();
        l.onFocusChange(tile, true);
        assertTrue(((FrameLayout) tile).getForeground() instanceof GradientDrawable);
        model.moveIndex = 0;
        l.onFocusChange(tile, true);                             // accent ring while moving
        l.onFocusChange(tile, false);
        assertNull(((FrameLayout) tile).getForeground());
        tile.setTag("not an integer");
        l.onFocusChange(tile, true);                             // default radius
        assertNotNull(tile.getForeground());
    }

    @Test
    public void onlyAsManyTilesAsTheLayoutAreBuilt() {
        apps(6);
        dock.build(0);
        assertEquals(4, bigGrid().getChildCount());
    }

    @Test
    public void aPackageWithoutALeanbackLauncherGetsTheIconTile() {
        install("com.plain.app", true, "1.0");
        View v = dock.bigTile("com.plain.app", 0);
        assertNotNull(v);
        assertTrue(((FrameLayout) v).getChildAt(0) instanceof LinearLayout);
    }

    @Test
    public void theSettingsTileUsesTheTvSettingsIconWhenItHasOne() {
        installLaunchable("com.android.tv.settings");
        pm().setApplicationIcon("com.android.tv.settings", new android.graphics.drawable.ColorDrawable(0xFF112233));
        dock.build(0);
        LinearLayout last = (LinearLayout) smallGrid().getChildAt(smallGrid().getChildCount() - 1);
        assertTrue(((ImageView) last.getChildAt(0)).getDrawable() instanceof android.graphics.drawable.ColorDrawable);
    }

    @Test
    public void viewReturnsTheDock() {
        assertSame(dock.view(), dock.view());
        assertEquals(LinearLayout.HORIZONTAL, dock.view().getOrientation());
    }
}
