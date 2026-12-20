package tv.zenhome.actions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class AppCatalogTest extends ActionsTestBase {

    private JSONArray apps() throws Exception {
        return new JSONObject(AppCatalog.json(app)).getJSONArray("apps");
    }

    @Test
    public void emptyWhenNothingIsListed() throws Exception {
        assertEquals(0, apps().length());
    }

    @Test
    public void listsEachAppOnceSortedByLabelWithoutIgnoringTheOwnApp() throws Exception {
        install("com.zeta.app", true, "3.1");
        install("com.alpha.app", true, null);
        install("com.store.app", true, "2.0");
        install(app.getPackageName(), true, "9");
        app.getPackageManager().setInstallerPackageName("com.store.app", "com.android.vending");
        listed("com.zeta.app", Intent.CATEGORY_LEANBACK_LAUNCHER, "Zeta");
        listed("com.zeta.app", Intent.CATEGORY_LAUNCHER, "Zeta");           // duplicate across categories
        listed("com.alpha.app", Intent.CATEGORY_LAUNCHER, "alpha");
        listed("com.store.app", Intent.CATEGORY_LEANBACK_LAUNCHER, "Magasin");
        listed("com.ghost.app", Intent.CATEGORY_LAUNCHER, "Fantôme");       // listed but no longer installed
        listed(app.getPackageName(), Intent.CATEGORY_LAUNCHER, "Zen Home");
        JSONArray a = apps();
        assertEquals(4, a.length());
        assertEquals("alpha", a.getJSONObject(0).getString("label"));
        assertEquals("", a.getJSONObject(0).getString("ver"));
        assertFalse(a.getJSONObject(0).getBoolean("play"));
        assertFalse(a.getJSONObject(0).getBoolean("protected"));
        assertEquals("Fantôme", a.getJSONObject(1).getString("label"));
        assertEquals("", a.getJSONObject(1).getString("ver"));
        assertEquals("Magasin", a.getJSONObject(2).getString("label"));
        assertEquals("2.0", a.getJSONObject(2).getString("ver"));
        assertTrue(a.getJSONObject(2).getBoolean("play"));
        assertEquals("Zeta", a.getJSONObject(3).getString("label"));
        assertEquals("com.zeta.app", a.getJSONObject(3).getString("pkg"));
    }
}
