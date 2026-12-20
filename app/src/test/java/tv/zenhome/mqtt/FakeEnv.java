package tv.zenhome.mqtt;

import java.util.ArrayList;
import java.util.List;

/** Bridge clock and threads driven by the test: time only advances when the bridge "sleeps". */
final class FakeEnv implements MqttBridge.Env {
    long now = 1_000_000L;
    int sleeps;
    String ip = "10.0.0.5";
    Runnable onSleep;
    final List<Runnable> spawned = new ArrayList<>();
    final List<String> names = new ArrayList<>();

    @Override public long now() { return now; }

    @Override public void sleep(long ms) {
        now += ms;
        sleeps++;
        if (onSleep != null) onSleep.run();
    }

    @Override public void spawn(Runnable r, String name) {
        spawned.add(r);
        names.add(name);
    }

    @Override public String localIp() { return ip; }
}
