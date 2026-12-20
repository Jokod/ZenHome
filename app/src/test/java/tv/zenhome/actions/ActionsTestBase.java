package tv.zenhome.actions;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;

import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

/** Simulated Android context with apps installable on demand. */
@RunWith(RobolectricTestRunner.class)
public abstract class ActionsTestBase {

    protected final Application app = RuntimeEnvironment.getApplication();

    protected ShadowPackageManager pm() {
        return Shadows.shadowOf(app.getPackageManager());
    }

    protected PackageInfo install(String pkg, boolean enabled, String versionName) {
        PackageInfo pi = new PackageInfo();
        pi.packageName = pkg;
        pi.versionName = versionName;
        pi.applicationInfo = new ApplicationInfo();
        pi.applicationInfo.packageName = pkg;
        pi.applicationInfo.enabled = enabled;
        pi.applicationInfo.nonLocalizedLabel = pkg;
        pm().installPackage(pi);
        return pi;
    }

    protected ResolveInfo activity(String pkg, String label) {
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = pkg;
        ri.activityInfo.name = pkg + ".Main";
        ri.activityInfo.applicationInfo = new ApplicationInfo();
        ri.activityInfo.applicationInfo.packageName = pkg;
        ri.nonLocalizedLabel = label;
        return ri;
    }

    /** Makes the app appear in a launch category's list (with or without a package filter). */
    protected void listed(String pkg, String category, String label) {
        Intent withPackage = new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(pkg);
        pm().addResolveInfoForIntent(withPackage, activity(pkg, label));
        Intent any = new Intent(Intent.ACTION_MAIN).addCategory(category);
        pm().addResolveInfoForIntent(any, activity(pkg, label));
    }

    /** An app installed, enabled and launchable from the TV. */
    protected void installLaunchable(String pkg) {
        install(pkg, true, "1.0");
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setPackage(pkg);
        pm().addResolveInfoForIntent(i, activity(pkg, pkg));
    }

    protected static Context failingStarts(Context base, final RuntimeException error) {
        return new ContextWrapper(base) {
            @Override public void startActivity(Intent intent) { throw error; }
        };
    }

    protected static boolean sameComponent(Intent i, String pkg, String cls) {
        ComponentName c = i.getComponent();
        return c != null && pkg.equals(c.getPackageName()) && cls.equals(c.getClassName());
    }
}
