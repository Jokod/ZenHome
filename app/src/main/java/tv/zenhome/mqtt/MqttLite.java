package tv.zenhome.mqtt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal MQTT 3.1.1 client (CONNECT / PUBLISH / SUBSCRIBE / PING / DISCONNECT).
 * No external dependency: fits the Gradle-free build.
 */
public final class MqttLite implements MqttClient {

    /** Opens the TCP connection: the network in production, a fake broker in tests. */
    interface Connector {
        Socket open(String host, int port) throws IOException;
    }

    static final Connector TCP = new Connector() {
        @Override public Socket open(String host, int port) throws IOException {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 8000);
            return s;
        }
    };

    /** Largest packet accepted from the broker; a larger declared length is treated as corruption. */
    static final int MAX_PACKET = 1 << 20;

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final Connector connector;
    private final AtomicInteger packetId = new AtomicInteger(0);
    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private volatile boolean connected;
    private Listener listener;

    public MqttLite() { this(TCP); }

    MqttLite(Connector connector) { this.connector = connector; }

    @Override
    public synchronized void connect(String host, int port, String clientId, String user, String pass,
                                     int keepAliveSec, Listener listener) throws IOException {
        disconnectQuiet();
        this.listener = listener;
        socket = connector.open(host, port);
        socket.setSoTimeout(Math.max(keepAliveSec, 30) * 1000 + 5000);
        socket.setTcpNoDelay(true);
        in = socket.getInputStream();
        out = socket.getOutputStream();

        ByteArrayOutputStream vh = new ByteArrayOutputStream();
        writeUtf(vh, "MQTT");
        vh.write(0x04); // protocol level 4 = 3.1.1
        boolean withUser = user != null && user.length() > 0;
        boolean withPass = pass != null && pass.length() > 0;
        int flags = 0x02; // clean session
        if (withUser) flags |= 0x80;
        if (withPass) flags |= 0x40;
        vh.write(flags);
        vh.write((keepAliveSec >> 8) & 0xff);
        vh.write(keepAliveSec & 0xff);
        writeUtf(vh, clientId == null || clientId.isEmpty() ? "zenhome" : clientId);
        if (withUser) writeUtf(vh, user);
        if (withPass) writeUtf(vh, pass);

        writePacket(0x10, vh.toByteArray());
        Packet connack = readPacket(in);
        if (connack == null || (connack.type >> 4) != 2 || connack.payload.length < 2 || connack.payload[1] != 0) {
            disconnectQuiet();
            throw new IOException("MQTT CONNACK refused");
        }
        connected = true;
        Thread reader = new Thread(new Runnable() {
            @Override public void run() { readLoop(); }
        }, "zen-mqtt");
        reader.setDaemon(true);
        reader.start();
    }

    @Override
    public boolean isConnected() { return connected; }

    @Override
    public synchronized void publish(String topic, byte[] payload, boolean retain) throws IOException {
        requireConnected();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeUtf(body, topic);
        body.write(payload);
        int hdr = 0x30 | (retain ? 0x01 : 0x00); // QoS 0
        writePacket(hdr, body.toByteArray());
    }

    @Override
    public void publish(String topic, String payload, boolean retain) throws IOException {
        publish(topic, payload.getBytes(UTF8), retain);
    }

    @Override
    public synchronized void subscribe(String topic) throws IOException {
        requireConnected();
        int id = (packetId.getAndIncrement() % 0xffff) + 1;   // 1..65535, never 0
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write((id >> 8) & 0xff);
        body.write(id & 0xff);
        writeUtf(body, topic);
        body.write(0); // QoS 0
        writePacket(0x82, body.toByteArray());
    }

    @Override
    public synchronized void ping() throws IOException {
        requireConnected();
        writePacket(0xC0, new byte[0]);
    }

    @Override
    public synchronized void disconnect() {
        try {
            if (connected) writePacket(0xE0, new byte[0]);
        } catch (IOException ignored) {
            // the link is already down: close anyway
        }
        disconnectQuiet();
    }

    private void requireConnected() throws IOException {
        if (!connected) throw new IOException("not connected");
    }

    private synchronized void disconnectQuiet() {
        connected = false;
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // already closed
        }
        socket = null;
        in = null;
        out = null;
    }

    private void readLoop() {
        InputStream stream = in;
        try {
            while (connected) {
                Packet p = readPacket(stream);
                if (p == null) break;
                if (((p.type >> 4) & 0x0f) == 3) deliver(p);   // PUBLISH; other packets (PINGRESP, SUBACK) are ignored
            }
        } catch (IOException e) {
            // link down or unreadable packet: leave the loop
        } finally {
            boolean was = connected;
            disconnectQuiet();
            Listener l = listener;
            if (was && l != null) l.onDisconnected("connection lost");
        }
    }

    private void deliver(Packet p) {
        if (p.payload.length < 2) return;
        int tlen = ((p.payload[0] & 0xff) << 8) | (p.payload[1] & 0xff);
        if (2 + tlen > p.payload.length) return;
        String topic = new String(p.payload, 2, tlen, UTF8);
        int qos = (p.type >> 1) & 0x03;
        int off = 2 + tlen;
        if (qos > 0) off += 2;
        if (off > p.payload.length) return;
        byte[] msg = new byte[p.payload.length - off];
        System.arraycopy(p.payload, off, msg, 0, msg.length);
        Listener l = listener;
        if (l != null) {
            try {
                l.onMessage(topic, msg);
            } catch (RuntimeException ignored) {
                // a badly handled message must not drop the link
            }
        }
    }

    private synchronized void writePacket(int typeFlags, byte[] payload) throws IOException {
        ByteArrayOutputStream pkt = new ByteArrayOutputStream();
        pkt.write(typeFlags & 0xff);
        writeRemainingLength(pkt, payload.length);
        pkt.write(payload);
        out.write(pkt.toByteArray());
        out.flush();
    }

    private static Packet readPacket(InputStream in) throws IOException {
        int type = in.read();
        if (type < 0) return null;
        int multiplier = 1;
        int length = 0;
        int digit;
        do {
            digit = in.read();
            if (digit < 0) return null;
            length += (digit & 127) * multiplier;
            multiplier *= 128;
            if (multiplier > 128 * 128 * 128) throw new IOException("bad remaining length");
        } while ((digit & 128) != 0);
        if (length > MAX_PACKET) throw new IOException("packet too large");
        byte[] payload = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(payload, off, length - off);
            if (n < 0) throw new IOException("truncated packet");
            off += n;
        }
        return new Packet(type, payload);
    }

    private static void writeRemainingLength(ByteArrayOutputStream out, int length) {
        do {
            int digit = length % 128;
            length /= 128;
            if (length > 0) digit |= 0x80;
            out.write(digit);
        } while (length > 0);
    }

    private static void writeUtf(ByteArrayOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(UTF8);
        out.write((b.length >> 8) & 0xff);
        out.write(b.length & 0xff);
        out.write(b);
    }

    private static final class Packet {
        final int type;
        final byte[] payload;
        Packet(int type, byte[] payload) { this.type = type; this.payload = payload; }
    }
}
