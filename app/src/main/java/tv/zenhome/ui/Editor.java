package tv.zenhome.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import tv.zenhome.config.AppInfo;

/**
 * Home edit mode (long press on OK, or the Menu key): move, replace, remove, add an app,
 * change the layout (4, 6 or 8) and the title.
 */
public final class Editor {

    private final Activity activity;
    private final Ui ui;
    private final DockModel model;
    private final DockView dockView;
    private final Overlays overlays;
    private final AppGrid grid;
    private final TextView hint;
    private final Runnable applyTitle;

    public Editor(Activity activity, Ui ui, DockModel model, DockView dockView, Overlays overlays, AppGrid grid,
                  TextView hint, Runnable applyTitle) {
        this.activity = activity;
        this.ui = ui;
        this.model = model;
        this.dockView = dockView;
        this.overlays = overlays;
        this.grid = grid;
        this.hint = hint;
        this.applyTitle = applyTitle;
    }

    /** Menu of a tile (index >= 0) or of the home screen (index -1). */
    public void showTileMenu(final int index) {
        if (model.isMoving() || !overlays.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        String header;
        if (index >= 0 && index < model.pkgs.size()) {
            header = ui.appLabel(model.pkgs.get(index));
            if (model.pkgs.size() > 1) {
                labels.add(ui.t("tile_move"));
                actions.add(new Runnable() { @Override public void run() { startMove(index); } });
            }
            labels.add(ui.t("tile_replace"));
            actions.add(new Runnable() { @Override public void run() { pickAppToReplace(index); } });
            labels.add(ui.t("tile_remove"));
            actions.add(new Runnable() {
                @Override public void run() {
                    model.pkgs.remove(index);
                    model.save();
                    dockView.build(Math.max(0, index - 1));
                }
            });
        } else {
            header = ui.t("home_screen");
        }
        if (model.pkgs.size() < model.layout) {
            labels.add(ui.t("add_app"));
            actions.add(new Runnable() { @Override public void run() { pickAppToAdd(); } });
        }
        labels.add(ui.t("layout_current", model.layout));
        actions.add(new Runnable() { @Override public void run() { showLayoutMenu(); } });
        labels.add(ui.t("change_title"));
        actions.add(new Runnable() { @Override public void run() { editTitle(); } });
        overlays.showMenu(header, labels, actions);
    }

    void showLayoutMenu() {
        final int[] opts = {4, 6, 8};
        String[] desc = {ui.t("layout_4"), ui.t("layout_6"), ui.t("layout_8")};
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < opts.length; i++) {
            final int n = opts[i];
            labels.add((n == model.layout ? "✓  " : "     ") + desc[i]);
            actions.add(new Runnable() {
                @Override public void run() {
                    model.setLayout(n);
                    dockView.build(0);
                }
            });
        }
        overlays.showMenu(ui.t("layout_title"), labels, actions);
    }

    void editTitle() {
        final EditText et = new EditText(activity);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setText("custom".equals(model.titleMode) ? model.titleText : "");
        et.setHint(AppInfo.deviceName(activity));
        et.setSelection(et.getText().length());
        FrameLayout box = new FrameLayout(activity);
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        box.addView(et);
        new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(ui.t("title_dialog"))
                .setMessage(ui.t("title_hint"))
                .setView(box)
                .setPositiveButton(ui.t("save"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String s = et.getText().toString().trim();
                        model.titleMode = s.isEmpty() ? "device" : "custom";
                        model.titleText = s;
                        model.save();
                        applyTitle.run();
                    }
                })
                .setNeutralButton(ui.t("no_title"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        model.titleMode = "none";
                        model.save();
                        applyTitle.run();
                    }
                })
                .setNegativeButton(ui.t("cancel"), null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface d) { dockView.focusFirst(); }
                })
                .show();
    }

    public void startMove(int index) {
        model.moveIndex = index;
        hint.setText(ui.t("move_hint"));
        hint.setVisibility(View.VISIBLE);
        dockView.build(index);
    }

    public void endMove() {
        model.moveIndex = -1;
        hint.setVisibility(View.GONE);
        model.save();
        dockView.build(dockView.keepIndex(activity.getCurrentFocus()));
    }

    /** Key during a move: left/right (and up/down with 8 apps) swap, OK or Back confirm. */
    public void onMoveKey(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return;
        int c = e.getKeyCode();
        int target;
        int cols = DockGeometry.cols(model.layout);
        if (c == KeyEvent.KEYCODE_DPAD_LEFT) target = model.moveIndex - 1;
        else if (c == KeyEvent.KEYCODE_DPAD_RIGHT) target = model.moveIndex + 1;
        else if (c == KeyEvent.KEYCODE_DPAD_UP && model.layout == 8) target = model.moveIndex - cols;
        else if (c == KeyEvent.KEYCODE_DPAD_DOWN && model.layout == 8) target = model.moveIndex + cols;
        else {
            if (OkGesture.isOk(c) || c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_BUTTON_A) endMove();
            return;
        }
        if (target >= 0 && target < model.pkgs.size()) {
            Collections.swap(model.pkgs, model.moveIndex, target);
            model.moveIndex = target;
            dockView.build(target);
        }
    }

    public void pickAppToAdd() {
        grid.show(new AppGrid.Picker() {
            @Override public void picked(String pkg) {
                model.pkgs.remove(pkg);
                if (model.pkgs.size() >= model.layout) return;
                addToDock(pkg);
            }
        });
    }

    /** Appends the app to the dock and selects it. */
    public void addToDock(String pkg) {
        model.pkgs.add(pkg);
        model.save();
        dockView.build(model.pkgs.indexOf(pkg));
    }

    void pickAppToReplace(final int index) {
        grid.show(new AppGrid.Picker() {
            @Override public void picked(String pkg) {
                if (index >= model.pkgs.size()) return;
                int existing = model.pkgs.indexOf(pkg);
                if (existing >= 0 && existing != index) Collections.swap(model.pkgs, existing, index);
                else model.pkgs.set(index, pkg);
                model.save();
                dockView.build(index);
            }
        });
    }

    /** Full dock: choose which app {@code pkg} replaces. */
    public void chooseSlotFor(final String pkg) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < model.pkgs.size(); i++) {
            final int idx = i;
            labels.add(ui.t("replace_named", ui.appLabel(model.pkgs.get(i))));
            actions.add(new Runnable() {
                @Override public void run() {
                    model.pkgs.set(idx, pkg);
                    model.save();
                    dockView.build(idx);
                }
            });
        }
        overlays.showMenu(ui.appLabel(pkg), labels, actions);
    }
}
