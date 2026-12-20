package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class SnapshotStoreTest extends ConfigTestBase {

    private SharedPreferences prefs() { return Prefs.of(app); }

    private void seed(String id, long at) {
        prefs().edit().putString("snap_" + id + "_title_mode", "device").putLong("snap_" + id + "_at", at).commit();
    }

    private JSONArray list() throws Exception { return new JSONArray(SnapshotStore.json(app)); }

    @Test
    public void saveCopiesTheCurrentLayoutUnderANormalizedId() {
        prefs().edit().putString("title_mode", "custom").putString("title", "Salon").putString("layout", "6")
                .putString("dock", "a.b,c.d").putBoolean("dock_user_set", true).putInt("interval_sec", 90).commit();
        SnapshotStore.save(app, " Manual ", null);
        assertEquals("custom", prefs().getString("snap_manual_title_mode", null));
        assertEquals("Salon", prefs().getString("snap_manual_title", null));
        assertEquals("6", prefs().getString("snap_manual_layout", null));
        assertEquals("a.b,c.d", prefs().getString("snap_manual_dock", null));
        assertTrue(prefs().getBoolean("snap_manual_dock_user_set", false));
        assertEquals(90, prefs().getInt("snap_manual_interval_sec", 0));
        assertTrue(prefs().getLong("snap_manual_at", 0) > 0);
    }

    @Test
    public void saveKeepsSetsOrClearsTheLabel() {
        SnapshotStore.save(app, "s1", "  Soirée \n");
        assertEquals("Soirée", prefs().getString("snap_s1_label", null));
        SnapshotStore.save(app, "s1", null);                           // label unchanged
        assertEquals("Soirée", prefs().getString("snap_s1_label", null));
        SnapshotStore.save(app, "s1", "\n");                           // empty after cleaning: removed
        assertFalse(prefs().contains("snap_s1_label"));
    }

    @Test
    public void saveAndDeleteRefuseBadIds() {
        for (String bad : new String[] {null, "", "1x", "defaults", " DEFAULTS "}) {
            try { SnapshotStore.save(app, bad, null); fail("save " + bad); } catch (IllegalArgumentException expected) { }
            try { SnapshotStore.delete(app, bad); fail("delete " + bad); } catch (IllegalArgumentException expected) { }
        }
        try { SnapshotStore.delete(app, "factory"); fail(); } catch (IllegalArgumentException expected) { }
    }

    @Test
    public void ensureFactorySavesOnlyOnce() {
        prefs().edit().putString("title", "avant").commit();
        SnapshotStore.ensureFactory(app);
        assertEquals("avant", prefs().getString("snap_factory_title", null));
        assertTrue(prefs().getBoolean("factory_saved", false));
        prefs().edit().putString("title", "après").commit();
        SnapshotStore.ensureFactory(app);
        assertEquals("avant", prefs().getString("snap_factory_title", null));
    }

    @Test
    public void saveNewReturnsAValidIdAndListsIt() throws Exception {
        String id = SnapshotStore.saveNew(app, "Test");
        assertTrue(Validators.isValidSnapId(id));
        assertEquals(id, list().getJSONObject(0).getString("id"));
        assertEquals("Test", list().getJSONObject(0).getString("label"));
    }

    @Test
    public void saveNewKeepsAtMostTwelveUserPointsAndNeverRemovesFactory() throws Exception {
        seed("factory", 1);
        seed("defaults", 1);                                           // never stored: ignored
        prefs().edit().putString("snap_BAD-ID_title_mode", "x").commit();
        for (int i = 0; i < 12; i++) seed("p" + i, 100 + i);           // p0 is the oldest
        SnapshotStore.saveNew(app, null);
        assertFalse(prefs().contains("snap_p0_title_mode"));
        assertTrue(prefs().contains("snap_p1_title_mode"));
        assertTrue(prefs().contains("snap_factory_title_mode"));
        assertEquals(1 + 12, list().length());                         // factory + 11 old ones + the new one
    }

    @Test
    public void saveNewDoesNotPruneBelowTheLimit() throws Exception {
        for (int i = 0; i < 5; i++) seed("p" + i, 100 + i);
        SnapshotStore.saveNew(app, null);
        assertEquals(6, list().length());
    }

    @Test
    public void deleteRemovesOnlyThatPoint() {
        seed("s1", 1);
        seed("s10", 2);
        prefs().edit().putString("snap_s1_label", "x").commit();
        SnapshotStore.delete(app, " S1 ");
        assertFalse(prefs().contains("snap_s1_title_mode"));
        assertFalse(prefs().contains("snap_s1_label"));
        assertTrue(prefs().contains("snap_s10_title_mode"));
    }

    @Test
    public void jsonIsEmptyWithoutPoints() {
        assertEquals("[]", SnapshotStore.json(app));
    }

    @Test
    public void jsonListsFactoryFirstThenNewestFirstWithDefaultLabels() throws Exception {
        seed("s_old", 10);
        seed("manual", 30);
        seed("factory", 5);
        seed("s_new", 40);
        prefs().edit().putString("snap_s_new_label", "Mon point").commit();
        seed("s_same", 10);
        JSONArray a = list();
        assertEquals(5, a.length());
        assertEquals("factory", a.getJSONObject(0).getString("id"));
        assertEquals("Initial state", a.getJSONObject(0).getString("label"));
        assertTrue(a.getJSONObject(0).getBoolean("locked"));
        assertEquals("s_new", a.getJSONObject(1).getString("id"));
        assertEquals("Mon point", a.getJSONObject(1).getString("label"));
        assertFalse(a.getJSONObject(1).getBoolean("locked"));
        assertEquals("manual", a.getJSONObject(2).getString("id"));
        assertEquals("Manual point", a.getJSONObject(2).getString("label"));
        assertEquals(10, ((JSONObject) a.get(3)).getLong("at"));
        assertEquals(10, ((JSONObject) a.get(4)).getLong("at"));
        assertEquals("s_old".equals(a.getJSONObject(3).getString("id")) ? "s_old" : "s_same",
                a.getJSONObject(3).getString("label"));
    }

    @Test
    public void restoreAppliesASavedPoint() {
        prefs().edit().putString("snap_s1_title_mode", "custom").putString("snap_s1_title", "Salon")
                .putString("snap_s1_layout", "8").putString("snap_s1_dock", "a.b,c.d")
                .putBoolean("snap_s1_dock_user_set", true).putInt("snap_s1_interval_sec", 120).commit();
        SnapshotStore.restore(app, " S1 ");
        assertEquals("custom", prefs().getString("title_mode", null));
        assertEquals("Salon", prefs().getString("title", null));
        assertEquals("8", prefs().getString("layout", null));
        assertEquals("a.b,c.d", prefs().getString("dock", null));
        assertTrue(prefs().getBoolean("dock_user_set", false));
        assertEquals(120, prefs().getInt("interval_sec", 0));
    }

    @Test
    public void restoreUsesAutoDockAndFallsBackOnABadLayout() {
        prefs().edit().putString("snap_s2_title_mode", "none").putString("snap_s2_layout", "huit")
                .putString("snap_s2_dock", "ignoré").putBoolean("snap_s2_dock_user_set", false).commit();
        SnapshotStore.restore(app, "s2");
        assertEquals("4", prefs().getString("layout", null));
        assertEquals("", prefs().getString("dock", null));
        assertFalse(prefs().getBoolean("dock_user_set", true));
        assertEquals(60, prefs().getInt("interval_sec", 0));
    }

    @Test
    public void restoreWithoutAFactoryPointResetsToDefaults() {
        prefs().edit().putString("title_mode", "custom").putString("layout", "8").commit();
        SnapshotStore.restore(app);
        assertEquals("device", prefs().getString("title_mode", null));
        assertEquals("4", prefs().getString("layout", null));
    }

    @Test
    public void restoreOfAnUnknownPointFails() {
        for (String which : new String[] {"nope", null}) {
            try { SnapshotStore.restore(app, which); fail(String.valueOf(which)); } catch (IllegalStateException expected) { }
        }
    }
}
