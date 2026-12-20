package tv.zenhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

@RunWith(RobolectricTestRunner.class)
public class BootReceiverTest {

    private final Application app = RuntimeEnvironment.getApplication();

    private Intent started(String action) {
        new BootReceiver().onReceive(app, action == null ? null : new Intent(action));
        return Shadows.shadowOf(app).getNextStartedService();
    }

    @Test
    public void startsTheWebServerOnBootAndAfterAnUpdate() {
        for (String action : new String[] {Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                "android.intent.action.QUICKBOOT_POWERON"}) {
            Intent i = started(action);
            assertEquals(action, WebServerService.class.getName(), i.getComponent().getClassName());
        }
    }

    @Test
    public void ignoresEverythingElse() {
        assertNull(started("android.intent.action.SOMETHING_ELSE"));
        assertNull(started(null));
        new BootReceiver().onReceive(app, new Intent());           // no action
        assertNull(Shadows.shadowOf(app).getNextStartedService());
    }
}
