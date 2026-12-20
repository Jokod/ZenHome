package tv.zenhome;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import tv.zenhome.config.AppInfo;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.PinStore;
import tv.zenhome.mqtt.MqttBridge;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.WebPanel;

/** Local HTTP service: http://IP:8080 */
public class WebServerService extends Service {

    public static final String ACTION_STARTED = "tv.zenhome.WEB_STARTED";
    private MiniHttp http;
    private static volatile boolean running;

    public static void ensure(Context c) {
        Intent i = new Intent(c, WebServerService.class);
        try {
            c.startService(i);
        } catch (Exception ignored) { }
    }

    public static boolean isRunning() { return running; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        PinStore.get(this);
        startAsForeground();
        if (http == null || !http.isRunning()) {
            try {
                if (http != null) http.stop();
                http = new MiniHttp(AppInfo.PORT, new WebPanel(this), getCacheDir());
                http.start();
                running = true;
                startMqtt();
                sendBroadcast(new Intent(ACTION_STARTED));
            } catch (Throwable e) {
                Log.w("ZenWeb", "web server failed to start", e);
                running = false;
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        return START_STICKY;
    }

    /** Starts and stops MQTT (overridable in tests). */
    void mqttEnsure() { MqttBridge.get(this).ensure(); }
    void mqttStop() { MqttBridge.get(this).stop(); }

    // MQTT is optional: its failure must never stop the web server, which stays the update channel.
    private void startMqtt() {
        try {
            mqttEnsure();
        } catch (Throwable e) {
            Log.w("ZenWeb", "MQTT failed to start", e);
        }
    }

    private void stopMqtt() {
        try {
            mqttStop();
        } catch (Throwable e) {
            Log.w("ZenWeb", "MQTT failed to stop", e);
        }
    }

    /** The TV's local network address, empty if none (overridable in tests). */
    String localIp() { return NetUtil.localIpv4(); }

    /** Permanent notification with the panel address; if the TV refuses it, the service carries on without. */
    void startAsForeground() {
        try {
            Intent open = new Intent(this, Home.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
            String ip = localIp();
            String text = (ip.isEmpty() ? ":" + AppInfo.PORT : ("http://" + ip + ":" + AppInfo.PORT))
                    + "  PIN " + PinStore.get(this);
            Notification.Builder b = new Notification.Builder(this)
                    .setContentTitle("Zen Home")
                    .setContentText(text)
                    .setSmallIcon(android.R.drawable.ic_menu_compass)
                    .setContentIntent(pi)
                    .setOngoing(true);
            startForeground(42, b.build());
        } catch (Exception e) {
            // some TVs refuse the notification: the service carries on anyway
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopMqtt();
        if (http != null) {
            http.stop();
            http = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
