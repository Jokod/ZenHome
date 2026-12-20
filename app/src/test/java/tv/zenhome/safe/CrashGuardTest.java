package tv.zenhome.safe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class CrashGuardTest {

    private static final long T0 = 1_000_000L;
    private SharedPreferences p;

    @Before
    public void setUp() {
        p = RuntimeEnvironment.getApplication().getSharedPreferences("guard-test", Context.MODE_PRIVATE);
        p.edit().clear().commit();
    }

    private static boolean start(SharedPreferences p, long now, int version, String force) {
        return CrashGuard.begin(p, now, version, force);
    }

    @Test
    public void firstStartsAreNormalAndCounted() {
        assertFalse(start(p, T0, 9, null));
        assertEquals(1, p.getInt("fails", -1));
        assertFalse(start(p, T0 + 1000, 9, null));
        assertFalse(start(p, T0 + 2000, 9, null));
        assertEquals(3, p.getInt("fails", -1));
    }

    @Test
    public void fourthStartAfterThreeFailuresIsSafeAndLatched() {
        for (int i = 0; i < CrashGuard.MAX_FAILS; i++) assertFalse(start(p, T0 + i, 9, null));
        assertTrue(start(p, T0 + 10, 9, null));
        assertTrue(p.getBoolean("safe", false));
        // locked: even after the window, and markStable does not lift it
        CrashGuard.markStable(p);
        assertTrue(start(p, T0 + 10 * CrashGuard.WINDOW_MS, 9, null));
    }

    @Test
    public void failuresOutsideTheWindowAreForgotten() {
        assertFalse(start(p, T0, 9, null));
        assertFalse(start(p, T0 + 1, 9, null));
        // more than 2 minutes after the first failure: counter reset, then counted again
        assertFalse(start(p, T0 + CrashGuard.WINDOW_MS + 1, 9, null));
        assertEquals(1, p.getInt("fails", -1));
    }

    @Test
    public void failureInsideTheWindowKeepsCounting() {
        assertFalse(start(p, T0, 9, null));
        assertFalse(start(p, T0 + CrashGuard.WINDOW_MS, 9, null));   // exactly at the limit: still inside
        assertEquals(2, p.getInt("fails", -1));
    }

    @Test
    public void markStableResetsTheCounter() {
        start(p, T0, 9, null);
        start(p, T0 + 1, 9, null);
        CrashGuard.markStable(p);
        assertEquals(0, p.getInt("fails", -1));
        assertFalse(start(p, T0 + 2, 9, null));
        assertEquals(1, p.getInt("fails", -1));
    }

    @Test
    public void newVersionCodeLeavesSafeMode() {
        for (int i = 0; i < CrashGuard.MAX_FAILS; i++) start(p, T0 + i, 9, null);
        assertTrue(start(p, T0 + 10, 9, null));
        assertFalse(start(p, T0 + 20, 10, null));   // a fix has arrived
        assertFalse(p.getBoolean("safe", true));
        assertEquals(1, p.getInt("fails", -1));
    }

    @Test
    public void forceOneAlwaysSafeWithoutCounting() {
        assertTrue(start(p, T0, 9, "1"));
        assertTrue(start(p, T0 + 1, 9, "1"));
        assertEquals(0, p.getInt("fails", -1));
        assertFalse(p.getBoolean("safe", true));
        // the value is removed: back to automatic mode
        assertFalse(start(p, T0 + 2, 9, null));
    }

    @Test
    public void forceZeroClearsLatchOnlyOnce() {
        for (int i = 0; i < CrashGuard.MAX_FAILS; i++) start(p, T0 + i, 9, null);
        assertTrue(start(p, T0 + 10, 9, null));
        assertFalse(start(p, T0 + 20, 9, "0"));    // reset, once only
        // later crashes can lock safe mode again
        assertFalse(start(p, T0 + 21, 9, "0"));
        assertFalse(start(p, T0 + 22, 9, "0"));
        assertTrue(start(p, T0 + 23, 9, "0"));
    }

    @Test
    public void otherForceValuesAreIgnored() {
        assertFalse(start(p, T0, 9, "banana"));
        assertFalse(start(p, T0 + 1, 9, "banana"));
        assertEquals(2, p.getInt("fails", -1));
    }

    @Test
    public void leaveSafeModeClearsEverything() {
        for (int i = 0; i < CrashGuard.MAX_FAILS; i++) start(p, T0 + i, 9, null);
        assertTrue(start(p, T0 + 10, 9, null));
        CrashGuard.leaveSafeMode(p);
        assertFalse(p.getBoolean("safe", true));
        assertEquals(0, p.getInt("fails", -1));
        assertFalse(start(p, T0 + 20, 9, null));
    }

    @Test
    public void leaveSafeModeOverridesForceOneUntilValueChanges() {
        assertTrue(start(p, T0, 9, "1"));
        CrashGuard.leaveSafeMode(p, "1");
        assertFalse(start(p, T0 + 1, 9, "1"));      // the button overrides the "1" still in place
        assertFalse(start(p, T0 + 2, 9, "1"));
        assertFalse(start(p, T0 + 3, 9, "0"));      // the value changes: the override is forgotten
        assertTrue(start(p, T0 + 4, 9, "1"));       // a new "1" forces safe mode again
    }

    @Test
    public void leaveSafeModeWithoutForceKeepsForceActive() {
        assertTrue(start(p, T0, 9, "1"));
        CrashGuard.leaveSafeMode(p, "0");
        assertTrue(start(p, T0 + 1, 9, "1"));
    }

    // ---- Context variants

    @Test
    public void contextLeaveSafeModeOverridesForcedSetting() {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences(CrashGuard.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        Settings.Global.putString(c.getContentResolver(), CrashGuard.SETTING, "1");
        assertTrue(CrashGuard.begin(c));
        CrashGuard.leaveSafeMode(c);
        assertFalse(CrashGuard.begin(c));
        Settings.Global.putString(c.getContentResolver(), CrashGuard.SETTING, null);
    }

    @Test
    public void contextBeginReadsVersionAndSetting() {
        Context c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences(CrashGuard.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        Settings.Global.putString(c.getContentResolver(), CrashGuard.SETTING, null);
        assertFalse(CrashGuard.begin(c));
        Settings.Global.putString(c.getContentResolver(), CrashGuard.SETTING, "1");
        assertTrue(CrashGuard.begin(c));
        Settings.Global.putString(c.getContentResolver(), CrashGuard.SETTING, null);
    }

    @Test
    public void contextMarkStableAndLeaveSafeModeWork() {
        Context c = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = c.getSharedPreferences(CrashGuard.PREFS, Context.MODE_PRIVATE);
        prefs.edit().clear().putInt("fails", 2).putBoolean("safe", false).commit();
        CrashGuard.markStable(c);
        assertEquals(0, prefs.getInt("fails", -1));
        prefs.edit().putBoolean("safe", true).commit();
        CrashGuard.leaveSafeMode(c);
        assertFalse(prefs.getBoolean("safe", true));
    }

    /** A Context whose every preferences access fails: the guard must never crash the home screen. */
    private static final class BrokenContext extends ContextWrapper {
        BrokenContext() { super(RuntimeEnvironment.getApplication()); }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            throw new IllegalStateException("disk gone");
        }
    }

    @Test
    public void failuresAreSwallowed() {
        Context broken = new BrokenContext();
        assertFalse(CrashGuard.begin(broken));
        CrashGuard.markStable(broken);
        CrashGuard.leaveSafeMode(broken);
    }
}
