package tv.zenhome.mqtt;

import java.io.IOException;

/** What the MQTT bridge expects from a client: the real link (MqttLite) or, in tests, a scripted one. */
public interface MqttClient {

    interface Listener {
        void onMessage(String topic, byte[] payload);
        void onDisconnected(String reason);
    }

    void connect(String host, int port, String clientId, String user, String pass, int keepAliveSec,
                 Listener listener) throws IOException;

    boolean isConnected();

    void publish(String topic, byte[] payload, boolean retain) throws IOException;

    void publish(String topic, String payload, boolean retain) throws IOException;

    void subscribe(String topic) throws IOException;

    void ping() throws IOException;

    void disconnect();
}
