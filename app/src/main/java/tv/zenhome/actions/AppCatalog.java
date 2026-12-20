package tv.zenhome.actions;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import tv.zenhome.web.Json;

/** Launchable apps as JSON for the web panel. */
public final class AppCatalog {

    private AppCatalog() {}

    public static String json(Context c) {
        PackageManager pm = c.getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String p = ri.activityInfo.packageName;
                if (!map.containsKey(p) && !p.equals(c.getPackageName())) map.put(p, ri);
            }
        }
        // label computed once per app (loadLabel reads the app's resources: costly)
        final List<String[]> rows = new ArrayList<>();   // {label, package}
        for (ResolveInfo ri : map.values()) {
            rows.add(new String[]{ri.loadLabel(pm).toString(), ri.activityInfo.packageName});
        }
        Collections.sort(rows, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                return a[0].compareToIgnoreCase(b[0]);
            }
        });
        StringBuilder sb = new StringBuilder("{\"ok\":true,\"apps\":[");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(',');
            String pkg = rows.get(i)[1];
            String ver = "";
            boolean play = false;
            try {
                String v = pm.getPackageInfo(pkg, 0).versionName;
                if (v != null) ver = v;
                play = AppLauncher.PLAY_STORE.equals(pm.getInstallerPackageName(pkg));
            } catch (PackageManager.NameNotFoundException ignored) {
                // app uninstalled between the listing and the read: empty version
            }
            sb.append("{\"pkg\":").append(Json.quote(pkg))
                    .append(",\"label\":").append(Json.quote(rows.get(i)[0]))
                    .append(",\"ver\":").append(Json.quote(ver))
                    .append(",\"play\":").append(play)
                    .append(",\"protected\":").append(AppLauncher.isProtected(c, pkg)).append('}');
        }
        return sb.append("]}").toString();
    }
}
