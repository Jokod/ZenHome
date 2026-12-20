package tv.zenhome.ui;

import android.content.res.AssetManager;
import android.graphics.Typeface;

/** Bundled Poppins fonts (assets/fonts). If they fail to load, the system sans-serif font. */
public final class Fonts {

    /** Font loading: the APK in production, a fake font in tests. */
    public interface Loader {
        Typeface load(String path) throws Exception;
    }

    public static final int REGULAR = 0;
    public static final int MEDIUM = 1;
    public static final int LIGHT = 2;

    private Fonts() {}

    public static Loader assets(final AssetManager am) {
        return new Loader() {
            @Override public Typeface load(String path) {
                return Typeface.createFromAsset(am, path);
            }
        };
    }

    /** {Regular, Medium, Light}. */
    public static Typeface[] load(Loader loader) {
        try {
            return new Typeface[] {
                    loader.load("fonts/Poppins-Regular.ttf"),
                    loader.load("fonts/Poppins-Medium.ttf"),
                    loader.load("fonts/Poppins-Light.ttf")};
        } catch (Exception e) {
            return new Typeface[] {Typeface.SANS_SERIF, Typeface.SANS_SERIF, Typeface.SANS_SERIF};
        }
    }
}
