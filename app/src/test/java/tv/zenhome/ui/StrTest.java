package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StrTest extends UiTestBase {

    @Test
    public void englishIsTheDefault() {
        assertEquals("Open", Str.get(app, "open"));
        assertEquals("Layout: 6 apps", Str.get(app, "layout_current", 6));
    }

    @Test
    @Config(qualifiers = "fr")
    public void frenchWhenTheTvIsInFrench() {
        assertEquals("Ouvrir", Str.get(app, "open"));
        assertEquals("Disposition : 6 applis", Str.get(app, "layout_current", 6));
        assertEquals("Écran d'accueil", Str.get(app, "home_screen"));
    }

    @Test
    public void anUnknownKeyIsShownAsIs() {
        assertEquals("no_such_key", Str.get(app, "no_such_key"));
    }

    // ---- consistency of the text files ----

    private static File res(String path) {
        return new File(System.getProperty("basedir", "."), "../src/main/res/" + path);
    }

    private static Set<String> keys(String path) throws Exception {
        String xml = new String(Files.readAllBytes(res(path).toPath()), Charset.forName("UTF-8"));
        Set<String> out = new TreeSet<>();
        Matcher m = Pattern.compile("<string name=\"([a-z0-9_]+)\"").matcher(xml);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    @Test
    public void bothLanguagesDefineTheSameKeys() throws Exception {
        Set<String> en = keys("values/strings.xml");
        Set<String> fr = keys("values-fr/strings.xml");
        assertFalse(en.isEmpty());
        assertEquals(en, fr);
    }

    @Test
    public void everyKeyUsedInTheCodeExists() throws Exception {
        Set<String> known = keys("values/strings.xml");
        File src = new File(System.getProperty("basedir", "."), "../src/main/java");
        Pattern use = Pattern.compile("\\b(?:ui\\.t|Str\\.get\\([a-z]+,)\\(?\\s*\"([a-z0-9_]+)\"");
        int[] found = {0};
        scan(src, use, known, found);
        assertTrue("no usage found: the pattern no longer works", found[0] > 20);
    }

    private static void scan(File f, Pattern use, Set<String> known, int[] found) throws Exception {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) scan(k, use, known, found);
            return;
        }
        if (!f.getName().endsWith(".java")) return;
        Matcher m = use.matcher(new String(Files.readAllBytes(f.toPath()), Charset.forName("UTF-8")));
        while (m.find()) {
            found[0]++;
            assertTrue(f.getName() + " : texte absent de strings.xml : " + m.group(1), known.contains(m.group(1)));
        }
    }
}
