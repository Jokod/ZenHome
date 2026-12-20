package tv.zenhome.config;

import static org.junit.Assert.assertEquals;

import android.content.pm.PackageInfo;
import android.os.Build;

import org.junit.Test;
import org.robolectric.Shadows;

public class AppInfoTest extends ConfigTestBase {

    private void installVersion(String versionName) {
        PackageInfo pi = new PackageInfo();
        pi.packageName = app.getPackageName();
        pi.versionName = versionName;
        pi.versionCode = 16;
        Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
    }

    @Test
    public void versionComesFromThePackageInfo() {
        installVersion("9.9");
        assertEquals("9.9 (16)", AppInfo.version(app));
    }

    @Test
    public void versionIsEmptyWhenMissingOrUnreadable() {
        installVersion(null);
        assertEquals("", AppInfo.version(app));
        assertEquals("", AppInfo.version(broken(app)));
    }

    @Test
    public void deviceNameFallsBackToTheModel() {
        assertEquals(Build.MODEL.trim(), AppInfo.deviceName(app));                // setting absent
        for (String useless : new String[] {"", "   ", "null"}) {
            GlobalSettings.put(app, "device_name", useless);
            assertEquals(useless, Build.MODEL.trim(), AppInfo.deviceName(app));
        }
        GlobalSettings.put(app, "device_name", "  Salon ");
        assertEquals("Salon", AppInfo.deviceName(app));
    }
}
