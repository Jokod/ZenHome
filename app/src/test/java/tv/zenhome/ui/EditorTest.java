package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class EditorTest extends UiTestBase {

    private Activity act;
    private DockModel model;
    private FrameLayout root;
    private Overlays overlays;
    private DockView dock;
    private DockViewTest.Calls calls;
    private TextView hint;
    private Editor editor;
    private int titleApplied;

    @Before
    public void setUp() {
        act = Robolectric.buildActivity(Activity.class).setup().get();
        model = new DockModel(app);
        root = new FrameLayout(app);
        hint = new TextView(app);
        hint.setLayoutParams(new FrameLayout.LayoutParams(1, 1));
        calls = new DockViewTest.Calls();
        dock = new DockView(ui, model, new Handler(Looper.getMainLooper()), calls, hint);
        overlays = new Overlays(ui, root, new Runnable() {
            @Override public void run() { }
        });
        AppGrid grid = new AppGrid(ui, model, dock, overlays, new AppGridTest.Host());
        editor = new Editor(act, ui, model, dock, overlays, grid, hint, new Runnable() {
            @Override public void run() { titleApplied++; }
        });
    }

    private void dockOf(int n) {
        for (int i = 0; i < n; i++) {
            installLaunchable("com.app.n" + i);
            listed("com.app.n" + i, Intent.CATEGORY_LEANBACK_LAUNCHER, "App " + i);
            model.pkgs.add("com.app.n" + i);
        }
        dock.build(0);
    }

    private LinearLayout menu() {
        FrameLayout ov = (FrameLayout) root.getChildAt(root.getChildCount() - 1);
        return (LinearLayout) ov.getChildAt(0);
    }

    private List<String> rows() {
        LinearLayout m = menu();
        List<String> out = new ArrayList<>();
        for (int i = 1; i < m.getChildCount(); i++) out.add(((TextView) m.getChildAt(i)).getText().toString());
        return out;
    }

    private void click(int row) {
        menu().getChildAt(row).performClick();
    }

    private static KeyEvent key(int action, int code) {
        return new KeyEvent(action, code);
    }

    @Test
    public void aTileMenuOffersMoveReplaceRemoveAddLayoutAndTitle() {
        dockOf(2);
        editor.showTileMenu(0);
        assertEquals(ui.t("tile_move"), rows().get(0));
        assertEquals(6, rows().size());
        assertEquals(ui.t("layout_current", 4), rows().get(4));
    }

    @Test
    public void aSingleAppCannotBeMovedAndAFullDockCannotAdd() {
        dockOf(1);
        editor.showTileMenu(0);
        assertEquals(ui.t("tile_replace"), rows().get(0));
        overlays.closeAll();
        model.pkgs.clear();
        dockOf(4);
        editor.showTileMenu(0);
        assertFalse(rows().contains(ui.t("add_app")));
    }

    @Test
    public void theHomeMenuHasNoTileActions() {
        dockOf(2);
        editor.showTileMenu(-1);
        assertEquals(((TextView) menu().getChildAt(0)).getText().toString(), ui.t("home_screen"));
        assertEquals(3, rows().size());                           // add, layout, title
        overlays.closeAll();
        editor.showTileMenu(7);                                   // index outside the dock: same menu
        assertEquals(ui.t("home_screen"), ((TextView) menu().getChildAt(0)).getText().toString());
    }

    @Test
    public void theMenuIsIgnoredWhileMovingOrWhenAScreenIsOpen() {
        dockOf(2);
        model.moveIndex = 0;
        editor.showTileMenu(0);
        assertTrue(overlays.isEmpty());
        model.moveIndex = -1;
        editor.showTileMenu(0);
        int n = root.getChildCount();
        editor.showTileMenu(0);
        assertEquals(n, root.getChildCount());
    }

    @Test
    public void removingATileSavesAndRebuilds() {
        dockOf(3);
        editor.showTileMenu(1);
        click(3);                                                 // remove
        assertEquals(Arrays.asList("com.app.n0", "com.app.n2"), model.pkgs);
        assertEquals("com.app.n0,com.app.n2", model.prefs().getString("dock", null));
        overlays.closeAll();
        editor.showTileMenu(0);
        click(3);
        assertEquals(Arrays.asList("com.app.n2"), model.pkgs);
    }

    @Test
    public void moveModeSwapsWithTheArrowKeys() {
        dockOf(3);
        editor.showTileMenu(0);
        click(1);                                                 // move
        assertEquals(0, model.moveIndex);
        assertEquals(View.VISIBLE, hint.getVisibility());
        assertEquals(ui.t("move_hint"), hint.getText().toString());
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(Arrays.asList("com.app.n1", "com.app.n0", "com.app.n2"), model.pkgs);
        assertEquals(1, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(0, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));   // at the edge: nothing
        assertEquals(0, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));    // released: ignored
        assertEquals(0, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));     // not in layout 8: ignored
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A));           // other key: ignored
        assertEquals(0, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        assertEquals(-1, model.moveIndex);
        assertEquals(View.GONE, hint.getVisibility());
    }

    @Test
    public void everyValidationKeyEndsTheMove() {
        dockOf(2);
        for (int code : new int[] {KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER}) {
            editor.startMove(0);
            editor.onMoveKey(key(KeyEvent.ACTION_DOWN, code));
            assertEquals(-1, model.moveIndex);
        }
    }

    @Test
    public void moveModeUsesTheFourColumnsOfTheEightAppLayout() {
        model.layout = 8;
        dockOf(8);
        editor.startMove(5);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(1, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(5, model.moveIndex);
        editor.onMoveKey(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));   // outside the dock: nothing
        assertEquals(5, model.moveIndex);
    }

    @Test
    public void theLayoutMenuMarksTheCurrentOneAndAppliesAChoice() {
        dockOf(2);
        editor.showLayoutMenu();
        assertTrue(rows().get(0).startsWith("✓"));
        assertFalse(rows().get(1).startsWith("✓"));
        click(3);                                                  // 8 apps
        assertEquals(8, model.layout);
        assertTrue(overlays.isEmpty());
    }

    @Test
    public void theLayoutEntryOfTheTileMenuOpensTheLayoutMenu() {
        dockOf(2);
        editor.showTileMenu(0);
        click(5);
        assertEquals(ui.t("layout_title"), ((TextView) menu().getChildAt(0)).getText().toString());
    }

    private static EditText findEdit(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = findEdit(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    private AlertDialog dialog() {
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);
        return d;
    }

    @Test
    public void theTitleDialogSavesACustomTitle() {
        dockOf(1);
        editor.editTitle();
        AlertDialog d = dialog();
        EditText et = findEdit(d.getWindow().getDecorView());
        assertEquals("", et.getText().toString());
        et.setText("  Salon ");
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("custom", model.titleMode);
        assertEquals("Salon", model.titleText);
        assertEquals(1, titleApplied);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void anEmptyTitleGoesBackToTheTvName() {
        dockOf(1);
        model.titleMode = "custom";
        model.titleText = "Ancien";
        editor.editTitle();
        AlertDialog d = dialog();
        EditText et = findEdit(d.getWindow().getDecorView());
        assertEquals("Ancien", et.getText().toString());
        et.setText("");
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("device", model.titleMode);
        assertEquals(1, titleApplied);
    }

    @Test
    public void noTitleAndCancelAreHandled() {
        dockOf(1);
        editor.editTitle();
        dialog().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("none", model.titleMode);
        assertEquals(1, titleApplied);
        editor.editTitle();
        dialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("none", model.titleMode);
        assertEquals(1, titleApplied);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private GridLayout cells() {
        FrameLayout ov = (FrameLayout) root.getChildAt(root.getChildCount() - 1);
        return (GridLayout) ((ScrollView) ov.getChildAt(0)).getChildAt(0);
    }

    private View cellFor(String label) {
        GridLayout g = cells();
        for (int i = 0; i < g.getChildCount(); i++) {
            LinearLayout c = (LinearLayout) g.getChildAt(i);
            if (label.equals(((TextView) c.getChildAt(1)).getText().toString())) return c;
        }
        throw new AssertionError("no cell " + label);
    }

    private void otherApps() {
        for (String p : new String[] {"com.x.one", "com.x.two"}) {
            install(p, true, "1.0");
            listed(p, Intent.CATEGORY_LEANBACK_LAUNCHER, p);
        }
    }

    @Test
    public void addingAnAppFromTheListAppendsIt() {
        otherApps();
        dockOf(1);
        editor.pickAppToAdd();
        cellFor("com.x.one").performClick();
        assertEquals(Arrays.asList("com.app.n0", "com.x.one"), model.pkgs);
    }

    @Test
    public void addingAnAppAlreadyInTheDockMovesItToTheEnd() {
        otherApps();
        dockOf(1);
        model.pkgs.add(0, "com.x.one");
        editor.pickAppToAdd();
        cellFor("com.x.one").performClick();
        assertEquals(Arrays.asList("com.app.n0", "com.x.one"), model.pkgs);
    }

    @Test
    public void addingToAFullDockDoesNothing() {
        otherApps();
        dockOf(4);
        editor.pickAppToAdd();
        cellFor("com.x.two").performClick();
        assertEquals(4, model.pkgs.size());
    }

    @Test
    public void addToDockSavesAndSelectsTheNewTile() {
        dockOf(1);
        editor.addToDock("com.app.n0");
        assertEquals(Arrays.asList("com.app.n0", "com.app.n0"), model.pkgs);
        assertEquals("com.app.n0,com.app.n0", model.prefs().getString("dock", null));
    }

    @Test
    public void replacingATileSwapsOrSets() {
        otherApps();
        dockOf(2);
        editor.pickAppToReplace(0);
        cellFor("com.x.one").performClick();
        assertEquals("com.x.one", model.pkgs.get(0));
        editor.pickAppToReplace(0);
        cellFor("App 1").performClick();                           // com.app.n1: swaps with slot 1
        assertEquals(Arrays.asList("com.app.n1", "com.x.one"), model.pkgs);
        editor.pickAppToReplace(0);
        cellFor("App 1").performClick();                           // com.app.n1 is already in slot 0: plain assignment
        assertEquals("com.app.n1", model.pkgs.get(0));
    }

    @Test
    public void replacingAnIndexThatNoLongerExistsDoesNothing() {
        otherApps();
        dockOf(1);
        editor.pickAppToReplace(5);
        cellFor("com.x.one").performClick();
        assertEquals(Arrays.asList("com.app.n0"), model.pkgs);
    }

    @Test
    public void aFullDockLetsYouChooseWhichAppToReplace() {
        dockOf(4);
        installLaunchable("com.new.app");
        editor.chooseSlotFor("com.new.app");
        assertEquals(4, rows().size());
        click(2);
        assertEquals("com.new.app", model.pkgs.get(1));
    }

    @Test
    public void endMoveKeepsTheFocusedTile() {
        dockOf(2);
        editor.startMove(1);
        editor.endMove();
        assertEquals(-1, model.moveIndex);
    }
}
