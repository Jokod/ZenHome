package tv.zenhome.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Home view factory: sizes, fonts, texts and rounded frames. */
public final class Ui {

    public final Context ctx;
    public final float density;
    public final Typeface reg, med, light;

    public Ui(Context ctx, float density, Typeface[] fonts) {
        this.ctx = ctx;
        this.density = density;
        this.reg = fonts[Fonts.REGULAR];
        this.med = fonts[Fonts.MEDIUM];
        this.light = fonts[Fonts.LIGHT];
    }

    /** The mockup is drawn 1280 units wide: 1 unit = density pixels. */
    public static float densityOf(DisplayMetrics dm) {
        return Math.max(dm.widthPixels, dm.heightPixels) / 1280f;
    }

    public int dp(float v) { return Math.round(v * density); }

    public String t(String key, Object... args) { return Str.get(ctx, key, args); }

    public TextView text(String s, float size, Typeface tf, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTypeface(tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * density);
        tv.setShadowLayer(dp(6), 0, dp(1), 0x80000000);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    public GradientDrawable rounded(float radius, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        bg.setColor(color);
        return bg;
    }

    public FrameLayout roundedFrame(final int radius, int color) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(rounded(radius, color));
        f.setClipToOutline(true);
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(radius));
            }
        });
        return f;
    }

    /** Focus ring; thicker while moving. */
    public GradientDrawable ring(int radius, int color, boolean moving) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radius));
        g.setColor(0x00000000);
        g.setStroke(dp(moving ? 3 : 2), color);
        return g;
    }

    public Drawable pkgIcon(String pkg) {
        PackageManager pm = ctx.getPackageManager();
        try {
            return pm.getApplicationIcon(pm.getApplicationInfo(pkg, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    public String appLabel(String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }
}
