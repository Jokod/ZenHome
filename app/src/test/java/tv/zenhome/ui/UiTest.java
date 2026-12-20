package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Test;

public class UiTest extends UiTestBase {

    @Test
    public void densityFollowsTheLongestSideOf1280Units() {
        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = 1920;
        dm.heightPixels = 1080;
        assertEquals(1.5f, Ui.densityOf(dm), 0.0001f);
        dm.widthPixels = 640;
        dm.heightPixels = 1280;
        assertEquals(1f, Ui.densityOf(dm), 0.0001f);
    }

    @Test
    public void dpAndTranslations() {
        Ui big = new Ui(app, 1.5f, new Typeface[] {Typeface.SERIF, Typeface.SERIF, Typeface.SERIF});
        assertEquals(15, big.dp(10));
        assertEquals("Open", ui.t("open"));
        assertEquals("Replace Netflix", ui.t("replace_named", "Netflix"));
    }

    @Test
    public void textViewsGetTheFontSizeAndColor() {
        Ui big = new Ui(app, 2f, new Typeface[] {Typeface.SERIF, Typeface.SANS_SERIF, Typeface.MONOSPACE});
        TextView tv = big.text("Salut", 10, big.med, 0xFF112233);
        assertEquals("Salut", tv.getText().toString());
        assertEquals(20f, tv.getTextSize(), 0.01f);
        assertEquals(0xFF112233, tv.getCurrentTextColor());
        assertEquals(Typeface.SANS_SERIF, tv.getTypeface());
        assertEquals(Typeface.SERIF, big.reg);
        assertEquals(Typeface.MONOSPACE, big.light);
    }

    @Test
    public void roundedShapesAndRings() {
        GradientDrawable g = ui.rounded(14, 0xFF123456);
        assertEquals(14f, g.getCornerRadius(), 0.01f);
        GradientDrawable thin = ui.ring(10, 0xFFFFFFFF, false);
        GradientDrawable thick = ui.ring(10, 0xFFFFFFFF, true);
        assertNotNull(thin);
        assertNotNull(thick);
    }

    @Test
    public void roundedFrameClipsToItsOutline() {
        FrameLayout f = ui.roundedFrame(12, 0xFF000000);
        assertTrue(f.getClipToOutline());
        Outline o = new Outline();
        f.layout(0, 0, 100, 50);
        f.getOutlineProvider().getOutline(f, o);
        assertTrue(o.canClip() || !o.isEmpty());
    }

    @Test
    public void iconsAndLabelsOfInstalledApps() {
        install("com.netflix.ninja", true, "1");
        pm().setApplicationIcon("com.netflix.ninja", new android.graphics.drawable.ColorDrawable(0xFF00FF00));
        assertNotNull(ui.pkgIcon("com.netflix.ninja"));
        assertNull(ui.pkgIcon("com.absent.app"));
        assertEquals("com.netflix.ninja", ui.appLabel("com.netflix.ninja"));
        assertEquals("com.absent.app", ui.appLabel("com.absent.app"));
    }
}
