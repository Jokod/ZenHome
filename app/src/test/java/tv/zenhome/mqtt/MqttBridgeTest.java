package tv.zenhome.mqtt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.provider.Settings;

import org.junit.Before;
import org.robolectric.util.ReflectionHelpers;
import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import tv.zenhome.actions.ActionsTestBase;
import tv.zenhome.config.MqttConfig;

public class MqttBridgeTest extends ActionsTestBase {

    private FakeEnv env;
    private FakeClient client;
    private MqttBridge bridge;
    private int created;

    @Before
    public void setUp() {
        env = new FakeEnv();
        client = new FakeClient();
        bridge = new MqttBridge(app, new MqttBridge.Factory() {
            @Override public MqttClient create() {
                created++;
                return client;
            }
        }, env);
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ANDROID_ID, "AB-12");
        MqttConfig.apply(app, Boolean.FALSE, "broker.lan", 1884, "u", "p", Boolean.TRUE, null);
    }

    private void enable() {
        MqttConfig.apply(app, Boolean.TRUE, null, null, null, null, null, null);
        env.spawned.clear();     // apply() already restarted the bridge and spawned a fake thread: start clean
        env.names.clear();
    }

    private void runWorker() {
        env.spawned.get(env.spawned.size() - 1).run();
    }

    @Test
    public void ensureDoesNothingWhenMqttIsOff() {
        bridge.ensure();
        assertEquals(0, env.spawned.size());
        assertFalse(bridge.isConnected());
        assertEquals("", bridge.lastError());
    }

    @Test
    public void ensureStartsOneWorkerAndRestartReplacesIt() {
        enable();
        bridge.ensure();
        bridge.ensure();                                  // already running: no duplicate
        assertEquals(1, env.spawned.size());
        assertEquals("zen-mqtt-bridge", env.names.get(0));
        bridge.restart();                                 // the old generation is stale: a new thread starts
        assertEquals(2, env.spawned.size());
    }

    @Test
    public void restartWithMqttOffStartsNothing() {
        bridge.restart();
        assertEquals(0, env.spawned.size());
    }

    @Test
    public void connectsSubscribesPublishesAndPingsUntilStopped() {
        enable();
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() {
                if (env.sleeps == 50) bridge.stop();
            }
        };
        runWorker();
        assertEquals("broker.lan", client.host);
        assertEquals(1884, client.port);
        assertEquals("zenhome-ab12", client.clientId);
        assertEquals("u", client.user);
        assertEquals("p", client.pass);
        assertEquals("zenhome/ab12/cmd", client.subscribed.get(0));
        assertTrue(client.topics.contains("zenhome/ab12/state"));
        assertTrue(client.topics.contains("homeassistant/button/zenhome_ab12_home/config"));
        assertEquals(1, client.pings);
        assertEquals(1, client.disconnects);               // stop() closed the link
        assertFalse(bridge.isConnected());
    }

    @Test
    public void theLoopRunsUntilItsWorkerIsReplaced() {
        enable();
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() {
                if (env.sleeps == 2) bridge.restart();       // another thread takes over
            }
        };
        runWorker();                                         // the first thread exits cleanly
        assertEquals(2, env.spawned.size());
    }

    @Test
    public void anEmptyHostIsReportedAndRetried() {
        MqttConfig.apply(app, Boolean.TRUE, "  ", null, null, null, null, null);
        env.spawned.clear();
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() { bridge.stop(); }
        };
        runWorker();
        assertEquals("MQTT host empty", bridge.lastError());
        assertEquals(5000, env.now - 1_000_000L);
        assertEquals(0, created);
    }

    @Test
    public void disablingMqttEndsTheWorker() {
        enable();
        bridge.ensure();
        MqttConfig.apply(app, Boolean.FALSE, null, null, null, null, null, null);
        env.spawned.get(0).run();                           // exits right away
        assertEquals(0, created);
        bridge.ensure();                                    // disabled: stops
        assertFalse(bridge.isConnected());
    }

    @Test
    public void aFailedConnectionIsRecordedAndRetriedAfterFiveSeconds() {
        enable();
        client.connectError = new IOException("refused");
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() {
                if (env.sleeps == 2) bridge.stop();
            }
        };
        runWorker();
        assertEquals("refused", bridge.lastError());
        assertEquals(2, created);
        assertFalse(bridge.isConnected());
    }

    @Test
    public void anErrorWithoutAMessageIsNamedByItsClass() {
        enable();
        client.connectError = new IOException();
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() { bridge.stop(); }
        };
        runWorker();
        assertEquals("IOException", bridge.lastError());
    }

    @Test
    public void aStopDuringTheConnectionClosesTheNewLink() {
        enable();
        client.onConnect = new Runnable() {
            @Override public void run() { bridge.stop(); }
        };
        bridge.ensure();
        runWorker();
        assertEquals(1, client.disconnects);
        assertTrue(client.subscribed.isEmpty());
    }

    @Test
    public void aFailureWhileServingClosesTheClient() {
        enable();
        client.subscribeError = new IOException("sub failed");
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() { bridge.stop(); }
        };
        runWorker();
        assertEquals("sub failed", bridge.lastError());
        assertEquals(1, client.disconnects);
    }

    @Test
    public void aLostLinkLeadsToAReconnection() {
        enable();
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() {
                if (env.sleeps == 1) {
                    client.connected = false;               // the link drops while waiting
                } else if (env.sleeps == 3) {
                    bridge.stop();
                }
            }
        };
        runWorker();
        assertEquals(2, created);
    }

    @Test
    public void anOlderWorkerNeverTouchesTheNewerClient() {
        enable();
        bridge.ensure();
        final FakeClient newer = new FakeClient();
        env.onSleep = new Runnable() {
            @Override public void run() {
                // a restart happened while waiting: another thread already registered its client
                bridge.restart();
                ReflectionHelpers.setField(bridge, "client", newer);
            }
        };
        runWorker();
        assertEquals(2, env.spawned.size());
        assertEquals(0, newer.disconnects);
        assertSame(newer, ReflectionHelpers.getField(bridge, "client"));
    }

    @Test
    public void publishStateSendsTheStatusWhenConnected() {
        enable();
        bridge.publishState();                               // no client: nothing
        bridge.ensure();
        env.onSleep = new Runnable() {
            @Override public void run() {
                if (env.sleeps == 1) {
                    int before = client.topics.size();
                    bridge.publishState();
                    assertEquals(before + 1, client.topics.size());
                    client.publishError = new IOException("write failed");
                    bridge.publishState();
                    assertEquals("write failed", bridge.lastError());
                    client.publishError = new IOException();
                    bridge.publishState();
                    assertEquals("IOException", bridge.lastError());
                    client.publishError = null;
                    client.connected = false;
                    bridge.publishState();                   // link down: nothing is sent
                    assertEquals(before + 1, client.topics.size());
                    bridge.stop();
                }
            }
        };
        runWorker();
    }

    @Test
    public void commandsArriveOnTheMainThreadAndAreRun() {
        bridge.onMessage("zenhome/ab12/cmd", " vol_up ".getBytes());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("", bridge.lastError());
        bridge.onMessage("t", "".getBytes());               // empty: ignored
        shadowOf(Looper.getMainLooper()).idle();
        bridge.onMessage("t", "{\"key\":\"not a key!\"}".getBytes());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("invalid key", bridge.lastError());
    }

    @Test
    public void aCommandThatFailsWithoutAMessageIsNamedByItsClass() {
        installLaunchable("com.app.x");
        bridge.onMessage("t", "launch:com.gone.app".getBytes());
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(bridge.lastError().isEmpty());
    }

    @Test
    public void aLostConnectionIsRemembered() {
        bridge.onDisconnected("connection lost");
        assertEquals("connection lost", bridge.lastError());
        assertFalse(bridge.isConnected());
    }

    @Test
    public void theDeviceIdComesFromAndroidIdOtherwiseTheAddress() {
        assertEquals("ab12", bridge.deviceId());
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ANDROID_ID, "");
        assertEquals("10-0-0-5", bridge.deviceId());
        Settings.Secure.putString(app.getContentResolver(), Settings.Secure.ANDROID_ID, null);
        assertEquals("10-0-0-5", bridge.deviceId());
        env.ip = "";
        assertEquals("tv", bridge.deviceId());
    }

    @Test
    public void getReturnsOneSharedBridge() {
        assertSame(MqttBridge.get(app), MqttBridge.get(app));
    }

    @Test
    public void theSystemEnvironmentWorks() throws Exception {
        assertTrue(MqttBridge.SYSTEM.now() > 0);
        MqttBridge.SYSTEM.sleep(1);
        Thread.currentThread().interrupt();
        MqttBridge.SYSTEM.sleep(1000);                       // woken immediately
        Thread.interrupted();                                // clear any leftover flag
        final CountDownLatch ran = new CountDownLatch(1);
        MqttBridge.SYSTEM.spawn(new Runnable() {
            @Override public void run() { ran.countDown(); }
        }, "test-thread");
        assertTrue(ran.await(5, TimeUnit.SECONDS));
        assertNotNull(MqttBridge.SYSTEM.localIp());
        assertTrue(MqttBridge.LITE.create() instanceof MqttLite);
    }
}
