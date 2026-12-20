package tv.zenhome.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** "All apps" icon: a centered 3x3 grid. */
public final class GridIcon extends Drawable {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GridIcon() {
        p.setColor(0xFFFFFFFF);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height()) * 0.74f;
        float cell = size / 3f, sq = cell * 0.66f, r = sq * 0.3f;
        float x0 = b.exactCenterX() - size / 2f, y0 = b.exactCenterY() - size / 2f;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                float x = x0 + j * cell + (cell - sq) / 2f, y = y0 + i * cell + (cell - sq) / 2f;
                c.drawRoundRect(x, y, x + sq, y + sq, r, r, p);
            }
        }
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }

    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
