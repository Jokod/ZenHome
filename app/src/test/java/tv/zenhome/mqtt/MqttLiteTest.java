package tv.zenhome.mqtt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class MqttLiteTest {

    private FakeBroker broker;
    private Socket lastSocket;
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private MqttLite lite;

    private final MqttClient.Listener listener = new MqttClient.Listener() {
        @Override public void onMessage(String topic, byte[] payload) {
            events.add("msg " + topic + " " + new String(payload));
        }
        @Override public void onDisconnected(String reason) { events.add("down " + reason); }
    };

    @Before
    public void setUp() throws Exception {
        broker = new FakeBroker();
        lite = new MqttLite(new MqttLite.Connector() {
            @Override public Socket open(String host, int port) throws IOException {
                lastSocket = new Socket();
                lastSocket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), broker.port()), 2000);
                return lastSocket;
            }
        });
    }

    @After
    public void tearDown() throws Exception {
        lite.disconnect();
        broker.close();
    }

    private String event() throws Exception {
        String e = events.poll(5, TimeUnit.SECONDS);
        assertNotNull("no event", e);
        return e;
    }

    private void connect() throws Exception {
        lite.connect("h", 1883, "id", "u", "p", 60, listener);
        assertEquals(1, broker.next().kind());
    }

    @Test
    public void connectsWithCredentialsAndAClientId() throws Exception {
        lite.connect("h", 1883, "box", "user", "secret", 60, listener);
        FakeBroker.Pkt p = broker.next();
        assertEquals(0x10, p.type);
        assertEquals(0xC2, p.payload[7] & 0xff);                      // credentials + clean session
        String all = new String(p.payload, "ISO-8859-1");
        assertTrue(all.contains("MQTT") && all.contains("box") && all.contains("user") && all.contains("secret"));
        assertTrue(lite.isConnected());
    }

    @Test
    public void connectsAnonymouslyWithTheDefaultClientId() throws Exception {
        lite.connect("h", 1883, null, null, null, 60, listener);
        FakeBroker.Pkt p = broker.next();
        assertEquals(0x02, p.payload[7] & 0xff);
        assertTrue(new String(p.payload, "ISO-8859-1").contains("zenhome"));
        lite.connect("h", 1883, "", "", "", 60, listener);            // reconnect: the old link is closed
        assertEquals(0x02, broker.next().payload[7] & 0xff);
        lite.connect("h", 1883, "x", "u", "", 60, listener);
        assertEquals(0x82, broker.next().payload[7] & 0xff);
        lite.connect("h", 1883, "x", "", "p", 60, listener);
        assertEquals(0x42, broker.next().payload[7] & 0xff);
    }

    private void refused(byte[] reply) throws Exception {
        broker.connackReply = reply;
        try {
            lite.connect("h", 1883, "id", null, null, 60, listener);
            fail("expected a refused connection");
        } catch (IOException expected) {
            assertFalse(lite.isConnected());
        }
    }

    @Test
    public void aRefusedConnectionIsAnError() throws Exception {
        refused(new byte[] {0x20, 0x02, 0x00, 0x05});                 // refused by the broker
        refused(null);                                                // dropped without a reply
        refused(new byte[] {0x30, 0x02, 0x00, 0x00});                 // other packet type
        refused(new byte[] {0x20, 0x01, 0x00});                       // CONNACK too short
    }

    @Test
    public void usingTheLinkWhileDisconnectedFails() throws Exception {
        for (int i = 0; i < 4; i++) {
            try {
                if (i == 0) lite.publish("t", new byte[0], false);
                if (i == 1) lite.publish("t", "x", false);
                if (i == 2) lite.subscribe("t");
                if (i == 3) lite.ping();
                fail("not connected: expected an error");
            } catch (IOException expected) {
                assertEquals("not connected", expected.getMessage());
            }
        }
    }

    @Test
    public void publishSubscribePingAndDisconnectAreSentAsMqtt() throws Exception {
        connect();
        lite.publish("a/b", "hello", true);
        FakeBroker.Pkt p = broker.next();
        assertEquals(0x31, p.type);
        assertEquals("a/bhello", new String(p.payload, 2, p.payload.length - 2));
        lite.publish("a/b", new byte[] {1}, false);
        assertEquals(0x30, broker.next().type);
        lite.subscribe("cmd");
        p = broker.next();
        assertEquals(0x82, p.type);
        assertEquals(1, p.payload[1]);                                // first packet identifier
        lite.subscribe("cmd");
        assertEquals(2, broker.next().payload[1]);
        lite.ping();
        assertEquals(0xC0, broker.next().type);
        lite.disconnect();
        assertEquals(0xE0, broker.next().type);
        assertFalse(lite.isConnected());
        lite.disconnect();                                            // already down: nothing to send
    }

    @Test
    public void aLongPayloadUsesAMultiByteLength() throws Exception {
        connect();
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 300; i++) big.append('x');
        lite.publish("t", big.toString(), false);
        FakeBroker.Pkt p = broker.next();
        assertEquals(303, p.payload.length);
    }

    @Test
    public void disconnectToleratesAClosedOutput() throws Exception {
        connect();
        lastSocket.shutdownOutput();
        lite.disconnect();
        assertFalse(lite.isConnected());
    }

    @Test
    public void incomingPublishesReachTheListener() throws Exception {
        connect();
        broker.publish("zenhome/x/cmd", "home", 0);
        assertEquals("msg zenhome/x/cmd home", event());
        broker.publish("t", "qos1", 1);
        assertEquals("msg t qos1", event());
        broker.publish("t", "", 0);                                   // empty message
        assertEquals("msg t ", event());
        broker.send(0x30, 0x01, 0x00);                                // PUBLISH too short: ignored
        broker.send(0x30, 0x04, 0x00, 0x09, 'a', 'b');                // inconsistent topic length: ignored
        broker.send(0x32, 0x04, 0x00, 0x01, 'a', 0x00);               // QoS 1 without its packet id: ignored
        broker.send(0xD0, 0x00);                                      // PINGRESP
        broker.send(0x90, 0x03, 0x00, 0x01, 0x00);                    // SUBACK
        broker.publish("t", "still here", 0);
        assertEquals("msg t still here", event());
    }

    @Test
    public void aFailingListenerDoesNotCutTheLink() throws Exception {
        MqttLite l2 = new MqttLite(new MqttLite.Connector() {
            @Override public Socket open(String host, int port) throws IOException {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), broker.port()), 2000);
                return s;
            }
        });
        final BlockingQueue<String> got = new LinkedBlockingQueue<>();
        l2.connect("h", 1, "id", null, null, 60, new MqttClient.Listener() {
            @Override public void onMessage(String topic, byte[] payload) {
                got.add(new String(payload));
                if (got.size() == 1) throw new IllegalStateException("boom");
            }
            @Override public void onDisconnected(String reason) { }
        });
        broker.next();
        broker.publish("t", "one", 0);
        broker.publish("t", "two", 0);
        assertEquals("one", got.poll(5, TimeUnit.SECONDS));
        assertEquals("two", got.poll(5, TimeUnit.SECONDS));
        l2.disconnect();
    }

    @Test
    public void aLostConnectionIsReportedOnce() throws Exception {
        connect();
        broker.dropClient();
        assertEquals("down connection lost", event());
        assertFalse(lite.isConnected());
    }

    @Test
    public void aChosenDisconnectIsNotReportedAsLost() throws Exception {
        connect();
        lite.disconnect();
        assertEquals(0xE0, broker.next().type);
        assertEquals(null, events.poll(300, TimeUnit.MILLISECONDS));
    }

    @Test
    public void brokenPacketsEndTheLink() throws Exception {
        connect();
        broker.send(0x30, 0xFF, 0xFF, 0xFF, 0xFF);                    // declared length too large
        assertEquals("down connection lost", event());
        connect();
        broker.send(0x30, 0x81, 0x80, 0x40);                          // declared length just over MAX_PACKET
        assertEquals("down connection lost", event());
        connect();
        broker.send(0x30, 0x0A, 0x00, 0x01);                          // truncated packet
        broker.dropClient();
        assertEquals("down connection lost", event());
        connect();
        broker.send(0x30, 0x80);                                      // incomplete length
        broker.dropClient();
        assertEquals("down connection lost", event());
    }

    @Test
    public void withoutAListenerNothingIsDelivered() throws Exception {
        lite.connect("h", 1, "id", null, null, 60, null);
        broker.next();
        broker.publish("t", "x", 0);
        broker.dropClient();
        for (int i = 0; i < 50 && lite.isConnected(); i++) Thread.sleep(50);
        assertFalse(lite.isConnected());
    }

    @Test
    public void aSocketThatFailsToCloseIsTolerated() throws Exception {
        MqttLite l2 = new MqttLite(new MqttLite.Connector() {
            @Override public Socket open(String host, int port) throws IOException {
                Socket s = new Socket() {
                    @Override public synchronized void close() throws IOException {
                        super.close();
                        throw new IOException("close failed");
                    }
                };
                s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), broker.port()), 2000);
                return s;
            }
        });
        l2.connect("h", 1, "id", null, null, 60, listener);
        l2.disconnect();
        assertFalse(l2.isConnected());
    }

    @Test
    public void theTcpConnectorOpensARealSocketAndFailsOnADeadPort() throws Exception {
        Socket s = MqttLite.TCP.open("127.0.0.1", broker.port());
        assertTrue(s.isConnected());
        s.close();
        int dead = broker.port();
        broker.close();
        try {
            MqttLite.TCP.open("127.0.0.1", dead);
            fail("expected a refused connection");
        } catch (IOException expected) {
            // nobody is listening
        }
        new MqttLite();                                               // production constructor
    }
}
