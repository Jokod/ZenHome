package tv.zenhome.safe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import tv.zenhome.Home;

@RunWith(RobolectricTestRunner.class)
public class SafeHomeTest {

    private Locale saved;
    private PackageManager pm;
    private ShadowPackageManager spm;

    @Before
    public void setUp() {
        saved = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        pm = RuntimeEnvironment.getApplication().getPackageManager();
        spm = Shadows.shadowOf(pm);
    }

    @After
    public void tearDown() {
        Locale.setDefault(saved);
    }

    // ---- helpers

    private void addApp(String category, String pkg, String label) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(category);
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = pkg;
        ri.activityInfo.name = pkg + ".Main";
        ri.nonLocalizedLabel = label;
        spm.addResolveInfoForIntent(q, ri);
    }

    /** Makes the app launchable: getLaunchIntentForPackage finds it. */
    private void makeLaunchable(String pkg) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = pkg;
        ri.activityInfo.name = pkg + ".Main";
        spm.addResolveInfoForIntent(q, ri);
    }

    private static void collect(View v, List<Button> buttons, List<TextView> texts) {
        if (v instanceof Button) buttons.add((Button) v);
        else if (v instanceof TextView) texts.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), buttons, texts);
        }
    }

    private static List<Button> buttons(Activity a) {
        List<Button> b = new ArrayList<>();
        collect(a.getWindow().getDecorView(), b, new ArrayList<TextView>());
        return b;
    }

    private static List<TextView> texts(Activity a) {
        List<TextView> t = new ArrayList<>();
        collect(a.getWindow().getDecorView(), new ArrayList<Button>(), t);
        return t;
    }

    private static Button byLabel(Activity a, String label) {
        for (Button b : buttons(a)) if (label.contentEquals(b.getText())) return b;
        throw new AssertionError("bouton introuvable : " + label);
    }

    private SafeHome create() {
        return Robolectric.buildActivity(SafeHome.class).create().get();
    }

    // ---- screen

    @Test
    public void showsTitleMessageAndAppsSortedWithoutDuplicatesOrSelf() {
        String self = RuntimeEnvironment.getApplication().getPackageName();
        addApp(Intent.CATEGORY_LEANBACK_LAUNCHER, "z.tv", "Zeta");
        addApp(Intent.CATEGORY_LEANBACK_LAUNCHER, self, "Zen Home");
        addApp(Intent.CATEGORY_LAUNCHER, "a.phone", "alpha");
        addApp(Intent.CATEGORY_LAUNCHER, "z.tv", "Zeta (doublon)");
        SafeHome a = create();

        List<String> labels = new ArrayList<>();
        for (Button b : buttons(a)) labels.add(b.getText().toString());
        assertEquals(java.util.Arrays.asList("Try normal mode again", "TV settings", "alpha", "Zeta"), labels);

        List<String> texts = new ArrayList<>();
        for (TextView t : texts(a)) texts.add(t.getText().toString());
        assertTrue(texts.contains("Zen Home: safe mode"));
        assertTrue(texts.contains("Your apps"));
        boolean hasMessage = false;
        for (String t : texts) hasMessage |= t.contains("adb install -r ZenHome.apk");
        assertTrue(hasMessage);
        assertTrue(byLabel(a, "Try normal mode again").isFocused());
    }

    @Test
    public void emptyAppListStillBuilds() {
        SafeHome a = create();
        assertEquals(2, buttons(a).size());
    }

    @Test
    public void retryLeavesSafeModeAndStartsHome() {
        Context c = RuntimeEnvironment.getApplication();
        SharedPreferences g = c.getSharedPreferences(CrashGuard.PREFS, Context.MODE_PRIVATE);
        g.edit().putBoolean("safe", true).putInt("fails", 3).commit();
        SafeHome a = create();

        byLabel(a, "Try normal mode again").performClick();

        assertFalse(g.getBoolean("safe", true));
        assertEquals(0, g.getInt("fails", -1));
        Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(new ComponentName(a, Home.class), started.getComponent());
        assertTrue(a.isFinishing());
    }

    @Test
    public void settingsButtonOpensTvSettings() {
        SafeHome a = create();
        byLabel(a, "TV settings").performClick();
        assertEquals(Settings.ACTION_SETTINGS, Shadows.shadowOf(a).getNextStartedActivity().getAction());
    }

    @Test
    public void appButtonLaunchesTheApp() {
        addApp(Intent.CATEGORY_LAUNCHER, "my.app", "My App");
        makeLaunchable("my.app");
        SafeHome a = create();
        byLabel(a, "My App").performClick();
        Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals("my.app", started.getComponent().getPackageName());
    }

    @Test
    public void appWithoutLaunchIntentDoesNothing() {
        addApp(Intent.CATEGORY_LAUNCHER, "ghost.app", "Ghost");
        SafeHome a = create();
        byLabel(a, "Ghost").performClick();
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }

    @Test
    public void backButtonDoesNothing() {
        SafeHome a = create();
        a.onBackPressed();
        assertFalse(a.isFinishing());
    }

    @Test
    public void frenchScreen() {
        Locale.setDefault(Locale.FRENCH);
        SafeHome a = create();
        assertEquals(2, buttons(a).size());
        assertEquals("Réessayer le mode normal", buttons(a).get(0).getText().toString());
    }

    // ---- pure logic

    @Test
    public void messageEnglishWithAndWithoutAddress() {
        String withIp = SafeHome.message("192.168.1.25", "4821");
        assertTrue(withIp.contains("http://192.168.1.25:8080"));
        assertTrue(withIp.contains("PIN 4821"));
        assertTrue(withIp.contains("Send a fix from your computer or phone"));
        String noIp = SafeHome.message("", "4821");
        assertFalse(noIp.contains("http://"));
        assertTrue(noIp.contains("Send a fix from the web panel (PIN 4821, Apps tab)"));
        assertFalse(SafeHome.message(null, "4821").contains("http://"));
    }

    @Test
    public void messageFrenchWithAndWithoutAddress() {
        Locale.setDefault(Locale.FRENCH);
        String withIp = SafeHome.message("10.0.0.2", "0007");
        assertTrue(withIp.contains("ouvrez http://10.0.0.2:8080"));
        assertTrue(withIp.contains("PIN 0007"));
        String noIp = SafeHome.message(null, "0007");
        assertTrue(noIp.contains("Envoyez un correctif depuis le panneau web (PIN 0007, onglet Applis)"));
        assertTrue(noIp.startsWith("Zen Home a planté"));
    }

    @Test
    public void pinIsReadFromConfigOrBlankWhenUnavailable() {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(SafeHome.pinOrBlank(c).matches("\\d{4}"));
        assertEquals("----", SafeHome.pinOrBlank(new ContextWrapper(c) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                throw new IllegalStateException("disk gone");
            }
        }));
    }

    @Test
    public void listAppsSortsCaseInsensitively() {
        addApp(Intent.CATEGORY_LAUNCHER, "b.app", "banana");
        addApp(Intent.CATEGORY_LAUNCHER, "c.app", "Cherry");
        addApp(Intent.CATEGORY_LAUNCHER, "a.app", "Apple");
        List<SafeHome.AppEntry> list = SafeHome.listApps(pm, "none");
        assertEquals("Apple", list.get(0).label);
        assertEquals("banana", list.get(1).label);
        assertEquals("c.app", list.get(2).pkg);
    }
}
