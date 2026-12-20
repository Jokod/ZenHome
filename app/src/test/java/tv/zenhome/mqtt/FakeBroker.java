package tv.zenhome.mqtt;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Fake MQTT broker on the loopback: records received packets, answers CONNECT, sends what the test asks. */
final class FakeBroker {

    static final class Pkt {
        final int type;
        final byte[] payload;
        Pkt(int type, byte[] payload) { this.type = type; this.payload = payload; }
        int kind() { return (type >> 4) & 0x0f; }
    }

    final ServerSocket server;
    final BlockingQueue<Pkt> received = new LinkedBlockingQueue<>();
    /** Reply to CONNECT; null: the broker hangs up without answering. */
    volatile byte[] connackReply = {0x20, 0x02, 0x00, 0x00};
    private volatile Socket client;

    FakeBroker() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread t = new Thread(new Runnable() {
            @Override public void run() { acceptLoop(); }
        }, "fake-broker");
        t.setDaemon(true);
        t.start();
    }

    int port() { return server.getLocalPort(); }

    private void acceptLoop() {
        try {
            while (true) {
                final Socket s = server.accept();
                client = s;
                Thread h = new Thread(new Runnable() {
                    @Override public void run() { serve(s); }
                });
                h.setDaemon(true);
                h.start();
            }
        } catch (IOException closed) {
            // broker stopped
        }
    }

    private void serve(Socket s) {
        try {
            InputStream in = s.getInputStream();
            boolean first = true;
            while (true) {
                Pkt p = read(in);
                if (p == null) return;
                received.add(p);
                if (first) {
                    first = false;
                    if (connackReply == null) {
                        s.close();
                        return;
                    }
                    s.getOutputStream().write(connackReply);
                    s.getOutputStream().flush();
                }
            }
        } catch (IOException e) {
            // client gone
        }
    }

    private static Pkt read(InputStream in) throws IOException {
        int type = in.read();
        if (type < 0) return null;
        int len = 0, mult = 1, d;
        do {
            d = in.read();
            if (d < 0) return null;
            len += (d & 127) * mult;
            mult *= 128;
        } while ((d & 128) != 0);
        byte[] b = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(b, off, len - off);
            if (n < 0) return null;
            off += n;
        }
        return new Pkt(type, b);
    }

    /** Waits for the next received packet (5 s at most). */
    Pkt next() throws InterruptedException {
        Pkt p = received.poll(5, TimeUnit.SECONDS);
        if (p == null) throw new AssertionError("no packet received");
        return p;
    }

    /** Sends raw bytes to the client. */
    void send(int... bytes) throws IOException {
        byte[] b = new byte[bytes.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte) bytes[i];
        OutputStream out = client.getOutputStream();
        out.write(b);
        out.flush();
    }

    /** Sends a PUBLISH with the given QoS. */
    void publish(String topic, String payload, int qos) throws IOException {
        byte[] t = topic.getBytes("UTF-8");
        byte[] p = payload.getBytes("UTF-8");
        int extra = qos > 0 ? 2 : 0;
        int len = 2 + t.length + extra + p.length;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x30 | (qos << 1));
        o.write(len);
        o.write(t.length >> 8);
        o.write(t.length & 0xff);
        o.write(t);
        if (extra > 0) {
            o.write(0);
            o.write(1);
        }
        o.write(p);
        OutputStream out = client.getOutputStream();
        out.write(o.toByteArray());
        out.flush();
    }

    void dropClient() throws IOException {
        client.close();
    }

    void close() throws IOException {
        server.close();
        if (client != null) client.close();
    }
}
