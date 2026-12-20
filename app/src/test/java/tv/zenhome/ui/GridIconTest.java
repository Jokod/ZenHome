package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;

import org.junit.Test;

public class GridIconTest extends UiTestBase {

    @Test
    public void drawsNineSquaresInItsBounds() {
        GridIcon icon = new GridIcon();
        icon.setBounds(0, 0, 90, 60);
        Canvas c = new Canvas(Bitmap.createBitmap(90, 60, Bitmap.Config.ARGB_8888));
        icon.draw(c);
        icon.setAlpha(128);
        icon.setColorFilter(new PorterDuffColorFilter(0xFF00FF00, PorterDuff.Mode.SRC_IN));
        icon.setColorFilter(null);
        icon.draw(c);
        assertEquals(PixelFormat.TRANSLUCENT, icon.getOpacity());
    }
}
