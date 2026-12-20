package tv.zenhome.mqtt;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Scripted MQTT client: records what the bridge asks of it and fails on demand. */
final class FakeClient implements MqttClient {
    final List<String> published = new ArrayList<>();
    final List<String> topics = new ArrayList<>();
    final List<String> subscribed = new ArrayList<>();
    int pings, disconnects;
    boolean connected;
    IOException connectError, publishError, subscribeError;
    Runnable onConnect;
    Listener listener;
    String host, user, pass, clientId;
    int port;

    @Override public void connect(String host, int port, String clientId, String user, String pass, int keepAliveSec,
                                  Listener listener) throws IOException {
        this.host = host;
        this.port = port;
        this.clientId = clientId;
        this.user = user;
        this.pass = pass;
        this.listener = listener;
        if (onConnect != null) onConnect.run();
        if (connectError != null) throw connectError;
        connected = true;
    }

    @Override public boolean isConnected() { return connected; }

    @Override public void publish(String topic, byte[] payload, boolean retain) throws IOException {
        publish(topic, new String(payload), retain);
    }

    @Override public void publish(String topic, String payload, boolean retain) throws IOException {
        if (publishError != null) throw publishError;
        topics.add(topic);
        published.add(payload);
    }

    @Override public void subscribe(String topic) throws IOException {
        if (subscribeError != null) throw subscribeError;
        subscribed.add(topic);
    }

    @Override public void ping() { pings++; }

    @Override public void disconnect() {
        disconnects++;
        connected = false;
    }
}
