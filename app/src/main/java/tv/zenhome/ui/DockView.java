package tv.zenhome.ui;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import tv.zenhome.actions.AppLauncher;

/**
 * The dock: large app tiles (1 or 2 rows), a "+" slot, then small tiles
 * (Play Store, TV inputs, all apps, settings).
 */
public final class DockView {

    /** What the dock asks of the home screen. */
    public interface Actions {
        void launch(String pkg);
        void showTileMenu(int index);
        void pickAppToAdd();
        void showAllApps();
        void openInput(String[] input);
        void openSettings();
    }

    /** Delay before a dock click fires: a burst of OK presses (Sony remotes) counts as a long press. */
    public static final long BURST_GAP_MS = 250;

    private static final int WHITE_RING = 0xF2FFFFFF;
    static final int ACCENT = 0xFF7CC4FF;

    private final Ui ui;
    private final DockModel model;
    private final Handler h;
    private final Actions actions;
    private final View hint;
    private final LinearLayout dock;
    private final List<View> bigTiles = new ArrayList<>();
    private Runnable pendingClick;       // pending dock click (cancelled when a burst starts)

    /** {@code hint}: the move hint, repositioned above the dock on every rebuild. */
    public DockView(Ui ui, DockModel model, Handler h, Actions actions, View hint) {
        this.ui = ui;
        this.model = model;
        this.h = h;
        this.actions = actions;
        this.hint = hint;
        dock = new LinearLayout(ui.ctx);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setClipChildren(false);
        dock.setClipToPadding(false);
        GradientDrawable glass = new GradientDrawable();
        glass.setCornerRadius(ui.dp(28));
        glass.setColor(0x38FFFFFF);
        glass.setStroke(Math.max(1, ui.dp(0.75f)), 0x40FFFFFF);
        dock.setBackground(glass);
    }

    public LinearLayout view() { return dock; }

    public boolean isInDock(View v) {
        while (v != null) {
            if (v == dock) return true;
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return false;
    }

    /** Position of a large tile, or -1. */
    public int indexOf(View v) { return bigTiles.indexOf(v); }

    /** Tile to keep selected after a move: the focused one, otherwise the first. */
    public int keepIndex(View focus) {
        return focus != null && bigTiles.contains(focus) ? bigTiles.indexOf(focus) : 0;
    }

    public void cancelPendingClick() {
        if (pendingClick == null) return;
        h.removeCallbacks(pendingClick);
        pendingClick = null;
    }

    public void focusFirst() {
        if (!bigTiles.isEmpty()) bigTiles.get(0).requestFocus();
        else if (dock.getChildCount() > 0) dock.getChildAt(0).requestFocus();
    }

    public void build(int focusIndex) {
        int layout = model.layout;
        dock.removeAllViews();
        bigTiles.clear();
        int rows = DockGeometry.rows(layout);
        int cols = DockGeometry.cols(layout);
        dock.setPadding(ui.dp(layout == 4 ? 22 : 18), ui.dp(layout == 8 ? 16 : 18),
                ui.dp(layout == 4 ? 22 : 18), ui.dp(layout == 8 ? 16 : 18));

        GridLayout big = new GridLayout(ui.ctx);
        int count = model.pkgs.size();
        big.setColumnCount(Math.max(1, Math.min(cols, count + (count < layout ? 1 : 0))));
        big.setClipChildren(false);
        big.setClipToPadding(false);
        for (int i = 0; i < count && i < layout; i++) {
            View v = bigTile(model.pkgs.get(i), i);
            if (v != null) {
                big.addView(v);
                bigTiles.add(v);
            }
        }
        if (count < layout) big.addView(addTile());
        dock.addView(big);

        View sep = new View(ui.ctx);
        sep.setBackgroundColor(0x4DFFFFFF);
        LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(ui.dp(1.5f),
                ui.dp(rows == 2 ? 140 : (layout == 6 ? 52 : 64)));
        lpS.setMargins(ui.dp(layout == 6 ? 10 : 14), 0, ui.dp(layout == 6 ? 10 : 14), 0);
        dock.addView(sep, lpS);

        GridLayout small = new GridLayout(ui.ctx);
        small.setColumnCount(rows == 2 ? 2 : 4);
        small.setClipChildren(false);
        small.setClipToPadding(false);
        if (AppLauncher.isUsable(ui.ctx, AppLauncher.PLAY_STORE)) {
            small.addView(smallTile(ui.pkgIcon(AppLauncher.PLAY_STORE), "Play Store", new Runnable() {
                @Override public void run() { actions.launch(AppLauncher.PLAY_STORE); }
            }));
        }
        final String[] input = AppLauncher.findInput(ui.ctx);
        if (input != null) {
            small.addView(smallTile(ui.pkgIcon(input[0]), ui.t("tv_inputs"), new Runnable() {
                @Override public void run() { actions.openInput(input); }
            }));
        }
        small.addView(smallTile(new GridIcon(), ui.t("all_apps"), new Runnable() {
            @Override public void run() { actions.showAllApps(); }
        }));
        Drawable gear = ui.pkgIcon("com.android.tv.settings");
        if (gear == null) gear = ui.pkgIcon("com.android.settings");
        small.addView(smallTile(gear, ui.t("settings"), new Runnable() {
            @Override public void run() { actions.openSettings(); }
        }));
        dock.addView(small);

        FrameLayout.LayoutParams lpH = (FrameLayout.LayoutParams) hint.getLayoutParams();
        lpH.bottomMargin = ui.dp(DockGeometry.hintMargin(layout));
        hint.setLayoutParams(lpH);

        final View target = (focusIndex >= 0 && focusIndex < bigTiles.size()) ? bigTiles.get(focusIndex)
                : (bigTiles.isEmpty() ? (big.getChildCount() > 0 ? big.getChildAt(0) : small.getChildAt(0))
                : bigTiles.get(bigTiles.size() - 1));
        dock.post(new Runnable() {
            @Override public void run() { target.requestFocus(); }
        });
    }

    private GridLayout.LayoutParams bigParams() {
        int layout = model.layout;
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = ui.dp(DockGeometry.bigW(layout));
        lp.height = ui.dp(DockGeometry.bigH(layout));
        lp.setMargins(ui.dp(DockGeometry.bigM(layout)), ui.dp(layout == 8 ? 6 : 0),
                ui.dp(DockGeometry.bigM(layout)), ui.dp(layout == 8 ? 6 : 0));
        return lp;
    }

    private View.OnLongClickListener menuAt(final int index) {
        return new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                actions.showTileMenu(index);
                return true;
            }
        };
    }

    /** Tile of a dock app; null if the app is no longer installed. */
    View bigTile(final String pkg, final int index) {
        int layout = model.layout;
        PackageManager pm = ui.ctx.getPackageManager();
        Drawable d;
        String label;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            label = pm.getApplicationLabel(ai).toString();
            d = pm.getApplicationBanner(ai);
            if (d == null) {
                Intent li = pm.getLeanbackLaunchIntentForPackage(pkg);
                if (li != null) d = pm.getActivityBanner(li);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
        FrameLayout f = ui.roundedFrame(14, 0xFF1E1E1E);
        if (d != null) {
            ImageView iv = new ImageView(ui.ctx);
            iv.setImageDrawable(d);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            LinearLayout l = new LinearLayout(ui.ctx);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setGravity(Gravity.CENTER);
            ImageView iv = new ImageView(ui.ctx);
            iv.setImageDrawable(ui.pkgIcon(pkg));
            int is = layout == 4 ? 44 : 32;
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ui.dp(is), ui.dp(is));
            il.gravity = Gravity.CENTER_HORIZONTAL;
            l.addView(iv, il);
            TextView tv = ui.text(label, layout == 4 ? 11 : 9, ui.med, 0xFFFFFFFF);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), 0);
            l.addView(tv, new LinearLayout.LayoutParams(-1, -2));
            f.addView(l, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setLayoutParams(bigParams());
        f.setContentDescription(label);
        f.setTag(14);
        wire(f, new Runnable() {
            @Override public void run() { actions.launch(pkg); }
        }, layout == 4 ? 1.14f : 1.12f);
        f.setLongClickable(true);
        f.setOnLongClickListener(menuAt(index));
        return f;
    }

    /** The dock's "+" slot. */
    View addTile() {
        int layout = model.layout;
        FrameLayout f = ui.roundedFrame(14, 0x1FFFFFFF);
        ((GradientDrawable) f.getBackground()).setStroke(Math.max(1, ui.dp(1)), 0x59FFFFFF);
        TextView plus = ui.text("+", layout == 4 ? 34 : 26, ui.light, 0xCCFFFFFF);
        plus.setGravity(Gravity.CENTER);
        plus.setShadowLayer(0, 0, 0, 0);
        f.addView(plus, new FrameLayout.LayoutParams(-1, -1));
        f.setLayoutParams(bigParams());
        f.setContentDescription(ui.t("add_app"));
        f.setTag(14);
        wire(f, new Runnable() {
            @Override public void run() { actions.pickAppToAdd(); }
        }, 1.1f);
        f.setLongClickable(true);
        f.setOnLongClickListener(menuAt(-1));
        return f;
    }

    View smallTile(Drawable icon, String label, Runnable r) {
        int layout = model.layout;
        LinearLayout l = new LinearLayout(ui.ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackground(ui.rounded(layout == 6 ? 14 : 18, 0x33FFFFFF));
        if (icon == null) icon = new GridIcon();
        ImageView iv = new ImageView(ui.ctx);
        iv.setImageDrawable(icon);
        int is = layout == 6 ? 24 : (layout == 8 ? 30 : 34);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ui.dp(is), ui.dp(is));
        il.gravity = Gravity.CENTER_HORIZONTAL;
        l.addView(iv, il);
        TextView tv = ui.text(label, layout == 6 ? 8 : 10, ui.med, 0xFFFFFFFF);
        tv.setShadowLayer(0, 0, 0, 0);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setIncludeFontPadding(true);
        tv.setPadding(ui.dp(2), ui.dp(layout == 6 ? 2 : 4), ui.dp(2), 0);
        l.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = ui.dp(DockGeometry.smallW(layout));
        lp.height = ui.dp(DockGeometry.smallH(layout));
        int m = layout == 6 ? 5 : 7;
        lp.setMargins(ui.dp(m), ui.dp(layout == 8 ? 6 : 0), ui.dp(m), ui.dp(layout == 8 ? 6 : 0));
        l.setLayoutParams(lp);
        l.setTag(layout == 6 ? 14 : 18);
        l.setContentDescription(label);
        wire(l, r, 1.12f);
        l.setLongClickable(true);
        l.setOnLongClickListener(menuAt(-1));
        return l;
    }

    /** Makes a view selectable: zoom and ring on focus, click (deferred in the dock, see BURST_GAP_MS). */
    public void wire(final View v, final Runnable r, final float scale) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                if (model.isMoving()) return;
                if (isInDock(x)) {
                    // in the dock: wait a moment, a burst of OK presses counts as a long press
                    if (pendingClick != null) h.removeCallbacks(pendingClick);
                    pendingClick = r;
                    h.postDelayed(r, BURST_GAP_MS);
                } else {
                    r.run();
                }
            }
        });
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View x, boolean has) {
                x.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                        .translationY(has ? -ui.dp(6) : 0).translationZ(has ? ui.dp(12) : 0)
                        .setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
                int radius = x.getTag() instanceof Integer ? (Integer) x.getTag() : 14;
                x.setForeground(has ? ui.ring(radius, model.isMoving() ? ACCENT : WHITE_RING, model.isMoving()) : null);
            }
        });
    }
}
