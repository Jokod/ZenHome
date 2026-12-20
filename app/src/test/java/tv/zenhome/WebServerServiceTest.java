package tv.zenhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Service;
import android.content.ContextWrapper;
import android.content.Intent;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
public class WebServerServiceTest {

    private final Application app = RuntimeEnvironment.getApplication();
    private ServiceController<WebServerService> first, second;

    @After
    public void stopAll() {
        if (second != null) second.destroy();
        if (first != null) first.destroy();
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 28);
    }

    @Test
    public void ensureAsksTheSystemToStartTheService() {
        WebServerService.ensure(app);
        Intent i = shadowOf(app).getNextStartedService();
        assertEquals(WebServerService.class.getName(), i.getComponent().getClassName());
    }

    @Test
    public void ensureToleratesARefusedStart() {
        WebServerService.ensure(new ContextWrapper(app) {
            @Override public android.content.ComponentName startService(Intent service) {
                throw new IllegalStateException("app in the background");
            }
        });
    }

    @Test
    public void startsTheServerOnceAndKeepsItRunning() {
        first = Robolectric.buildService(WebServerService.class).create();
        assertEquals(Service.START_STICKY, first.get().onStartCommand(new Intent(), 0, 1));
        assertTrue(WebServerService.isRunning());
        assertEquals(Service.START_STICKY, first.get().onStartCommand(new Intent(), 0, 2));   // already started
        assertNull(first.get().onBind(new Intent()));
        assertEquals(WebServerService.ACTION_STARTED, shadowOf(app).getBroadcastIntents().get(0).getAction());
        first.destroy();
        first = null;
        assertFalse(WebServerService.isRunning());
    }

    @Test
    public void aBusyPortStopsTheServiceInsteadOfCrashing() {
        first = Robolectric.buildService(WebServerService.class).create();
        first.get().onStartCommand(new Intent(), 0, 1);
        second = Robolectric.buildService(WebServerService.class).create();
        assertEquals(Service.START_NOT_STICKY, second.get().onStartCommand(new Intent(), 0, 1));
        assertFalse(WebServerService.isRunning());
        assertEquals(Service.START_NOT_STICKY, second.get().onStartCommand(new Intent(), 0, 2));   // retry: the previous attempt is closed
        second.destroy();                                  // no active server: nothing to stop
        second = null;
    }

    /** Service whose MQTT fails on start and on stop. */
    public static class BrokenMqtt extends WebServerService {
        @Override void mqttEnsure() { throw new IllegalStateException("mqtt broken"); }
        @Override void mqttStop() { throw new IllegalStateException("mqtt broken"); }
    }

    @Test
    public void aMqttFailureNeverStopsTheWebServer() {
        ServiceController<BrokenMqtt> c = Robolectric.buildService(BrokenMqtt.class).create();
        assertEquals(Service.START_STICKY, c.get().onStartCommand(new Intent(), 0, 1));
        assertTrue(WebServerService.isRunning());
        assertEquals(WebServerService.ACTION_STARTED, shadowOf(app).getBroadcastIntents().get(0).getAction());
        c.destroy();                                       // MQTT stop fails too: the server is closed anyway
        assertFalse(WebServerService.isRunning());
    }

    /** Service whose network address is chosen by the test. */
    public static class NoNetwork extends WebServerService {
        static String ip = "";
        @Override String localIp() { return ip; }
    }

    @Test
    public void theNotificationAdaptsToTheNetworkAndTheAndroidVersion() {
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 22);
        ServiceController<NoNetwork> c = Robolectric.buildService(NoNetwork.class).create();
        NoNetwork.ip = "";
        c.get().startAsForeground();
        NoNetwork.ip = "192.168.1.9";
        c.get().startAsForeground();
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class, "SDK_INT", 28);
        c.get().startAsForeground();
        c.destroy();
    }

    @Test
    public void theRealAddressLookupNeverFails() {
        assertTrue(new WebServerService().localIp() != null);
    }

    @Test
    public void aRefusedNotificationDoesNotStopTheService() {
        new WebServerService().startAsForeground();         // unattached service: the notification fails, without an exception
    }

    @Test
    public void stopsTheServerOnDestroyAndWorksWithoutOne() {
        ServiceController<WebServerService> c = Robolectric.buildService(WebServerService.class).create();
        c.destroy();                                        // never started
        assertFalse(WebServerService.isRunning());
    }
}
