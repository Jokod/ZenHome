package tv.zenhome.safe;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import tv.zenhome.Home;
import tv.zenhome.config.AppInfo;
import tv.zenhome.actions.AppLauncher;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.PinStore;

/**
 * Minimal safe-mode home screen: plain Android views, no font, no image, no configuration.
 * Shows how to send a fix and lets the user launch apps.
 * The web server (WebServerService) runs independently: APK upload stays possible.
 */
public class SafeHome extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(buildContent());
    }

    @Override
    public void onBackPressed() {
        // no previous screen: this is the home screen
    }

    private View buildContent() {
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(32 * d);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(t("Zen Home : mode sans échec", "Zen Home: safe mode"));
        title.setTextSize(26);
        title.setTextColor(Color.WHITE);
        col.addView(title);

        TextView msg = new TextView(this);
        msg.setText(message(NetUtil.localIpv4(), pinOrBlank(this)));
        msg.setTextSize(16);
        msg.setTextColor(0xFFCCCCCC);
        msg.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(msg);

        Button retry = button(t("Réessayer le mode normal", "Try normal mode again"));
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { retryNormalMode(); }
        });
        col.addView(retry);

        Button settings = button(t("Réglages de la TV", "TV settings"));
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
        col.addView(settings);

        TextView apps = new TextView(this);
        apps.setText(t("Vos applis", "Your apps"));
        apps.setTextSize(18);
        apps.setTextColor(Color.WHITE);
        apps.setPadding(0, pad / 2, 0, pad / 4);
        col.addView(apps);

        for (final AppEntry a : listApps(getPackageManager(), getPackageName())) {
            Button bt = button(a.label);
            bt.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { launch(a.pkg); }
            });
            col.addView(bt);
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        sv.setFillViewport(true);
        sv.addView(col);
        retry.requestFocus();
        return sv;
    }

    private Button button(String label) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setAllCaps(false);
        bt.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        bt.setFocusable(true);
        return bt;
    }

    private void retryNormalMode() {
        CrashGuard.leaveSafeMode(this);
        Intent i = new Intent(this, Home.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }

    private void openSettings() {
        Intent i = new Intent(Settings.ACTION_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private void launch(String pkg) {
        Intent i = AppLauncher.launchIntent(this, pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    static final class AppEntry {
        final String pkg;
        final String label;
        AppEntry(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    /** Launchable apps (TV then phone), without Zen Home, sorted by label (computed once). */
    static List<AppEntry> listApps(PackageManager pm, String ownPackage) {
        LinkedHashMap<String, AppEntry> map = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (p.equals(ownPackage) || map.containsKey(p)) continue;
                map.put(p, new AppEntry(p, String.valueOf(ri.loadLabel(pm))));
            }
        }
        List<AppEntry> list = new ArrayList<>(map.values());
        Collections.sort(list, new Comparator<AppEntry>() {
            public int compare(AppEntry a, AppEntry b) { return a.label.compareToIgnoreCase(b.label); }
        });
        return list;
    }

    static boolean isFrench() {
        return "fr".equals(Locale.getDefault().getLanguage());
    }

    static String t(String fr, String en) {
        return isFrench() ? fr : en;
    }

    static String message(String ip, String pin) {
        boolean fr = isFrench();
        String head = fr
                ? "Zen Home a planté plusieurs fois au démarrage : il s’est lancé avec le strict minimum. Vos réglages ne sont pas touchés.\n\n"
                : "Zen Home crashed several times at startup, so it started with the bare minimum. Your settings are untouched.\n\n";
        String where = (ip == null || ip.isEmpty()) ? "" : "http://" + ip + ":" + AppInfo.PORT;
        String how;
        if (fr) {
            how = (where.isEmpty() ? "Envoyez un correctif depuis le panneau web (PIN " + pin + ", onglet Applis)"
                    : "Envoyez un correctif depuis votre ordinateur ou votre téléphone : ouvrez " + where
                    + " et entrez le PIN " + pin + " (onglet Applis)")
                    + ", ou lancez : adb install -r ZenHome.apk\n\nLe mode normal revient tout seul quand une nouvelle version est installée.";
        } else {
            how = (where.isEmpty() ? "Send a fix from the web panel (PIN " + pin + ", Apps tab)"
                    : "Send a fix from your computer or phone: open " + where + " and enter PIN " + pin + " (Apps tab)")
                    + ", or run: adb install -r ZenHome.apk\n\nThe normal mode comes back by itself when a new version is installed.";
        }
        return head + how;
    }

    static String pinOrBlank(Context c) {
        try {
            return PinStore.get(c);
        } catch (Throwable t) {
            return "----";
        }
    }
}
