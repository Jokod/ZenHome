package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import android.graphics.Typeface;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class FontsTest extends UiTestBase {

    @Test
    public void loadsThePoppinsFilesInOrder() {
        final List<String> asked = new ArrayList<>();
        Typeface[] f = Fonts.load(new Fonts.Loader() {
            @Override public Typeface load(String path) {
                asked.add(path);
                return Typeface.SERIF;
            }
        });
        assertEquals(3, f.length);
        assertEquals("fonts/Poppins-Regular.ttf", asked.get(Fonts.REGULAR));
        assertEquals("fonts/Poppins-Medium.ttf", asked.get(Fonts.MEDIUM));
        assertEquals("fonts/Poppins-Light.ttf", asked.get(Fonts.LIGHT));
    }

    @Test
    public void fallsBackToTheSystemFontWhenAFileIsMissing() {
        Typeface[] f = Fonts.load(new Fonts.Loader() {
            @Override public Typeface load(String path) throws Exception { throw new Exception("absent"); }
        });
        for (Typeface t : f) assertSame(Typeface.SANS_SERIF, t);
    }

    @Test
    public void theAssetLoaderReadsTheBundledFonts() throws Exception {
        Fonts.Loader loader = Fonts.assets(app.getAssets());
        assertNotNull(loader.load("fonts/Poppins-Regular.ttf"));
        try {
            loader.load("fonts/does-not-exist.ttf");
            fail();
        } catch (RuntimeException expected) {
            // font missing: the asset manager refuses
        }
        for (Typeface t : Fonts.load(loader)) assertNotNull(t);
    }
}
