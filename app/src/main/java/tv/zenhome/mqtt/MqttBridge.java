package tv.zenhome.mqtt;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.nio.charset.Charset;
import java.util.Locale;

import tv.zenhome.config.MqttConfig;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.StatusJson;

/**
 * MQTT bridge with automatic Home Assistant discovery.
 * Topics:
 *   zenhome/{id}/cmd     in: commands (see MqttCommands)
 *   zenhome/{id}/state   out: state (retained)
 *   {prefix}/.../config  out: HA discovery (see HaDiscovery)
 */
public final class MqttBridge implements MqttClient.Listener {

    /** Clock, sleeping and thread spawning: the system in production, a scripted fake in tests. */
    interface Env {
        long now();
        void sleep(long ms);
        void spawn(Runnable r, String name);
        String localIp();
    }

    /** Creates the client of each connection. */
    interface Factory {
        MqttClient create();
    }

    static final Env SYSTEM = new Env() {
        @Override public long now() { return System.currentTimeMillis(); }
        @Override public void sleep(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException ignored) {
                // woken early: the loop re-checks its state
            }
        }
        @Override public void spawn(Runnable r, String name) {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.start();
        }
        @Override public String localIp() { return NetUtil.localIpv4(); }
    };

    static final Factory LITE = new Factory() {
        @Override public MqttClient create() { return new MqttLite(); }
    };

    static final long PING_EVERY_MS = 45_000L;

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static MqttBridge instance;

    private final Context app;
    private final Factory factory;
    private final Env env;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private MqttClient client;
    private volatile boolean wantRun;
    private volatile int generation;
    private int runningGen = -1;          // generation of the live connection thread, -1 if none
    private volatile String lastError = "";
    private volatile boolean connected;

    public static synchronized MqttBridge get(Context c) {
        if (instance == null) instance = new MqttBridge(c.getApplicationContext(), LITE, SYSTEM);
        return instance;
    }

    MqttBridge(Context app, Factory factory, Env env) {
        this.app = app;
        this.factory = factory;
        this.env = env;
    }

    public boolean isConnected() { return connected; }

    public String lastError() { return lastError; }

    /** Starts the link if MQTT is enabled (never twice), otherwise stops it. */
    public void ensure() {
        if (!MqttConfig.enabled(app)) {
            stop();
            return;
        }
        synchronized (lock) {
            wantRun = true;
            if (runningGen == generation) return;
            final int gen = ++generation;
            runningGen = gen;
            env.spawn(new Runnable() {
                @Override public void run() {
                    try {
                        loop(gen);
                    } finally {
                        synchronized (lock) {
                            if (runningGen == gen) runningGen = -1;
                        }
                    }
                }
            }, "zen-mqtt-bridge");
        }
    }

    public void stop() {
        wantRun = false;
        synchronized (lock) {
            generation++;
            if (client != null) {
                client.disconnect();
                client = null;
            }
            connected = false;
        }
    }

    /** Applies new settings: the old link stops (its generation is stale) and a new one starts. */
    public void restart() {
        stop();
        ensure();
    }

    public void publishState() {
        synchronized (lock) {
            if (client == null || !client.isConnected()) return;
            try {
                client.publish(stateTopic(), StatusJson.build(app), true);
            } catch (Exception e) {
                lastError = describe(e);
            }
        }
    }

    /** Connection loop: reconnects every 5 s while this generation is current. */
    void loop(int gen) {
        while (wantRun && generation == gen) {
            if (!MqttConfig.enabled(app)) break;
            String host = MqttConfig.host(app);
            if (host.trim().isEmpty()) {
                lastError = "MQTT host empty";
                env.sleep(5000);
                continue;
            }
            try {
                connectAndServe(gen, host.trim());
            } catch (Exception e) {   // the MQTT thread must never kill the process
                lastError = describe(e);
                connected = false;
            } finally {
                synchronized (lock) {
                    // only touch OUR client: never cut a concurrent restart
                    if (client != null && generation == gen) {
                        client.disconnect();
                        client = null;
                        connected = false;
                    } else if (generation == gen) {
                        connected = false;
                    }
                }
            }
            if (wantRun && generation == gen) env.sleep(5000);
        }
    }

    private void connectAndServe(int gen, String host) throws Exception {
        MqttClient c = factory.create();
        c.connect(host, MqttConfig.port(app), "zenhome-" + deviceId(), MqttConfig.user(app), MqttConfig.pass(app), 60, this);
        synchronized (lock) {
            if (generation != gen) {
                c.disconnect();
                return;
            }
            client = c;
            connected = true;
            lastError = "";
        }
        c.subscribe(cmdTopic());
        HaDiscovery.publish(c, app, deviceId());
        c.publish(stateTopic(), StatusJson.build(app), true);
        long lastPing = env.now();
        while (wantRun && generation == gen && c.isConnected()) {
            if (env.now() - lastPing > PING_EVERY_MS) {
                c.ping();
                lastPing = env.now();
            }
            env.sleep(1000);
        }
    }

    @Override
    public void onMessage(String topic, byte[] payload) {
        final String body = new String(payload, UTF8).trim();
        main.post(new Runnable() {
            @Override public void run() { handleCommand(body); }
        });
    }

    @Override
    public void onDisconnected(String reason) {
        connected = false;
        lastError = reason;
    }

    private void handleCommand(String body) {
        if (body.length() == 0) return;
        try {
            MqttCommands.run(app, body);
            publishState();
        } catch (Exception e) {   // runs on the main thread: must never kill the launcher
            lastError = describe(e);
        }
    }

    /** The exception message, or its class name when it has none. */
    private static String describe(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    String deviceId() {
        String aid = Settings.Secure.getString(app.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (aid != null && aid.length() > 0) return aid.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.US);
        String ip = env.localIp().replace('.', '-');
        return ip.isEmpty() ? "tv" : ip;
    }

    private String cmdTopic() { return "zenhome/" + deviceId() + "/cmd"; }

    private String stateTopic() { return "zenhome/" + deviceId() + "/state"; }
}
