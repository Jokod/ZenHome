package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;

import org.junit.Test;
import org.robolectric.Shadows;

import java.io.File;
import java.io.FileOutputStream;

public class DockConfigTest extends ConfigTestBase {

    private SharedPreferences prefs() { return Prefs.of(app); }

    private boolean reloadSent() {
        for (Intent i : Shadows.shadowOf(app).getBroadcastIntents()) {
            if (AppInfo.ACTION_RELOAD.equals(i.getAction())) return true;
        }
        return false;
    }

    @Test
    public void bumpRevPublishesANewRevisionAndAsksTheHomeToReload() {
        DockConfig.bumpRev(app);
        assertEquals(prefs().getString("rev", null), GlobalSettings.get(app, "zenhome_rev"));
        assertTrue(reloadSent());
    }

    @Test
    public void applyWithNothingOnlyBumpsTheRevisionAndSavesTheFactoryPoint() {
        DockConfig.apply(app, null, null, null, null, null);
        assertTrue(prefs().contains("snap_factory_title_mode"));
        assertFalse(prefs().contains("title_mode"));
        assertTrue(reloadSent());
    }

    @Test
    public void titleModeAndTitle() {
        DockConfig.apply(app, " custom ", "Salon é", null, null, null);
        assertEquals("custom", prefs().getString("title_mode", null));
        assertEquals("custom", GlobalSettings.get(app, "zenhome_title_mode"));
        assertEquals("Salon é", prefs().getString("title", null));
        assertEquals("Salon é", new String(Base64.decode(GlobalSettings.get(app, "zenhome_title_b64"), Base64.NO_WRAP),
                java.nio.charset.Charset.forName("UTF-8")));
        DockConfig.apply(app, null, "", null, null, null);
        assertEquals("", prefs().getString("title", null));
        assertNull(GlobalSettings.get(app, "zenhome_title_b64"));
    }

    @Test
    public void layoutAcceptsOnlyFourSixOrEight() {
        int[][] cases = {{4, 4}, {6, 6}, {8, 8}, {5, 4}, {0, 4}, {12, 4}};
        for (int[] c : cases) {
            DockConfig.apply(app, null, null, c[0], null, null);
            assertEquals(String.valueOf(c[1]), prefs().getString("layout", null));
            assertEquals(String.valueOf(c[1]), GlobalSettings.get(app, "zenhome_layout"));
        }
    }

    @Test
    public void dockAutoOrExplicit() {
        DockConfig.apply(app, null, null, null, " a.b , c.d ", null);
        assertEquals("a.b , c.d", prefs().getString("dock", null));
        assertTrue(prefs().getBoolean("dock_user_set", false));
        assertEquals("a.b , c.d", GlobalSettings.get(app, "zenhome_dock"));
        DockConfig.apply(app, null, null, null, " Auto ", null);
        assertEquals("", prefs().getString("dock", null));
        assertFalse(prefs().getBoolean("dock_user_set", true));
        assertEquals("auto", GlobalSettings.get(app, "zenhome_dock"));
    }

    @Test
    public void intervalIsClampedBetweenTenAndSixHundredSeconds() {
        int[][] cases = {{5, 10}, {10, 10}, {45, 45}, {600, 600}, {900, 600}};
        for (int[] c : cases) {
            DockConfig.apply(app, null, null, null, null, c[0]);
            assertEquals(c[1], prefs().getInt("interval_sec", 0));
            assertEquals(String.valueOf(c[1]), GlobalSettings.get(app, "zenhome_interval"));
        }
    }

    @Test
    public void resetDefaultsRestoresTheFactoryValuesAndOptionallyClearsWalls() throws Exception {
        DockConfig.apply(app, "custom", "X", 8, "a.b", 300);
        File wall = new File(WallStore.dir(app), "w.jpg");
        FileOutputStream out = new FileOutputStream(wall);
        out.write(1);
        out.close();
        DockConfig.resetDefaults(app, false);
        assertEquals("device", prefs().getString("title_mode", null));
        assertEquals("4", prefs().getString("layout", null));
        assertEquals(60, prefs().getInt("interval_sec", 0));
        assertTrue(wall.exists());
        DockConfig.resetDefaults(app, true);
        assertFalse(wall.exists());
    }
}
