package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AppGridTest extends UiTestBase {

    static final class Host implements AppGrid.Host {
        final List<String> log = new ArrayList<>();
        @Override public void launch(String pkg) { log.add("launch " + pkg); }
        @Override public void addToDock(String pkg) { log.add("add " + pkg); }
        @Override public void chooseSlotFor(String pkg) { log.add("slot " + pkg); }
    }

    private DockModel model;
    private FrameLayout root;
    private Overlays overlays;
    private AppGrid grid;
    private Host host;
    private int dockFocused;

    @Before
    public void setUp() {
        model = new DockModel(app);
        root = new FrameLayout(app);
        host = new Host();
        View hint = new View(app);
        hint.setLayoutParams(new FrameLayout.LayoutParams(1, 1));
        DockView dock = new DockView(ui, model, new Handler(Looper.getMainLooper()), new DockViewTest.Calls(), hint);
        overlays = new Overlays(ui, root, new Runnable() {
            @Override public void run() { dockFocused++; }
        });
        grid = new AppGrid(ui, model, dock, overlays, host);
    }

    private void app(String pkg, String label) {
        install(pkg, true, "1.0");
        listed(pkg, Intent.CATEGORY_LEANBACK_LAUNCHER, label);
    }

    private GridLayout cells() {
        FrameLayout ov = (FrameLayout) root.getChildAt(0);
        ScrollView sv = (ScrollView) ov.getChildAt(0);
        return (GridLayout) sv.getChildAt(0);
    }

    private static String label(View cell) {
        return ((TextView) ((LinearLayout) cell).getChildAt(1)).getText().toString();
    }

    private static TextView header(FrameLayout ov) {
        return (TextView) ov.getChildAt(ov.getChildCount() - 1);
    }

    @Test
    public void listsAppsSortedByLabelWithoutDuplicatesOrZenHome() {
        app("com.b.app", "banana");
        app("com.a.app", "Apple");
        listed("com.a.app", Intent.CATEGORY_LAUNCHER, "Apple");           // already seen through the other category
        install("com.c.app", true, "1.0");
        listed("com.c.app", Intent.CATEGORY_LAUNCHER, "cherry");          // only in the mobile list
        install(app.getPackageName(), true, "1.0");
        listed(app.getPackageName(), Intent.CATEGORY_LEANBACK_LAUNCHER, "Zen Home");
        grid.show(null);
        GridLayout g = cells();
        assertEquals(3, g.getChildCount());
        assertEquals("Apple", label(g.getChildAt(0)));
        assertEquals("banana", label(g.getChildAt(1)));
        assertEquals("cherry", label(g.getChildAt(2)));
    }

    @Test
    public void theHeaderAndTheTipDependOnTheMode() {
        app("com.a.app", "A");
        grid.show(null);
        FrameLayout ov = (FrameLayout) root.getChildAt(0);
        assertEquals(ui.t("all_apps_title"), header(ov).getText().toString());
        assertEquals(3, ov.getChildCount());                                 // list, tip, header
        overlays.closeAll();
        grid.show(new AppGrid.Picker() { @Override public void picked(String pkg) { } });
        ov = (FrameLayout) root.getChildAt(0);
        assertEquals(ui.t("choose_app"), header(ov).getText().toString());
        assertEquals(2, ov.getChildCount());
    }

    @Test
    public void anEmptyListStillOpens() {
        grid.show(null);
        assertEquals(0, cells().getChildCount());
        assertFalse(overlays.isEmpty());
    }

    @Test
    public void anAppBannerIsPreferredToTheIcon() {
        install("com.ban.app", true, "1.0");
        ResolveInfo ri = activity("com.ban.app", "Ban");
        ri.activityInfo.banner = 4242;
        pm().addDrawableResolution("com.ban.app", 4242, new ColorDrawable(0xFF00FF00));
        pm().addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), ri);
        grid.show(null);
        LinearLayout cell = (LinearLayout) cells().getChildAt(0);
        assertTrue(((ImageView) cell.getChildAt(0)).getDrawable() instanceof ColorDrawable);
    }

    @Test
    public void clickingAnAppOpensItAndClosesTheList() {
        app("com.a.app", "A");
        grid.show(null);
        cells().getChildAt(0).performClick();
        assertEquals(Arrays.asList("launch com.a.app"), host.log);
        assertTrue(overlays.isEmpty());
        assertEquals(1, dockFocused);
    }

    @Test
    public void inPickerModeTheChosenAppIsReturnedAndLongPressDoesNothing() {
        app("com.a.app", "A");
        final List<String> picked = new ArrayList<>();
        grid.show(new AppGrid.Picker() { @Override public void picked(String pkg) { picked.add(pkg); } });
        View cell = cells().getChildAt(0);
        assertFalse(cell.performLongClick());
        cell.performClick();
        assertEquals(Arrays.asList("com.a.app"), picked);
        assertTrue(overlays.isEmpty());
        assertEquals(0, dockFocused);                                         // the choice then opens something else
        assertTrue(host.log.isEmpty());
    }

    private LinearLayout menu() {
        FrameLayout ov = (FrameLayout) root.getChildAt(root.getChildCount() - 1);
        return (LinearLayout) ov.getChildAt(0);
    }

    @Test
    public void longPressOffersOpenAndAddWhenThereIsRoom() {
        app("com.a.app", "A");
        grid.show(null);
        assertTrue(cells().getChildAt(0).performLongClick());
        LinearLayout m = menu();
        assertEquals("com.a.app", ((TextView) m.getChildAt(0)).getText().toString());
        assertEquals(3, m.getChildCount());                                   // header, open, add
        m.getChildAt(2).performClick();
        assertEquals(Arrays.asList("add com.a.app"), host.log);
        assertTrue(overlays.isEmpty());                                        // the menu and the list are closed
    }

    @Test
    public void longPressThenOpenLaunchesTheApp() {
        app("com.a.app", "A");
        grid.show(null);
        cells().getChildAt(0).performLongClick();
        menu().getChildAt(1).performClick();
        assertEquals(Arrays.asList("launch com.a.app"), host.log);
    }

    @Test
    public void anAppAlreadyInTheDockOnlyOffersOpen() {
        app("com.a.app", "A");
        model.pkgs.add("com.a.app");
        grid.show(null);
        cells().getChildAt(0).performLongClick();
        assertEquals(2, menu().getChildCount());
    }

    @Test
    public void aFullDockOffersToReplaceAnApp() {
        app("com.a.app", "A");
        for (int i = 0; i < 4; i++) model.pkgs.add("com.other.n" + i);
        grid.show(null);
        cells().getChildAt(0).performLongClick();
        LinearLayout m = menu();
        assertEquals(3, m.getChildCount());
        m.getChildAt(2).performClick();
        assertEquals(Arrays.asList("slot com.a.app"), host.log);
        assertNotNull(m);
    }
}
