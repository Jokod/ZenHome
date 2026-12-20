package tv.zenhome.config;

import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;

import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** Simulated Android context for configuration tests. */
@RunWith(RobolectricTestRunner.class)
public abstract class ConfigTestBase {

    protected final Application app = RuntimeEnvironment.getApplication();

    /** Context whose system accesses throw an exception. */
    protected static Context broken(final Context base) {
        return new ContextWrapper(base) {
            @Override public android.content.ContentResolver getContentResolver() { throw new SecurityException("refused"); }
            @Override public android.content.pm.PackageManager getPackageManager() { throw new IllegalStateException("refused"); }
        };
    }
}
