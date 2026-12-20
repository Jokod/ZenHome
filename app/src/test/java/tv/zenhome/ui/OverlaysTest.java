package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OverlaysTest extends UiTestBase {

    private FrameLayout root;
    private Overlays overlays;
    private int dockFocused;

    @Before
    public void setUp() {
        root = new FrameLayout(app);
        overlays = new Overlays(ui, root, new Runnable() {
            @Override public void run() { dockFocused++; }
        });
    }

    private View screen() {
        View v = new View(app);
        v.setFocusable(true);
        return v;
    }

    @Test
    public void openAddsAScreenOnTop() {
        assertTrue(overlays.isEmpty());
        View a = screen();
        View focus = screen();
        overlays.open(a, focus);
        assertFalse(overlays.isEmpty());
        assertEquals(1, root.getChildCount());
        overlays.open(screen(), null);                           // no view to focus
        assertEquals(2, root.getChildCount());
    }

    @Test
    public void closingTheLastScreenGivesTheFocusBackToTheDock() {
        View a = screen();
        overlays.open(a, null);
        overlays.close(a, true);
        assertTrue(overlays.isEmpty());
        assertEquals(1, dockFocused);
    }

    @Test
    public void closingATopScreenFocusesTheOneBelow() {
        View a = screen();
        View b = screen();
        overlays.open(a, null);
        overlays.open(b, null);
        overlays.close(b, true);
        assertFalse(overlays.isEmpty());
        assertEquals(0, dockFocused);
    }

    @Test
    public void closingWithoutRefocusTouchesNoFocus() {
        View a = screen();
        overlays.open(a, null);
        overlays.close(a, false);
        assertTrue(overlays.isEmpty());
        assertEquals(0, dockFocused);
    }

    @Test
    public void closeTopDoesNothingWhenEmptyThenClosesTheTop() {
        overlays.closeTop();
        assertEquals(0, dockFocused);
        overlays.open(screen(), null);
        overlays.closeTop();
        assertTrue(overlays.isEmpty());
        assertEquals(1, dockFocused);
    }

    @Test
    public void closeAllEmptiesTheStackQuietly() {
        overlays.open(screen(), null);
        overlays.open(screen(), null);
        overlays.closeAll();
        assertTrue(overlays.isEmpty());
        assertEquals(0, root.getChildCount());
        assertEquals(0, dockFocused);
        overlays.closeAll();                                      // already empty
    }

    @Test
    public void aMenuHasATitleAndOneRowPerAction() {
        final List<String> ran = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (final String n : new String[] {"a", "b"}) {
            actions.add(new Runnable() { @Override public void run() { ran.add(n); } });
        }
        overlays.showMenu("Titre", Arrays.asList("Un", "Deux"), actions);
        FrameLayout ov = (FrameLayout) root.getChildAt(0);
        LinearLayout panel = (LinearLayout) ov.getChildAt(0);
        assertEquals(3, panel.getChildCount());
        assertEquals("Titre", ((TextView) panel.getChildAt(0)).getText().toString());
        TextView row = (TextView) panel.getChildAt(2);
        View.OnFocusChangeListener l = row.getOnFocusChangeListener();
        l.onFocusChange(row, true);
        assertEquals(0xFF111111, row.getCurrentTextColor());
        l.onFocusChange(row, false);
        assertEquals(0xFFFFFFFF, row.getCurrentTextColor());
        row.performClick();                                       // closes the menu, then runs the action
        assertTrue(overlays.isEmpty());
        assertEquals(Arrays.asList("b"), ran);
        assertEquals(0, dockFocused);
    }

    @Test
    public void aMenuWithoutActionsStillOpens() {
        overlays.showMenu("Vide", new ArrayList<String>(), new ArrayList<Runnable>());
        assertFalse(overlays.isEmpty());
    }
}
