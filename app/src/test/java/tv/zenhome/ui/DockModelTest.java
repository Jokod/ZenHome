package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;

import tv.zenhome.config.GlobalSettings;

public class DockModelTest extends UiTestBase {

    private DockModel model;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        model = new DockModel(app);
        prefs = model.prefs();
    }

    private static String b64(String s) throws Exception {
        return Base64.encodeToString(s.getBytes("UTF-8"), Base64.NO_WRAP);
    }

    @Test
    public void defaultsWhenNothingIsConfigured() {
        model.load();
        assertEquals("device", model.titleMode);
        assertEquals("", model.titleText);
        assertEquals(4, model.layout);
        assertTrue(model.pkgs.isEmpty());
        assertFalse(model.isMoving());
        assertFalse(model.kitChanged());
    }

    @Test
    public void aNewerKitRevisionReplacesThePreferences() throws Exception {
        installLaunchable("com.a.b");
        installLaunchable("com.c.d");
        GlobalSettings.put(app, "zenhome_rev", "100");
        GlobalSettings.put(app, "zenhome_title_mode", " custom ");
        GlobalSettings.put(app, "zenhome_title_b64", b64("Salon é"));
        GlobalSettings.put(app, "zenhome_layout", " 6 ");
        GlobalSettings.put(app, "zenhome_dock", "com.a.b, com.c.d ;com.a.b com.missing.app");
        assertTrue(model.kitChanged());
        model.load();
        assertEquals("100", prefs.getString("rev", null));
        assertEquals("custom", model.titleMode);
        assertEquals("Salon é", model.titleText);
        assertEquals(6, model.layout);
        assertEquals(Arrays.asList("com.a.b", "com.c.d"), model.pkgs);
        assertTrue(prefs.getBoolean("dock_user_set", false));
        assertFalse(model.kitChanged());                 // read once: no more change
    }

    @Test
    public void theKitCanAskForTheAutomaticDock() {
        prefs.edit().putString("dock", "com.a.b").putBoolean("dock_user_set", true).commit();
        GlobalSettings.put(app, "zenhome_rev", "5");
        GlobalSettings.put(app, "zenhome_dock", " AUTO ");
        model.load();
        assertEquals("", prefs.getString("dock", null));
        assertFalse(prefs.getBoolean("dock_user_set", true));
    }

    @Test
    public void aRevisionAloneChangesNothingElse() {
        prefs.edit().putString("title", "Avant").putString("layout", "8").commit();
        GlobalSettings.put(app, "zenhome_rev", "7");
        GlobalSettings.put(app, "zenhome_title_b64", "   ");
        model.load();
        assertEquals("Avant", model.titleText);
        assertEquals(8, model.layout);
    }

    @Test
    public void anUnreadableTitleKeepsTheOldOne() {
        prefs.edit().putString("title", "Avant").commit();
        GlobalSettings.put(app, "zenhome_rev", "8");
        GlobalSettings.put(app, "zenhome_title_b64", "A");
        model.load();
        assertEquals("Avant", model.titleText);
    }

    @Test
    public void onlyFourSixOrEightAppsAreAccepted() {
        String[][] cases = {{"6", "6"}, {"8", "8"}, {"4", "4"}, {"5", "4"}, {"x", "4"}};
        for (String[] c : cases) {
            prefs.edit().putString("layout", c[0]).commit();
            model.load();
            assertEquals(c[0], Integer.parseInt(c[1]), model.layout);
        }
    }

    @Test
    public void theDockKeepsUsableAppsOnceAndNoMoreThanTheLayout() {
        String csv = "";
        for (int i = 0; i < 6; i++) {
            installLaunchable("com.app.n" + i);
            csv += (i == 0 ? "" : ",") + "com.app.n" + i;
        }
        prefs.edit().putString("dock", ",," + csv + ",com.app.n0").putBoolean("dock_user_set", true).commit();
        model.load();
        assertEquals(Arrays.asList("com.app.n0", "com.app.n1", "com.app.n2", "com.app.n3"), model.pkgs);
        assertEquals(4, model.layout);
    }

    @Test
    public void anEmptyAutomaticDockIsFilledWithKnownStreamingApps() {
        String[] known = {"com.netflix.ninja", "com.disney.disneyplus", "com.dazn", "org.xbmc.kodi", "tv.arte.plus7"};
        for (String k : known) installLaunchable(k);
        model.load();
        assertEquals(Arrays.asList("com.netflix.ninja", "com.disney.disneyplus", "tv.arte.plus7", "com.dazn"), model.pkgs);
    }

    @Test
    public void aUserChoiceOfNoAppStaysEmpty() {
        installLaunchable("com.netflix.ninja");
        prefs.edit().putBoolean("dock_user_set", true).commit();
        model.load();
        assertTrue(model.pkgs.isEmpty());
    }

    @Test
    public void corruptedPreferencesGiveTheDefaults() {
        model.titleMode = "custom";
        model.layout = 8;
        model.pkgs.add("com.x.y");
        prefs.edit().putInt("layout", 6).commit();            // an integer where a text is expected
        model.loadOrDefaults();
        assertEquals("device", model.titleMode);
        assertEquals(4, model.layout);
        assertTrue(model.pkgs.isEmpty());
        prefs.edit().clear().commit();
        model.loadOrDefaults();                                // and a sane configuration loads normally
        assertEquals(4, model.layout);
    }

    @Test
    public void saveWritesTheWholeState() {
        model.pkgs.addAll(Arrays.asList("com.a.b", "com.c.d"));
        model.layout = 6;
        model.titleMode = "custom";
        model.titleText = "Salon";
        model.save();
        assertEquals("com.a.b,com.c.d", prefs.getString("dock", null));
        assertTrue(prefs.getBoolean("dock_user_set", false));
        assertEquals("6", prefs.getString("layout", null));
        assertEquals("custom", prefs.getString("title_mode", null));
        assertEquals("Salon", prefs.getString("title", null));
    }

    @Test
    public void changingTheLayoutTrimsOrFillsTheDock() {
        for (String k : new String[] {"com.netflix.ninja", "com.disney.disneyplus", "com.dazn"}) installLaunchable(k);
        model.pkgs.addAll(Arrays.asList("com.a.b", "com.c.d", "com.e.f", "com.g.h"));
        // dock still automatic: completed with the known apps
        model.setLayout(6);
        assertEquals(Arrays.asList("com.a.b", "com.c.d", "com.e.f", "com.g.h", "com.netflix.ninja", "com.disney.disneyplus"),
                model.pkgs);
        assertEquals("6", prefs.getString("layout", null));
        // the smaller layout drops the last apps
        model.setLayout(4);
        assertEquals(Arrays.asList("com.a.b", "com.c.d", "com.e.f", "com.g.h"), model.pkgs);
        // the dock is now user-chosen: no more automatic completion
        model.setLayout(8);
        assertEquals(4, model.pkgs.size());
        assertEquals("8", prefs.getString("layout", null));
    }

    @Test
    public void fillingSkipsAKnownAppAlreadyInTheDock() {
        for (String k : new String[] {"com.netflix.ninja", "com.disney.disneyplus"}) installLaunchable(k);
        model.pkgs.addAll(Arrays.asList("com.netflix.ninja", "com.c.d"));
        model.setLayout(6);
        assertEquals(Arrays.asList("com.netflix.ninja", "com.c.d", "com.disney.disneyplus"), model.pkgs);
    }

    @Test
    public void theTitleIsTheChosenOneNothingOrTheTvName() {
        model.titleMode = "custom";
        model.titleText = "Salon";
        assertEquals("Salon", model.title());
        model.titleMode = "none";
        assertEquals("", model.title());
        model.titleMode = "device";
        assertEquals(Build.MODEL.trim(), model.title());
    }
}
