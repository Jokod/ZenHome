package tv.zenhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.view.accessibility.AccessibilityNodeInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.shadows.ShadowAccessibilityNodeInfo;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
public class TextServiceTest {

    private static final TextService.HintProbe REAL_PROBE = TextService.hintProbe;

    @Before
    public void clean() {
        ReflectionHelpers.setStaticField(TextService.class, "instance", null);   // left by another test
    }

    @After
    public void restore() {
        TextService.hintProbe = REAL_PROBE;
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 28);
        ReflectionHelpers.setStaticField(TextService.class, "instance", null);
    }

    private static void sdk(int v) {
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", v);
    }

    private static AccessibilityNodeInfo node(String text, boolean password) throws Exception {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        n.setEditable(true);
        n.setPassword(password);
        if (text != null) n.setText(text);
        AccessibilityNodeInfo.class.getDeclaredMethod("setSealed", boolean.class).invoke(n, true);
        return n;
    }

    @Test
    public void theLifecycleTracksTheRunningInstance() {
        assertFalse(TextService.isRunning());
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        assertTrue(TextService.isRunning());
        TextServiceFixture.disconnect(s);
        assertFalse(TextService.isRunning());
        TextServiceFixture.disconnect(s);                      // already detached: nothing
        TextServiceFixture.Fake again = TextServiceFixture.connect(false);
        TextServiceFixture.Fake other = TextServiceFixture.connect(false);
        again.onUnbind(null);                                  // another instance took its place: do not remove it
        assertTrue(TextService.isRunning());
        again.onDestroy();
        assertTrue(TextService.isRunning());
        other.onDestroy();
        assertFalse(TextService.isRunning());
        again.onAccessibilityEvent(null);
        again.onInterrupt();
    }

    @Test
    public void homeAndBackUseTheGlobalActions() {
        assertFalse(TextService.globalAction("home"));         // service absent
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        assertTrue(TextService.globalAction("home"));
        assertTrue(TextService.globalAction("back"));
        assertFalse(TextService.globalAction("menu"));
        assertEquals(2, shadowOf(s).getGlobalActionsPerformed().size());
    }

    @Test
    public void stateDescribesTheField() throws Exception {
        assertEquals("{\"ok\":true,\"enabled\":false,\"field\":false}", TextService.state());
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        assertEquals("{\"ok\":true,\"enabled\":true,\"field\":false}", TextService.state());
        s.field = node("abc", false);
        assertTrue(TextService.state().contains("\"text\":\"abc\""));
        s.field = node("secret", true);
        assertTrue(TextService.state().contains("\"password\":true,\"text\":\"\""));
        s.field = node(null, false);
        assertTrue(TextService.state().contains("\"text\":\"\""));
        TextService.hintProbe = new TextService.HintProbe() {
            @Override public boolean showing(AccessibilityNodeInfo f) { return true; }
        };
        s.field = node("Rechercher", false);
        assertTrue(TextService.state().contains("\"text\":\"\""));
    }

    @Test
    public void hintDetectionToleratesFailuresAndOldAndroid() throws Exception {
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        s.field = node("abc", false);
        TextService.hintProbe = new TextService.HintProbe() {
            @Override public boolean showing(AccessibilityNodeInfo f) throws Exception { throw new Exception("absent"); }
        };
        assertTrue(TextService.state().contains("\"text\":\"abc\""));
        sdk(23);
        assertTrue(TextService.state().contains("\"text\":\"abc\""));
        sdk(28);
        TextService.hintProbe = REAL_PROBE;
        assertTrue(TextService.state().contains("\"text\":\"abc\""));      // real read: no hint shown
    }

    @Test
    public void setTextWritesIntoTheFocusedField() throws Exception {
        try {
            TextService.setText("x", false, false);
            fail("service absent");
        } catch (IllegalStateException expected) {
            // service not enabled
        }
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        try {
            TextService.setText("x", false, false);
            fail("no field");
        } catch (IllegalStateException expected) {
            // no active field
        }
        try {
            TextService.setText(new String(new char[TextService.MAX_TEXT + 1]), false, false);
            fail("trop long");
        } catch (IllegalArgumentException expected) {
            // ceiling
        }
        s.field = node("avant ", false);
        assertEquals("ok", TextService.setText("test", false, false));
        assertEquals("ok", TextService.setText(null, false, false));
        assertEquals("ok", TextService.setText("suite", true, false));
        s.field = node(null, false);
        assertEquals("ok", TextService.setText("seul", true, false));
        TextService.hintProbe = new TextService.HintProbe() {
            @Override public boolean showing(AccessibilityNodeInfo f) { return true; }
        };
        s.field = node("indice", false);
        assertEquals("ok", TextService.setText("remplace", true, false));
        List<Integer> done = shadowOf(s.field).getPerformedActions();
        assertTrue(done.contains(AccessibilityNodeInfo.ACTION_SET_TEXT));
    }

    @Test
    public void aRefusedTextIsAnError() throws Exception {
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        s.field = node("a", false);
        shadowOf(s.field).setOnPerformActionListener(new ShadowAccessibilityNodeInfo.OnPerformActionListener() {
            @Override public boolean onPerformAccessibilityAction(int action, android.os.Bundle arguments) { return false; }
        });
        try {
            TextService.setText("x", false, false);
            fail("refus attendu");
        } catch (IllegalStateException e) {
            assertEquals("the field refused the text", e.getMessage());
        }
    }

    @Test
    public void enterIsOnlyAvailableFromAndroid11() throws Exception {
        TextServiceFixture.Fake s = TextServiceFixture.connect(false);
        s.field = node("a", false);
        assertEquals("enter-unsupported", TextService.setText("x", false, true));      // API 28
        sdk(30);
        assertEquals("ok", TextService.setText("x", false, true));
        assertTrue(shadowOf(s.field).getPerformedActions().contains(TextService.ACTION_IME_ENTER_ID));
        final List<Integer> asked = new ArrayList<>();
        shadowOf(s.field).setOnPerformActionListener(new ShadowAccessibilityNodeInfo.OnPerformActionListener() {
            @Override public boolean onPerformAccessibilityAction(int action, android.os.Bundle arguments) {
                asked.add(action);
                return action != TextService.ACTION_IME_ENTER_ID;
            }
        });
        assertEquals("enter-unsupported", TextService.setText("x", false, true));      // Enter refused by the field
    }

    /** Real service (focusedInput not replaced) whose active window is chosen by the test. */
    public static final class WithRoot extends TextService {
        AccessibilityNodeInfo root;
        @Override AccessibilityNodeInfo rootNode() { return root; }
    }

    @Test
    public void noActiveWindowMeansNoInput() throws Exception {
        WithRoot s = Robolectric.setupService(WithRoot.class);
        assertNull(s.focusedInput());
        s.root = node(null, false);
        assertNull(s.focusedInput());                           // under Robolectric, findFocus finds nothing
        assertNull(Robolectric.setupService(TextService.class).rootNode());
    }

    @Test
    public void editableKeepsOnlyTextFields() {
        assertNull(TextService.editable(null));
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        assertNull(TextService.editable(n));
        n.setEditable(true);
        assertSame(n, TextService.editable(n));
    }
}
