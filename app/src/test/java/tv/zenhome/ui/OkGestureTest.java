package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;

import org.junit.Before;
import org.junit.Test;

public class OkGestureTest extends UiTestBase {

    private DockModel model;
    private DockView dock;
    private DockViewTest.Calls calls;
    private OkGesture ok;
    private View tile;
    private View other;

    @Before
    public void setUp() {
        model = new DockModel(app);
        calls = new DockViewTest.Calls();
        View hint = new View(app);
        hint.setLayoutParams(new FrameLayout.LayoutParams(1, 1));
        dock = new DockView(ui, model, new Handler(Looper.getMainLooper()), calls, hint);
        for (int i = 0; i < 2; i++) {
            installLaunchable("com.app.n" + i);
            model.pkgs.add("com.app.n" + i);
        }
        dock.build(0);
        GridLayout big = (GridLayout) dock.view().getChildAt(0);
        tile = big.getChildAt(0);
        other = big.getChildAt(1);
        ok = new OkGesture(dock, calls);
    }

    private static KeyEvent key(int action, long time, int repeat) {
        return new KeyEvent(time, time, action, KeyEvent.KEYCODE_DPAD_CENTER, repeat);
    }

    @Test
    public void recognisesTheOkKeys() {
        assertTrue(OkGesture.isOk(KeyEvent.KEYCODE_DPAD_CENTER));
        assertTrue(OkGesture.isOk(KeyEvent.KEYCODE_ENTER));
        assertTrue(OkGesture.isOk(KeyEvent.KEYCODE_NUMPAD_ENTER));
        assertFalse(OkGesture.isOk(KeyEvent.KEYCODE_BACK));
    }

    @Test
    public void aSingleShortPressPassesThrough() {
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, true));
        assertFalse(ok.handle(key(KeyEvent.ACTION_UP, 1050, 0), tile, true));
        assertEquals(0, calls.log.size());
    }

    @Test
    public void aHeldKeyOpensTheMenuAndSwallowsTheRelease() {
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, true));
        assertTrue(ok.handle(key(KeyEvent.ACTION_DOWN, 1100, 1), tile, true));
        assertEquals("menu 0", calls.log.get(0));
        assertTrue(ok.handle(key(KeyEvent.ACTION_DOWN, 1200, 2), tile, false));  // the menu is open: the rest is swallowed
        assertTrue(ok.handle(key(KeyEvent.ACTION_UP, 1300, 0), tile, true));
        assertFalse(ok.handle(key(KeyEvent.ACTION_UP, 1400, 0), tile, true));    // nothing left to swallow
        assertEquals(1, calls.log.size());
    }

    @Test
    public void aBurstOfThreeShortPressesOpensTheMenu() {
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, true));
        ok.handle(key(KeyEvent.ACTION_UP, 1050, 0), tile, true);
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1150, 0), tile, true));
        ok.handle(key(KeyEvent.ACTION_UP, 1200, 0), tile, true);
        assertTrue(ok.handle(key(KeyEvent.ACTION_DOWN, 1300, 0), tile, true));
        assertEquals("menu 0", calls.log.get(0));
        // the burst was converted: swallow what follows while events stay close together
        assertTrue(ok.handle(key(KeyEvent.ACTION_UP, 1350, 0), tile, true));
        assertTrue(ok.handle(key(KeyEvent.ACTION_DOWN, 1450, 0), tile, true));
        // a later press starts over from zero
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 5000, 0), tile, true));
        assertEquals(1, calls.log.size());
    }

    @Test
    public void pressesOnDifferentTilesOrTooFarApartDoNotAddUp() {
        ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, true);
        ok.handle(key(KeyEvent.ACTION_UP, 1050, 0), tile, true);
        ok.handle(key(KeyEvent.ACTION_DOWN, 1100, 0), other, true);
        ok.handle(key(KeyEvent.ACTION_UP, 1150, 0), other, true);
        ok.handle(key(KeyEvent.ACTION_DOWN, 1200, 0), other, true);
        ok.handle(key(KeyEvent.ACTION_UP, 1250, 0), other, true);
        ok.handle(key(KeyEvent.ACTION_DOWN, 2000, 0), other, true);   // too late
        assertEquals(0, calls.log.size());
    }

    @Test
    public void outsideTheDockOrWithAScreenOpenNothingTriggers() {
        View away = new View(app);
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 1), away, true));
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1010, 1), null, true));
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1020, 1), tile, false));
        assertEquals(0, calls.log.size());
    }

    @Test
    public void aFirstPressWithAScreenOpenOrAwayFromTheDockIsNotCounted() {
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, false));
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1050, 0), new View(app), true));
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1100, 0), null, true));
        assertEquals(0, calls.log.size());
    }

    @Test
    public void otherKeyActionsAreNotSwallowedAfterAMenu() {
        assertFalse(ok.handle(key(KeyEvent.ACTION_DOWN, 1000, 0), tile, true));
        assertTrue(ok.handle(key(KeyEvent.ACTION_DOWN, 1100, 1), tile, true));
        assertFalse(ok.handle(new KeyEvent(5000, 5000, KeyEvent.ACTION_MULTIPLE, KeyEvent.KEYCODE_DPAD_CENTER, 0),
                tile, false));
    }

    @Test
    public void aLongPressFlagAlsoOpensTheMenu() {
        KeyEvent lp = new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0, 0, 0, 0,
                KeyEvent.FLAG_LONG_PRESS);
        assertTrue(ok.handle(lp, tile, true));
        assertEquals("menu 0", calls.log.get(0));
    }
}
