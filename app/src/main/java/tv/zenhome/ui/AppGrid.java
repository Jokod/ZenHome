package tv.zenhome.ui;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Full-screen list of all apps: to open one, or to pick one (dock). */
public final class AppGrid {

    /** Receives the chosen app. */
    public interface Picker {
        void picked(String pkg);
    }

    /** What the list asks of the home screen. */
    public interface Host {
        void launch(String pkg);
        void addToDock(String pkg);
        void chooseSlotFor(String pkg);
    }

    private final Ui ui;
    private final DockModel model;
    private final DockView dockView;
    private final Overlays overlays;
    private final Host host;

    public AppGrid(Ui ui, DockModel model, DockView dockView, Overlays overlays, Host host) {
        this.ui = ui;
        this.model = model;
        this.dockView = dockView;
        this.overlays = overlays;
        this.host = host;
    }

    /** picker == null: opens the app; otherwise hands back the chosen app. */
    public void show(final Picker picker) {
        final PackageManager pm = ui.ctx.getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (!map.containsKey(p) && !p.equals(ui.ctx.getPackageName())) map.put(p, ri);
            }
        }
        List<ResolveInfo> list = new ArrayList<>(map.values());
        // loadLabel is a PackageManager lookup: do it once per app, not once per comparison
        final Map<ResolveInfo, String> labels = new HashMap<>();
        for (ResolveInfo ri : list) labels.put(ri, ri.loadLabel(pm).toString());
        Collections.sort(list, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return labels.get(a).compareToIgnoreCase(labels.get(b));
            }
        });
        final FrameLayout ov = new FrameLayout(ui.ctx);
        ov.setBackgroundColor(0xF0101216);
        ov.setClickable(true);
        ScrollView sv = new ScrollView(ui.ctx);
        sv.setClipChildren(false);
        GridLayout g = new GridLayout(ui.ctx);
        g.setColumnCount(5);
        g.setPadding(ui.dp(60), ui.dp(90), ui.dp(60), ui.dp(60));
        g.setClipChildren(false);
        g.setClipToPadding(false);
        View first = null;
        for (ResolveInfo ri : list) {
            View cell = cell(ri, labels.get(ri), pm, ov, picker);
            g.addView(cell, cellParams());
            if (first == null) first = cell;
        }
        TextView hdr = ui.text(ui.t(picker == null ? "all_apps_title" : "choose_app"), 22, ui.med, 0xFFFFFFFF);
        FrameLayout.LayoutParams lh = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        lh.setMargins(ui.dp(70), ui.dp(30), 0, 0);
        if (picker == null) {
            TextView tip = ui.text(ui.t("longpress_tip"), 11, ui.reg, 0x99FFFFFF);
            FrameLayout.LayoutParams lt = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            lt.setMargins(0, ui.dp(40), ui.dp(70), 0);
            ov.addView(tip, lt);
        }
        sv.addView(g);
        ov.addView(sv, 0, new FrameLayout.LayoutParams(-1, -1));
        ov.addView(hdr, lh);
        overlays.open(ov, first);
    }

    private GridLayout.LayoutParams cellParams() {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.setMargins(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        return lp;
    }

    private View cell(ResolveInfo ri, String label, PackageManager pm, final FrameLayout ov, final Picker picker) {
        final String pkg = ri.activityInfo.packageName;
        LinearLayout cell = new LinearLayout(ui.ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        Drawable ban = ri.activityInfo.loadBanner(pm);
        if (ban == null) ban = ri.loadIcon(pm);
        ImageView iv = new ImageView(ui.ctx);
        iv.setImageDrawable(ban);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cell.addView(iv, new LinearLayout.LayoutParams(ui.dp(150), ui.dp(84)));
        TextView tv = ui.text(label, 11, ui.reg, 0xFFFFFFFF);
        tv.setPadding(0, ui.dp(6), 0, 0);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(tv, new LinearLayout.LayoutParams(ui.dp(150), -2));
        cell.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        cell.setBackground(ui.rounded(14, 0x14FFFFFF));
        cell.setTag(14);
        dockView.wire(cell, new Runnable() {
            @Override public void run() {
                overlays.close(ov, picker == null);
                if (picker != null) picker.picked(pkg);
                else host.launch(pkg);
            }
        }, 1.08f);
        if (picker == null) {
            cell.setLongClickable(true);
            cell.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    showActions(ov, pkg);
                    return true;
                }
            });
        }
        return cell;
    }

    /** Menu of a long press on a list app: open, add to the dock or replace a slot. */
    private void showActions(final FrameLayout ov, final String pkg) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(ui.t("open"));
        actions.add(new Runnable() {
            @Override public void run() {
                overlays.close(ov, false);
                host.launch(pkg);
            }
        });
        boolean inDock = model.pkgs.contains(pkg);
        if (!inDock && model.pkgs.size() < model.layout) {
            labels.add(ui.t("add_to_dock"));
            actions.add(new Runnable() {
                @Override public void run() {
                    overlays.close(ov, false);
                    host.addToDock(pkg);
                }
            });
        } else if (!inDock) {
            labels.add(ui.t("dock_full"));
            actions.add(new Runnable() {
                @Override public void run() {
                    overlays.close(ov, false);
                    host.chooseSlotFor(pkg);
                }
            });
        }
        overlays.showMenu(ui.appLabel(pkg), labels, actions);
    }
}
