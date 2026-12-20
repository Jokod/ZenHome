package tv.zenhome;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;

import tv.zenhome.actions.AppLauncher;
import tv.zenhome.config.AppInfo;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.PinStore;
import tv.zenhome.config.SnapshotStore;
import tv.zenhome.safe.CrashGuard;
import tv.zenhome.safe.SafeHome;
import tv.zenhome.ui.AppGrid;
import tv.zenhome.ui.DockGeometry;
import tv.zenhome.ui.DockModel;
import tv.zenhome.ui.DockView;
import tv.zenhome.ui.Editor;
import tv.zenhome.ui.Fonts;
import tv.zenhome.ui.OkGesture;
import tv.zenhome.ui.Overlays;
import tv.zenhome.ui.Ui;
import tv.zenhome.ui.WallpaperController;

/**
 * Zen Home: a minimalist Android TV home screen, Apple TV style.
 * Full-screen rotating photo + clock + customizable app dock.
 *
 * Customization on the TV itself: long press on OK (or the Menu key) on a dock app
 *   -> move, replace, remove, add, 4/6/8-app layout, title.
 *
 * Settings pushed by the kit (adb), applied when zenhome_rev changes:
 *   settings put global zenhome_rev         <timestamp>
 *   settings put global zenhome_title_mode  device | none | custom
 *   settings put global zenhome_title_b64   <title in UTF-8 base64>   (if custom)
 *   settings put global zenhome_layout      4 | 6 | 8
 *   settings put global zenhome_dock        com.netflix.ninja,com.google.android.youtube.tv,...
 *   settings put global zenhome_interval    60   (seconds between two photos)
 * Custom photos: app storage (Android/data/tv.zenhome/...) or /sdcard/ZenHome/ via the ADB kit.
 *
 * Local web panel: http://IP:8080 (PIN shown at the bottom left).
 */
public class Home extends Activity implements DockView.Actions, AppGrid.Host {

    final Handler h = new Handler();
    Ui ui;
    DockModel model;
    WallpaperController walls;
    DockView dockView;
    Overlays overlays;
    AppGrid grid;
    Editor editor;
    OkGesture okGesture;
    FrameLayout root;
    TextView clock, date, titleView, hintView, webHint;

    final BroadcastReceiver reloadRx = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (model.isMoving() || !overlays.isEmpty()) return;
            h.post(new Runnable() { @Override public void run() { reload(); } });
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // 1) the update channel (web panel) starts before anything else
        WebServerService.ensure(this);
        // 2) crash loop detected: safe mode (minimal screen), nothing else is loaded
        if (CrashGuard.begin(this)) {
            Intent safe = new Intent(this, SafeHome.class);
            safe.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(safe);
            finish();
            return;
        }
        Typeface[] fonts = Fonts.load(Fonts.assets(getAssets()));
        ui = new Ui(this, Ui.densityOf(getResources().getDisplayMetrics()), fonts);
        model = new DockModel(this);
        PinStore.get(this);
        model.loadOrDefaults();   // missing or corrupt config: defaults, never a crash
        SnapshotStore.ensureFactory(this);
        registerReceiver(reloadRx, new IntentFilter(AppInfo.ACTION_RELOAD));

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setClipChildren(false);
        FrameLayout wallLayer = new FrameLayout(this);
        walls = new WallpaperController(this, h, wallLayer, WallpaperController.assets(getAssets()),
                Executors.newSingleThreadExecutor());
        walls.loadInterval();
        root.addView(wallLayer, new FrameLayout.LayoutParams(-1, -1));

        View top = new View(this);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x8C000000, 0x00000000}));
        root.addView(top, new FrameLayout.LayoutParams(-1, ui.dp(200), Gravity.TOP));
        View bot = new View(this);
        bot.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0x99000000, 0x00000000}));
        root.addView(bot, new FrameLayout.LayoutParams(-1, ui.dp(340), Gravity.BOTTOM));

        titleView = ui.text("", 26, ui.med, 0xFFFFFFFF);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setMaxWidth(ui.dp(820));
        FrameLayout.LayoutParams lpT = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        lpT.setMargins(ui.dp(56), ui.dp(38), 0, 0);
        root.addView(titleView, lpT);
        applyTitle();

        LinearLayout cl = new LinearLayout(this);
        cl.setOrientation(LinearLayout.VERTICAL);
        cl.setGravity(Gravity.END);
        clock = ui.text("", 40, ui.light, 0xFFFFFFFF);
        date = ui.text("", 15, ui.reg, 0xE6FFFFFF);
        cl.addView(clock);
        cl.addView(date);
        FrameLayout.LayoutParams lpC = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lpC.setMargins(0, ui.dp(26), ui.dp(56), 0);
        root.addView(cl, lpC);

        // Hint shown while moving a tile
        hintView = ui.text("", 13, ui.med, 0xFFFFFFFF);
        hintView.setBackground(ui.rounded(16, 0xB3101216));
        hintView.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        hintView.setVisibility(View.GONE);
        FrameLayout.LayoutParams lpH = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lpH.setMargins(0, 0, 0, ui.dp(DockGeometry.hintMargin(model.layout)));
        root.addView(hintView, lpH);

        dockView = new DockView(ui, model, h, this, hintView);
        overlays = new Overlays(ui, root, new Runnable() {
            @Override public void run() { dockView.focusFirst(); }
        });
        grid = new AppGrid(ui, model, dockView, overlays, this);
        editor = new Editor(this, ui, model, dockView, overlays, grid, hintView, new Runnable() {
            @Override public void run() { applyTitle(); }
        });
        okGesture = new OkGesture(dockView, this);
        FrameLayout.LayoutParams lpD = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lpD.setMargins(0, 0, 0, ui.dp(46));
        root.addView(dockView.view(), lpD);
        dockView.build(0);

        webHint = ui.text("", 11, ui.reg, 0x99FFFFFF);
        webHint.setShadowLayer(0, 0, 0, 0);
        FrameLayout.LayoutParams lpW = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lpW.setMargins(ui.dp(24), 0, 0, ui.dp(18));
        root.addView(webHint, lpW);
        updateWebHint();
        h.postDelayed(hintRetry, 2500);

        setContentView(root);
        walls.load();
        walls.show(true);
    }

    final Runnable hintRetry = new Runnable() {
        @Override public void run() { updateWebHint(); }
    };

    /** The TV's local network address, empty if none (overridable in tests). */
    String localIp() { return NetUtil.localIpv4(); }

    void updateWebHint() {
        String ip = localIp();
        String pin = PinStore.get(this);
        h.removeCallbacks(hintRetry);
        if (ip.isEmpty()) {
            webHint.setText("http://TV:" + AppInfo.PORT + "  ·  PIN " + pin);
            h.postDelayed(hintRetry, 5000);   // Wi-Fi may not be ready yet: retry
        } else {
            webHint.setText("http://" + ip + ":" + AppInfo.PORT + "  ·  PIN " + pin);
        }
    }

    void applyTitle() {
        String s = model.title();
        titleView.setText(s);
        titleView.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Re-reads the configuration (kit, web panel) and redraws; if it is unusable, the screen stays as is. */
    void reload() {
        try {
            model.load();
            applyTitle();
            dockView.build(0);
            walls.load();
            walls.show(true);
            updateWebHint();
        } catch (RuntimeException e) {
            Log.w("ZenHome", "reload config failed", e);
        }
    }

    // ---- DockView.Actions and AppGrid.Host ----

    @Override public void launch(String pkg) {
        Intent i = AppLauncher.launchIntent(this, pkg);
        if (i == null) {
            toast(ui.t("app_not_found"));
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            toast(ui.t("cannot_open"));
        }
    }

    @Override public void showTileMenu(int index) { editor.showTileMenu(index); }

    @Override public void pickAppToAdd() { editor.pickAppToAdd(); }

    @Override public void showAllApps() { grid.show(null); }

    @Override public void addToDock(String pkg) { editor.addToDock(pkg); }

    @Override public void chooseSlotFor(String pkg) { editor.chooseSlotFor(pkg); }

    @Override public void openInput(String[] input) {
        try {
            AppLauncher.openInput(this, input);
        } catch (RuntimeException e) {
            toast(ui.t("cannot_open"));
        }
    }

    @Override public void openSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            toast(ui.t("settings_unavailable"));
        }
    }

    /** The system inputs menu if there is one, otherwise the brand's TV app. */
    void openInputs() {
        try {
            AppLauncher.openInputs(this);
        } catch (RuntimeException e) {
            toast(ui.t("no_inputs"));
        }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---- keys ----

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (model.isMoving()) {
            editor.onMoveKey(e);
            return true;          // key releases during a move are ignored
        }
        if (OkGesture.isOk(e.getKeyCode()) && okGesture.handle(e, getCurrentFocus(), overlays.isEmpty())) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) {      // the home screen never closes
            overlays.closeTop();
            return true;
        }
        // Source / TV key: on some TVs only the stock launcher handled it
        if ((code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV) && overlays.isEmpty() && !model.isMoving()) {
            openInputs();
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (!overlays.isEmpty()) return true;
            View f = getCurrentFocus();
            showTileMenu(f != null ? dockView.indexOf(f) : -1);
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public void onBackPressed() { overlays.closeTop(); }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // Home key: close everything that is open
        if (model.isMoving()) editor.endMove();
        overlays.closeAll();
        dockView.focusFirst();
    }

    // ---- clock and lifecycle ----

    final Runnable tick = new Runnable() {
        @Override public void run() {
            Date n = new Date();
            clock.setText(DateFormat.is24HourFormat(Home.this) ? DateFormat.format("HH:mm", n) : DateFormat.format("h:mm", n));
            Locale loc = Locale.getDefault();
            String d = new SimpleDateFormat(ui.t("date_pattern"), loc).format(n);
            date.setText(d.substring(0, 1).toUpperCase(loc) + d.substring(1));
            h.postDelayed(this, 15_000);
        }
    };

    final Runnable stable = new Runnable() {
        @Override public void run() { CrashGuard.markStable(Home.this); }
    };

    @Override
    protected void onResume() {
        super.onResume();
        WebServerService.ensure(this);
        // the kit / web panel may have changed the configuration while the launcher was in the background
        if (model.kitChanged() && !model.isMoving() && overlays.isEmpty()) reload();
        walls.loadInterval();
        h.removeCallbacksAndMessages(null);
        updateWebHint();                       // after the cleanup: without a network it reschedules itself
        h.post(tick);
        walls.startRotation();
        h.postDelayed(stable, CrashGuard.STABLE_MS);   // held for 10 s: the failure counter restarts from zero
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacksAndMessages(null);   // nothing runs while another app is open
        CrashGuard.markStable(this);          // onResume completed: this is not a startup crash
    }

    @Override
    protected void onStop() {
        super.onStop();
        walls.release();                      // free the photo memory while a video is playing
    }

    @Override
    protected void onStart() {
        super.onStart();
        walls.restore();
    }

    @Override
    protected void onDestroy() {
        if (walls != null) {                  // null if the launcher closed right away (safe mode)
            unregisterReceiver(reloadRx);
            walls.close();
        }
        super.onDestroy();
    }
}
