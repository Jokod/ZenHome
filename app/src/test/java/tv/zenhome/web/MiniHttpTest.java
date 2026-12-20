package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;


@RunWith(RobolectricTestRunner.class)
public class MiniHttpTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    // ---- test doubles

    /** Handler scriptable. */
    static class TestHandler implements MiniHttp.Handler {
        MiniHttp.Response early;
        Error earlyError;
        MiniHttp.Response reply = MiniHttp.Response.text(200, "text/plain", "ok");
        Exception toThrow;
        boolean returnNull;
        MiniHttp.Request seen;
        String seenRemote;
        byte[] seenFileBytes;

        public MiniHttp.Response beforeBody(String method, String path, Map<String, String> headers, String remoteIp) {
            seenRemote = remoteIp;
            if (earlyError != null) throw earlyError;
            return early;
        }

        public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
            seen = req;
            if (req.bodyFile != null) seenFileBytes = readAll(new FileInputStream(req.bodyFile));
            if (toThrow != null) throw toThrow;
            return returnNull ? null : reply;
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) >= 0) o.write(b, 0, n);
            return o.toByteArray();
        } finally {
            in.close();
        }
    }

    /** Socket without a network. */
    static class FakeSocket extends Socket {
        final ByteArrayInputStream in;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean noAddress;
        int failTimeoutOnCall;      // 0 = never, 1 = from the 1st call, 2 = from the 2nd call
        int timeoutCalls;
        boolean failWrites, failClose, failStreamClose, failRead;
        boolean closed;

        FakeSocket(byte[] data) { in = new ByteArrayInputStream(data); }
        FakeSocket(String data) { this(data.getBytes(UTF8)); }

        @Override public InetAddress getInetAddress() {
            if (noAddress) return null;
            try { return InetAddress.getByAddress(new byte[] {10, 0, 0, 7}); } catch (Exception e) { throw new IllegalStateException(e); }
        }

        @Override public void setSoTimeout(int t) throws SocketException {
            timeoutCalls++;
            if (failTimeoutOnCall != 0 && timeoutCalls >= failTimeoutOnCall) throw new SocketException("nope");
        }

        @Override public InputStream getInputStream() {
            if (failRead) return new InputStream() {
                public int read() throws IOException { throw new IOException(); }   // without a message
            };
            if (!failStreamClose) return in;
            return new InputStream() {
                public int read() throws IOException { return in.read(); }
                @Override public int read(byte[] b, int o, int l) throws IOException { return in.read(b, o, l); }
                @Override public void close() throws IOException { throw new IOException("close"); }
            };
        }

        @Override public OutputStream getOutputStream() {
            return new OutputStream() {
                public void write(int b) throws IOException {
                    if (failWrites) throw new IOException("write");
                    out.write(b);
                }
                @Override public void write(byte[] b, int o, int l) throws IOException {
                    if (failWrites) throw new IOException("write");
                    out.write(b, o, l);
                }
                @Override public void close() throws IOException { if (failStreamClose) throw new IOException("close"); }
            };
        }

        @Override public synchronized void close() throws IOException {
            closed = true;
            if (failClose) throw new IOException("close");
        }

        String response() { return new String(out.toByteArray(), UTF8); }
    }

    /** Server whose accept() follows a script. */
    static class ScriptedServer extends ServerSocket {
        final LinkedList<Object> script = new LinkedList<>();
        ScriptedServer() throws IOException { super(); }
        @Override public Socket accept() throws IOException {
            while (true) {
                Object o = script.isEmpty() ? new SocketException("end") : script.removeFirst();
                if (o instanceof Runnable) { ((Runnable) o).run(); continue; }
                if (o instanceof IOException) throw (IOException) o;
                if (o instanceof RuntimeException) throw (RuntimeException) o;
                return (Socket) o;
            }
        }
    }

    static void set(Object target, String field, Object value) throws Exception {
        Field f = MiniHttp.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static String serveOn(MiniHttp http, FakeSocket s) {
        http.serve(s);
        return s.response();
    }

    private static MiniHttp http(TestHandler h) { return new MiniHttp(0, h); }

    private static String get(MiniHttp http, String raw) { return serveOn(http, new FakeSocket(raw)); }

    private static String bodyOf(String response) { return response.substring(response.indexOf("\r\n\r\n") + 4); }

    // ---- ordinary requests

    @Test
    public void simpleGetReturnsHandlerResponseWithSecurityHeaders() {
        TestHandler h = new TestHandler();
        String r = get(http(h), "GET /api/status?a=1&b=%C3%A9 HTTP/1.1\r\nHost: x\r\nX-Zen-Pin: 1234\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 200 OK\r\n"));
        assertTrue(r.contains("Cache-Control: no-store\r\n"));
        assertTrue(r.contains("X-Content-Type-Options: nosniff\r\n"));
        assertTrue(r.contains("Referrer-Policy: no-referrer\r\n"));
        assertTrue(r.contains("Content-Length: 2\r\n"));
        assertEquals("ok", bodyOf(r));
        assertEquals("GET", h.seen.method);
        assertEquals("/api/status", h.seen.path);
        assertEquals("10.0.0.7", h.seen.remoteIp);
        assertEquals("1234", h.seen.header("X-ZEN-PIN"));
        assertEquals("1", h.seen.queryParam("a"));
        assertEquals("é", h.seen.queryParam("b"));
        assertNull(h.seen.queryParam("c"));
    }

    @Test
    public void methodIsUpperCasedAndNoAddressMeansEmptyRemote() {
        TestHandler h = new TestHandler();
        FakeSocket s = new FakeSocket("get /x HTTP/1.1\r\n\r\n");
        s.noAddress = true;
        serveOn(http(h), s);
        assertEquals("GET", h.seen.method);
        assertEquals("", h.seenRemote);
    }

    @Test
    public void responseCacheControlOverrideAndCustomHeaders() {
        TestHandler h = new TestHandler();
        h.reply = MiniHttp.Response.html("<p>x</p>").header("Cache-Control", "max-age=60").header("X-A", "b");
        String r = get(http(h), "GET / HTTP/1.1\r\n\r\n");
        assertFalse(r.contains("no-store"));
        assertTrue(r.contains("Cache-Control: max-age=60\r\n"));
        assertTrue(r.contains("X-A: b\r\n"));
        assertTrue(r.contains("text/html; charset=utf-8"));
    }

    @Test
    public void everyStatusHasItsReason() {
        int[] codes = {200, 204, 400, 401, 403, 404, 405, 409, 429, 500, 503};
        String[] reasons = {"OK", "No Content", "Bad Request", "Unauthorized", "Forbidden", "Not Found",
                "Method Not Allowed", "Conflict", "Too Many Requests", "Internal Server Error", "Error"};
        for (int i = 0; i < codes.length; i++) {
            TestHandler h = new TestHandler();
            h.reply = MiniHttp.Response.json(codes[i], "{}");
            String r = get(http(h), "GET / HTTP/1.1\r\n\r\n");
            assertTrue(r, r.startsWith("HTTP/1.1 " + codes[i] + " " + reasons[i] + "\r\n"));
        }
    }

    @Test
    public void handlerFailuresBecome500AndNullBecomes404() {
        TestHandler h = new TestHandler();
        h.toThrow = new IllegalStateException("kaput");
        String r = get(http(h), "GET / HTTP/1.1\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 500 Internal Server Error"));
        assertTrue(bodyOf(r).contains("kaput"));

        h.toThrow = new IllegalStateException();
        assertTrue(bodyOf(get(http(h), "GET / HTTP/1.1\r\n\r\n")).contains("IllegalStateException"));

        h.toThrow = null;
        h.returnNull = true;
        r = get(http(h), "GET / HTTP/1.1\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 404 Not Found"));
        assertTrue(bodyOf(r).contains("Not found"));
    }

    @Test
    public void invalidArgumentsFromTheHandlerBecome400() {
        TestHandler h = new TestHandler();
        h.toThrow = new IllegalArgumentException("protected app: x");
        String r = get(http(h), "GET / HTTP/1.1\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400 Bad Request"));
        assertTrue(bodyOf(r).contains("protected app: x"));

        h.toThrow = new IllegalArgumentException();
        assertTrue(bodyOf(get(http(h), "GET / HTTP/1.1\r\n\r\n")).contains("Bad request"));
    }

    @Test
    public void earlyResponseSkipsTheBody() {
        TestHandler h = new TestHandler();
        h.early = MiniHttp.Response.error(401, "PIN requis");
        String r = get(http(h), "POST /api/x HTTP/1.1\r\nContent-Length: 4\r\n\r\nabcd");
        assertTrue(r.startsWith("HTTP/1.1 401 Unauthorized"));
        assertNull(h.seen);
    }

    @Test
    public void postBodyIsReadAndShortBodyIsRefused() {
        TestHandler h = new TestHandler();
        get(http(h), "POST /api/x HTTP/1.1\r\nContent-Length: 5\r\n\r\nhello");
        assertEquals("hello", h.seen.bodyUtf8());

        String r = get(http(h), "POST /api/x HTTP/1.1\r\nContent-Length: 10\r\n\r\nabc");   // the client cuts off before the end
        assertTrue(r.startsWith("HTTP/1.1 400 Bad Request"));
        assertTrue(bodyOf(r).contains("Incomplete body"));
        assertEquals(5, h.seen.body.length);
    }

    @Test
    public void contentLengthVariants() {
        TestHandler h = new TestHandler();
        get(http(h), "POST /x HTTP/1.1\r\nContent-Length: abc\r\n\r\n");
        assertEquals(0, h.seen.body.length);
        get(http(h), "POST /x HTTP/1.1\r\n\r\n");
        assertEquals(0, h.seen.body.length);
        String r = get(http(h), "POST /x HTTP/1.1\r\nContent-Length: -1\r\n\r\n");
        assertTrue(bodyOf(r).contains("Body too large"));
        r = get(http(h), "POST /x HTTP/1.1\r\nContent-Length: " + (MiniHttp.MAX_BODY_BYTES + 1) + "\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Body too large"));
    }

    @Test
    public void bigBodyRaisesTheTimeout() {
        TestHandler h = new TestHandler();
        byte[] data = new byte[300000];
        Arrays.fill(data, (byte) 'z');
        String head = "POST /x HTTP/1.1\r\nContent-Length: " + data.length + "\r\n\r\n";
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(head.getBytes(UTF8), 0, head.length());
        all.write(data, 0, data.length);
        FakeSocket s = new FakeSocket(all.toByteArray());
        serveOn(http(h), s);
        assertEquals(300000, h.seen.body.length);
        assertEquals(3, s.timeoutCalls);

        // the system may refuse the new timeout: the request carries on anyway
        s = new FakeSocket(all.toByteArray());
        s.failTimeoutOnCall = 3;
        serveOn(http(h), s);
        assertEquals(300000, h.seen.body.length);
    }

    // ---- headers

    @Test
    public void malformedRequestLinesGive400() {
        MiniHttp m = http(new TestHandler());
        assertTrue(get(m, "").startsWith("HTTP/1.1 400"));
        assertTrue(get(m, "\r\n").startsWith("HTTP/1.1 400"));
        assertTrue(get(m, "GET\r\n\r\n").startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(get(m, "GET\r\n\r\n")).contains("Bad request"));
    }

    @Test
    public void headerParsingIgnoresJunkLinesAndAcceptsLfOnly() {
        TestHandler h = new TestHandler();
        get(http(h), "GET /x HTTP/1.1\nno-colon-here\n:starts-with-colon\nA:  spaced  \n\n");
        assertEquals("spaced", h.seen.header("a"));
        assertNull(h.seen.header("no-colon-here"));
        assertEquals(1, h.seen.headers.size());
    }

    @Test
    public void headerSectionMayEndWithTheStream() {
        TestHandler h = new TestHandler();
        get(http(h), "GET /x HTTP/1.1\r\nA: b");     // no blank line and no line ending
        assertEquals("b", h.seen.header("a"));
    }

    @Test
    public void transferEncodingIsRefusedExceptIdentityOrEmpty() {
        MiniHttp m = http(new TestHandler());
        String r = get(m, "POST /x HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Transfer-Encoding not supported"));
        assertTrue(get(m, "POST /x HTTP/1.1\r\nTransfer-Encoding: identity\r\n\r\n").startsWith("HTTP/1.1 200"));
        assertTrue(get(m, "POST /x HTTP/1.1\r\nTransfer-Encoding: \r\n\r\n").startsWith("HTTP/1.1 200"));
    }

    @Test
    public void tooLongHeaderLineGives400() {
        StringBuilder sb = new StringBuilder("GET /x HTTP/1.1\r\nA: ");
        for (int i = 0; i < 9000; i++) sb.append('x');
        sb.append("\r\n\r\n");
        String r = get(http(new TestHandler()), sb.toString());
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Header line too long"));
    }

    @Test
    public void tooManyHeaderLinesGive400() {
        StringBuilder sb = new StringBuilder("GET /x HTTP/1.1\r\n");
        for (int i = 0; i < 101; i++) sb.append("H").append(i).append(": v\r\n");
        sb.append("\r\n");
        String r = get(http(new TestHandler()), sb.toString());
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Too many headers"));

        sb = new StringBuilder("GET /x HTTP/1.1\r\n");               // exactly 100 lines: accepted
        for (int i = 0; i < 100; i++) sb.append("H").append(i).append(": v\r\n");
        sb.append("\r\n");
        assertTrue(get(http(new TestHandler()), sb.toString()).startsWith("HTTP/1.1 200"));
    }

    @Test
    public void slowHeadersAreCutOffAfterTheTotalDelay() {
        MiniHttp m = http(new TestHandler());
        m.headTotalTimeoutMs = -1;                  // deadline already passed
        String r = get(m, "GET /x HTTP/1.1\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Header timeout"));
    }

    @Test
    public void secondTimeoutFailureAfterTheHeadersGives400() {
        FakeSocket s = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        s.failTimeoutOnCall = 2;
        String r = serveOn(http(new TestHandler()), s);
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("nope"));
    }

    // ---- APK

    @Test
    public void apkUploadIsStreamedToDiskThenDeleted() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("zen-test").toFile();
        TestHandler h = new TestHandler();
        String r = get(new MiniHttp(0, h, dir), "POST /api/apk HTTP/1.1\r\nContent-Length: 6\r\n\r\nAPKDAT");
        assertTrue(r.startsWith("HTTP/1.1 200"));
        assertEquals("APKDAT", new String(h.seenFileBytes, UTF8));
        assertEquals(0, h.seen.body.length);
        assertFalse(h.seen.bodyFile.exists());
        assertEquals(0, dir.list().length);
        dir.delete();
    }

    @Test
    public void apkUploadUsesDefaultTempDirWhenNoneOrNotADirectory() throws Exception {
        for (File d : new File[] {null, new File("/definitely/not/here")}) {
            TestHandler h = new TestHandler();
            String r = get(new MiniHttp(0, h, d), "POST /api/apk HTTP/1.1\r\nContent-Length: 3\r\n\r\nabc");
            assertTrue(r.startsWith("HTTP/1.1 200"));
            assertEquals("abc", new String(h.seenFileBytes, UTF8));
            assertFalse(h.seen.bodyFile.exists());
        }
    }

    @Test
    public void emptyApkUploadHasNoFile() {
        TestHandler h = new TestHandler();
        get(http(h), "POST /api/apk HTTP/1.1\r\nContent-Length: 0\r\n\r\n");
        assertNull(h.seen.bodyFile);
    }

    @Test
    public void getOnApkPathIsNotAnUpload() {
        TestHandler h = new TestHandler();
        get(http(h), "GET /api/apk HTTP/1.1\r\nContent-Length: 2\r\n\r\nhi");
        assertNull(h.seen.bodyFile);
        assertEquals("hi", h.seen.bodyUtf8());
    }

    @Test
    public void incompleteApkUploadIsRefusedAndCleanedUp() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("zen-test").toFile();
        TestHandler h = new TestHandler();
        String r = get(new MiniHttp(0, h, dir), "POST /api/apk HTTP/1.1\r\nContent-Length: 50\r\n\r\nshort");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Incomplete upload"));
        assertNull(h.seen);
        assertEquals(0, dir.list().length);
        dir.delete();
    }

    @Test
    public void apkSizeLimit() {
        String r = get(http(new TestHandler()),
                "POST /api/apk HTTP/1.1\r\nContent-Length: " + (MiniHttp.MAX_APK_BYTES + 1L) + "\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("APK too large (max 300 MB)"));
    }

    @Test
    public void apkRefusedWhenThereIsNotEnoughFreeSpace() throws Exception {
        final File dir = java.nio.file.Files.createTempDirectory("zen-test").toFile();
        File tiny = new File(dir.getPath()) {
            private static final long serialVersionUID = 1L;
            @Override public long getUsableSpace() { return 1024; }
        };
        TestHandler h = new TestHandler();
        String r = get(new MiniHttp(0, h, tiny), "POST /api/apk HTTP/1.1\r\nContent-Length: 1000000\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Not enough free space on the TV (need about 65 MB free)"));
        assertNull(h.seen);
        dir.delete();
    }

    // ---- socket failures

    @Test
    public void socketThatCannotSetTimeoutGetsNoAnswerButIsClosed() {
        FakeSocket s = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        s.failTimeoutOnCall = 1;
        serveOn(http(new TestHandler()), s);
        assertEquals("", s.response());
        assertTrue(s.closed);
    }

    @Test
    public void readFailureWithoutMessageGivesGeneric400() {
        FakeSocket s = new FakeSocket("");
        s.failRead = true;
        String r = serveOn(http(new TestHandler()), s);
        assertTrue(r.startsWith("HTTP/1.1 400"));
        assertTrue(bodyOf(r).contains("Bad request"));
    }

    @Test
    public void failingWritesAndCloseAreSwallowed() {
        FakeSocket s = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        s.failWrites = true;
        s.failClose = true;
        s.failStreamClose = true;
        serveOn(http(new TestHandler()), s);
        assertTrue(s.closed);
    }

    // ---- Request / Response

    @Test
    public void requestDefaults() {
        MiniHttp.Request r = new MiniHttp.Request("GET", "/", null, new HashMap<String, String>(), null, null, "1.2.3.4");
        assertEquals("", r.query);
        assertEquals(0, r.body.length);
        assertNull(r.queryParam("a"));
    }

    @Test
    public void queryParamParsing() {
        MiniHttp.Request r = new MiniHttp.Request("GET", "/", "flag&x=1&y=a%20b&bad=%zz&=empty", new HashMap<String, String>(), null, null, "");
        assertEquals("", r.queryParam("flag"));
        assertEquals("1", r.queryParam("x"));
        assertEquals("a b", r.queryParam("y"));
        assertEquals("%zz", r.queryParam("bad"));
        assertEquals("empty", r.queryParam(""));
        assertNull(r.queryParam("nothing"));
    }

    @Test
    public void responseHelpers() {
        assertEquals(0, new MiniHttp.Response(200, "x", null).body.length);
        assertEquals("application/json; charset=utf-8", MiniHttp.Response.json(200, "{}").mime);
        assertEquals("a/b", MiniHttp.Response.bytes("a/b", new byte[] {1}).mime);
        assertEquals("{\"ok\":false,\"error\":\"x\"}", new String(MiniHttp.Response.error(400, "x").body, UTF8));
    }

    // ---- real lifecycle

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) { return s.getLocalPort(); }
    }

    @Test
    public void realServerStartsAnswersAndStops() throws Exception {
        int port = freePort();
        TestHandler h = new TestHandler();
        MiniHttp m = new MiniHttp(port, h);
        assertEquals(port, m.getPort());
        assertFalse(m.isRunning());
        m.stop();                              // stop without start: no effect
        m.start();
        m.start();                             // second start: ignored
        assertTrue(m.isRunning());
        try (Socket c = new Socket("127.0.0.1", port)) {
            c.getOutputStream().write("GET /hello HTTP/1.1\r\n\r\n".getBytes(UTF8));
            String r = new String(readAll(c.getInputStream()), UTF8);
            assertTrue(r.startsWith("HTTP/1.1 200 OK"));
        }
        assertEquals("/hello", h.seen.path);
        assertEquals("127.0.0.1", h.seenRemote);
        m.stop();
        assertFalse(m.isRunning());
        m.stop();
    }

    @Test
    public void stopSurvivesAServerSocketThatCannotClose() throws Exception {
        MiniHttp m = http(new TestHandler());
        set(m, "server", new ServerSocket() {
            @Override public void close() throws IOException { throw new IOException("close"); }
        });
        m.stop();
        assertFalse(m.isRunning());
    }

    // ---- accept loop

    private static void runLoop(MiniHttp m, ScriptedServer srv, boolean running) throws Exception {
        set(m, "server", srv);
        set(m, "pool", Executors.newFixedThreadPool(2));
        Field f = MiniHttp.class.getDeclaredField("running");
        f.setAccessible(true);
        ((AtomicBoolean) f.get(m)).set(running);
    }

    private static Runnable stopRunning(final MiniHttp m) {
        return new Runnable() {
            public void run() {
                try {
                    Field f = MiniHttp.class.getDeclaredField("running");
                    f.setAccessible(true);
                    ((AtomicBoolean) f.get(m)).set(false);
                } catch (Exception e) { throw new IllegalStateException(e); }
            }
        };
    }

    @Test
    public void acceptLoopKeepsGoingAfterErrorsAndServesConnections() throws Exception {
        TestHandler h = new TestHandler();
        MiniHttp m = http(h);
        ScriptedServer srv = new ScriptedServer();
        FakeSocket good = new FakeSocket("GET /ok HTTP/1.1\r\n\r\n");
        srv.script.add(new SocketException("transient"));
        srv.script.add(new IOException("transient"));
        srv.script.add(new IllegalStateException("weird"));      // waits 200 ms then continues
        srv.script.add(good);
        final FakeSocket last = new FakeSocket("GET /last HTTP/1.1\r\n\r\n");
        srv.script.add(last);
        srv.script.add(new Runnable() {            // gives the pool time, then stops
            public void run() { try { Thread.sleep(300); } catch (InterruptedException ignored) { } }
        });
        srv.script.add(stopRunning(m));
        srv.script.add(new SocketException("closed"));
        runLoop(m, srv, true);
        m.acceptLoop();
        assertTrue(good.response().startsWith("HTTP/1.1 200"));
        assertTrue(last.response().startsWith("HTTP/1.1 200"));
    }

    @Test
    public void acceptLoopStopsWhenStoppedDuringEachKindOfError() throws Exception {
        for (final RuntimeException or : new RuntimeException[] {null, new IllegalStateException("x")}) {
            MiniHttp m = http(new TestHandler());
            ScriptedServer srv = new ScriptedServer();
            srv.script.add(stopRunning(m));
            srv.script.add(or != null ? or : new SocketException("closed"));
            runLoop(m, srv, true);
            m.acceptLoop();
        }
        MiniHttp m = http(new TestHandler());
        ScriptedServer srv = new ScriptedServer();
        srv.script.add(stopRunning(m));
        srv.script.add(new IOException("closed"));
        runLoop(m, srv, true);
        m.acceptLoop();
        // never started: the loop does not even run
        runLoop(m, new ScriptedServer(), false);
        m.acceptLoop();
    }

    private static ConnectionLimiter limiterOf(MiniHttp m) throws Exception {
        Field f = MiniHttp.class.getDeclaredField("connections");
        f.setAccessible(true);
        return (ConnectionLimiter) f.get(m);
    }

    @Test
    public void clientOverItsConnectionQuotaIsDropped() throws Exception {
        MiniHttp m = http(new TestHandler());
        for (int i = 0; i < MiniHttp.MAX_CONNECTIONS_PER_IP; i++) assertTrue(limiterOf(m).acquire("10.0.0.7"));
        ScriptedServer srv = new ScriptedServer();
        FakeSocket greedy = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        FakeSocket stubborn = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        stubborn.failClose = true;                 // a failing close does not break the loop
        srv.script.add(greedy);
        srv.script.add(stubborn);
        srv.script.add(stopRunning(m));
        srv.script.add(new SocketException("closed"));
        runLoop(m, srv, true);
        m.acceptLoop();
        assertTrue(greedy.closed);
        assertEquals("", greedy.response());
        assertTrue(stubborn.closed);
    }

    @Test
    public void rejectedConnectionGivesItsSlotBackAndIsClosed() throws Exception {
        MiniHttp m = http(new TestHandler());
        ScriptedServer srv = new ScriptedServer();
        FakeSocket sock = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        FakeSocket stubborn = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        stubborn.failClose = true;
        srv.script.add(sock);
        srv.script.add(stubborn);
        srv.script.add(stopRunning(m));
        srv.script.add(new SocketException("closed"));
        runLoop(m, srv, true);
        java.util.concurrent.ExecutorService dead = Executors.newFixedThreadPool(1);
        dead.shutdownNow();
        set(m, "pool", dead);                      // execute() will refuse
        m.acceptLoop();
        assertTrue(sock.closed);
        assertTrue(stubborn.closed);
        for (int i = 0; i < MiniHttp.MAX_CONNECTIONS_PER_IP; i++) assertTrue(limiterOf(m).acquire("10.0.0.7"));
    }

    @Test
    public void acceptLoopStopsWhenInterruptedWhileWaiting() throws Exception {
        final MiniHttp m = http(new TestHandler());
        ScriptedServer srv = new ScriptedServer();
        final CountDownLatch thrown = new CountDownLatch(1);
        final List<Thread> self = new ArrayList<>();
        srv.script.add(new Runnable() { public void run() { self.get(0).interrupt(); thrown.countDown(); } });
        srv.script.add(new IllegalStateException("weird"));
        runLoop(m, srv, true);
        Thread t = new Thread(new Runnable() { public void run() { m.acceptLoop(); } });
        self.add(t);
        t.start();
        t.join(5000);
        assertFalse(t.isAlive());
        assertTrue(thrown.await(1, TimeUnit.SECONDS));
    }

    @Test
    public void errorsEscapingServeAreLoggedAndDoNotKillTheLoop() throws Exception {
        TestHandler h = new TestHandler();
        h.earlyError = new AssertionError("fatal");
        MiniHttp m = http(h);
        ScriptedServer srv = new ScriptedServer();
        FakeSocket bad = new FakeSocket("GET / HTTP/1.1\r\n\r\n");
        srv.script.add(bad);
        srv.script.add(new Runnable() {
            public void run() { try { Thread.sleep(300); } catch (InterruptedException ignored) { } }
        });
        srv.script.add(stopRunning(m));
        srv.script.add(new SocketException("closed"));
        runLoop(m, srv, true);
        m.acceptLoop();
        assertTrue(bad.closed);
    }
}
