package tv.zenhome.web;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Minimal HTTP/1.1 server for the Zen Home web panel. No external dependency. */
public final class MiniHttp {

    public interface Handler {
        /**
         * Called after the headers and <b>before</b> the body is read.
         * Returns a Response to refuse (401/403/429...) without consuming the body, or {@code null} to continue.
         */
        Response beforeBody(String method, String path, Map<String, String> headers, String remoteIp);

        Response handle(Request req) throws Exception;
    }

    /** Limit for JSON bodies and photos. APKs are streamed to a temporary file (max {@link #MAX_APK_BYTES}). */
    public static final int MAX_BODY_BYTES = 8 * 1024 * 1024;
    public static final int MAX_APK_BYTES = 300 * 1024 * 1024;

    public static final class Request {
        public final String method;
        public final String path;
        public final String query;
        public final Map<String, String> headers;
        public final byte[] body;
        /** Set for POST /api/apk: the body streamed to disk (deleted after the request). */
        public final File bodyFile;
        public final String remoteIp;

        public Request(String method, String path, String query, Map<String, String> headers,
                byte[] body, File bodyFile, String remoteIp) {
            this.method = method;
            this.path = path;
            this.query = query == null ? "" : query;
            this.headers = headers;
            this.body = body == null ? new byte[0] : body;
            this.bodyFile = bodyFile;
            this.remoteIp = remoteIp;
        }

        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }

        public String queryParam(String key) {
            if (query.length() == 0) return null;
            for (String part : query.split("&")) {
                int eq = part.indexOf('=');
                String k = eq < 0 ? part : part.substring(0, eq);
                String v = eq < 0 ? "" : part.substring(eq + 1);
                if (key.equals(urlDecode(k))) return urlDecode(v);
            }
            return null;
        }

        public String bodyUtf8() {
            return new String(body, UTF8);
        }
    }

    public static final class Response {
        public final int status;
        public final String mime;
        public final byte[] body;
        public final Map<String, String> headers;

        public Response(int status, String mime, byte[] body) {
            this.status = status;
            this.mime = mime;
            this.body = body == null ? new byte[0] : body;
            this.headers = new HashMap<>();
        }

        public static Response text(int status, String mime, String text) {
            return new Response(status, mime, text.getBytes(UTF8));
        }

        public static Response json(int status, String json) {
            return text(status, "application/json; charset=utf-8", json);
        }

        public static Response html(String html) {
            return text(200, "text/html; charset=utf-8", html);
        }

        public static Response bytes(String mime, byte[] data) {
            return new Response(200, mime, data);
        }

        public static Response error(int status, String msg) {
            return json(status, "{\"ok\":false,\"error\":" + Json.quote(msg) + "}");
        }

        public Response header(String k, String v) {
            headers.put(k, v);
            return this;
        }
    }

    private static final String TAG = "ZenHttp";
    /** Headers: per-read timeout, total duration and line count (against clients that drip bytes slowly). */
    static final int HEAD_READ_TIMEOUT_MS = 10_000;
    static final long HEAD_TOTAL_TIMEOUT_MS = 15_000L;
    static final int MAX_HEADER_LINES = 100;
    static final int BODY_READ_TIMEOUT_MS = 30_000;
    /** Simultaneous connections allowed per client (the pool has 12 threads). */
    static final int MAX_CONNECTIONS_PER_IP = 8;
    static final Charset UTF8 = Charset.forName("UTF-8");
    private final int port;
    private final Handler handler;
    private final File tempDir;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ServerSocket server;
    private ExecutorService pool;
    private final ConnectionLimiter connections = new ConnectionLimiter(MAX_CONNECTIONS_PER_IP);
    long headTotalTimeoutMs = HEAD_TOTAL_TIMEOUT_MS;   // lowered by tests

    public MiniHttp(int port, Handler handler) {
        this(port, handler, null);
    }

    public MiniHttp(int port, Handler handler, File tempDir) {
        this.port = port;
        this.handler = handler;
        this.tempDir = tempDir;
    }

    public synchronized void start() throws IOException {
        if (running.get()) return;
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(port));
        // bounded pool: limits local abuse
        pool = Executors.newFixedThreadPool(12);
        running.set(true);
        Thread accept = new Thread(new Runnable() {
            public void run() { acceptLoop(); }
        }, "zen-http");
        accept.setDaemon(true);
        accept.start();
    }

    public synchronized void stop() {
        running.set(false);
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        if (pool != null) pool.shutdownNow();
        server = null;
        pool = null;
    }

    public boolean isRunning() { return running.get(); }
    public int getPort() { return port; }

    /** Accept loop (package-visible for tests). */
    void acceptLoop() {
        while (running.get()) {
            try {
                final Socket sock = server.accept();
                final String ip = remoteIp(sock);
                if (!connections.acquire(ip)) {   // this client already holds its share of the pool
                    try { sock.close(); } catch (IOException ignored) { }
                    continue;
                }
                try {
                    pool.execute(new Runnable() {
                        public void run() {
                            try {
                                serve(sock);
                            } catch (Throwable t) {
                                Log.w(TAG, "request failed", t);
                            } finally {
                                connections.release(ip);
                            }
                        }
                    });
                } catch (RuntimeException e) {   // pool shut down: give the slot back and close
                    connections.release(ip);
                    try { sock.close(); } catch (IOException ignored) { }
                    throw e;
                }
            } catch (SocketException se) {
                if (!running.get()) break;
            } catch (IOException e) {
                if (!running.get()) break;
            } catch (Throwable t) {   // an unexpected error must not stop the server
                Log.w(TAG, "accept loop error", t);
                if (!running.get()) break;
                try { Thread.sleep(200); } catch (InterruptedException ie) { break; }
            }
        }
    }

    /** Handles one connection (package-visible for tests). */
    void serve(Socket sock) {
        InputStream in = null;
        OutputStream out = null;
        Request req = null;
        try {
            sock.setSoTimeout(HEAD_READ_TIMEOUT_MS);
            in = new BufferedInputStream(sock.getInputStream());
            out = sock.getOutputStream();

            Head head = readHead(in, remoteIp(sock), System.nanoTime() + headTotalTimeoutMs * 1_000_000L);
            if (head == null) {
                writeResponse(out, Response.error(400, "Bad request"));
                return;
            }
            sock.setSoTimeout(BODY_READ_TIMEOUT_MS);

            // auth and quotas BEFORE reading the body (no disk DoS on /api/apk)
            Response early = handler.beforeBody(head.method, head.path, head.headers, head.remoteIp);
            if (early != null) {
                writeResponse(out, early);
                return;
            }

            boolean apkUpload = "POST".equals(head.method) && "/api/apk".equals(head.path);
            int maxBody = apkUpload ? MAX_APK_BYTES : MAX_BODY_BYTES;
            if (head.contentLength < 0 || head.contentLength > maxBody) {
                writeResponse(out, Response.error(400,
                        apkUpload ? "APK too large (max 300 MB)" : "Body too large (max 8 MB)"));
                return;
            }
            if (apkUpload && head.contentLength > 0) {
                // upload plus the install session copy is about 2x the size; 64 MB margin
                File where = tempDir != null && tempDir.isDirectory() ? tempDir : new File(System.getProperty("java.io.tmpdir", "/data/local/tmp"));
                long need = 2L * head.contentLength + 64L * 1024 * 1024;
                if (where.getUsableSpace() < need) {
                    writeResponse(out, Response.error(400, "Not enough free space on the TV (need about "
                            + (need / (1024 * 1024)) + " MB free)"));
                    return;
                }
            }
            if (head.contentLength > 256 * 1024) {
                try { sock.setSoTimeout(600000); } catch (SocketException ignored) { }
            }

            req = readBody(in, head, apkUpload);
            Response res;
            try {
                res = handler.handle(req);
            } catch (IllegalArgumentException e) {   // the request is wrong (bad package, unknown key...): not a server fault
                res = Response.error(400, e.getMessage() == null ? "Bad request" : e.getMessage());
            } catch (Throwable e) {
                Log.w(TAG, "handler failed: " + head.method + " " + head.path, e);   // never log the query or body (PIN, typed text)
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                res = Response.error(500, msg);
            }
            if (res == null) res = Response.error(404, "Not found");
            writeResponse(out, res);
        } catch (Exception e) {
            try {
                if (out != null) {
                    String msg = e.getMessage() == null ? "Bad request" : e.getMessage();
                    writeResponse(out, Response.error(400, msg));
                }
            } catch (Exception ignored) { }
        } finally {
            if (req != null && req.bodyFile != null) req.bodyFile.delete();
            try { if (in != null) in.close(); } catch (IOException ignored) { }
            try { if (out != null) out.close(); } catch (IOException ignored) { }
            try { sock.close(); } catch (IOException ignored) { }
        }
    }

    private static final class Head {
        final String method;
        final String path;
        final String query;
        final Map<String, String> headers;
        final int contentLength;
        final String remoteIp;

        Head(String method, String path, String query, Map<String, String> headers,
             int contentLength, String remoteIp) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.contentLength = contentLength;
            this.remoteIp = remoteIp;
        }
    }

    private static String remoteIp(Socket sock) {
        return sock.getInetAddress() != null ? sock.getInetAddress().getHostAddress() : "";
    }

    private static Head readHead(InputStream in, String remote, long deadlineNanos) throws IOException {
        String requestLine = readLine(in, deadlineNanos);
        if (requestLine == null || requestLine.length() == 0) return null;
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) return null;
        String method = parts[0].toUpperCase(Locale.ROOT);
        String uri = parts[1];
        String path = uri;
        String query = "";
        int q = uri.indexOf('?');
        if (q >= 0) {
            path = uri.substring(0, q);
            query = uri.substring(q + 1);
        }
        Map<String, String> headers = new HashMap<>();
        int lines = 0;
        while (true) {
            String line = readLine(in, deadlineNanos);
            if (line == null || line.length() == 0) break;
            if (++lines > MAX_HEADER_LINES) throw new IOException("Too many headers");
            int c = line.indexOf(':');
            if (c > 0) {
                headers.put(line.substring(0, c).trim().toLowerCase(Locale.ROOT), line.substring(c + 1).trim());
            }
        }
        // chunked is not implemented: refuse it rather than misparse the body
        String te = headers.get("transfer-encoding");
        if (te != null && te.length() > 0 && !"identity".equalsIgnoreCase(te.trim())) {
            throw new IOException("Transfer-Encoding not supported");
        }
        int contentLength = 0;
        String cl = headers.get("content-length");
        if (cl != null) {
            try { contentLength = Integer.parseInt(cl.trim()); } catch (NumberFormatException ignored) { }
        }
        return new Head(method, path, query, Collections.unmodifiableMap(headers), contentLength, remote);
    }

    private Request readBody(InputStream in, Head head, boolean apkUpload) throws IOException {
        int contentLength = head.contentLength;
        if (apkUpload && contentLength > 0) {
            File dir = tempDir != null && tempDir.isDirectory() ? tempDir : null;
            File tmp = File.createTempFile("zen-apk-", ".apk", dir);   // dir == null: default temp directory
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int remaining = contentLength;
                while (remaining > 0) {
                    int n = in.read(buf, 0, Math.min(buf.length, remaining));
                    if (n < 0) throw new IOException("Incomplete upload");
                    fos.write(buf, 0, n);
                    remaining -= n;
                }
            } catch (IOException e) {
                tmp.delete();
                throw e;
            }
            return new Request(head.method, head.path, head.query, head.headers,
                    new byte[0], tmp, head.remoteIp);
        }
        byte[] body = new byte[contentLength];
        int off = 0;
        while (off < contentLength) {
            int n = in.read(body, off, contentLength - off);
            if (n < 0) throw new IOException("Incomplete body");
            off += n;
        }
        return new Request(head.method, head.path, head.query, head.headers, body, null, head.remoteIp);
    }

    private static void writeResponse(OutputStream out, Response res) throws IOException {
        String reason = reason(res.status);
        StringBuilder hb = new StringBuilder();
        hb.append("HTTP/1.1 ").append(res.status).append(' ').append(reason).append("\r\n");
        hb.append("Content-Type: ").append(res.mime).append("\r\n");
        hb.append("Content-Length: ").append(res.body.length).append("\r\n");
        hb.append("Connection: close\r\n");
        // no-store by default; static assets override it with their own Cache-Control
        if (!res.headers.containsKey("Cache-Control")) {
            hb.append("Cache-Control: no-store\r\n");
        }
        hb.append("X-Content-Type-Options: nosniff\r\n");
        hb.append("Referrer-Policy: no-referrer\r\n");
        // no CORS headers: the panel is same-origin and Home Assistant calls from its server
        for (Map.Entry<String, String> e : res.headers.entrySet()) {
            hb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        hb.append("\r\n");
        out.write(hb.toString().getBytes(UTF8));
        out.write(res.body);
        out.flush();
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 204: return "No Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 429: return "Too Many Requests";
            case 500: return "Internal Server Error";
            default: return "Error";
        }
    }

    private static String readLine(InputStream in, long deadlineNanos) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (true) {
            if (System.nanoTime() - deadlineNanos > 0) throw new IOException("Header timeout");
            int b = in.read();
            if (b < 0) {
                if (buf.size() == 0) return null;
                break;
            }
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
            if (buf.size() > 8192) throw new IOException("Header line too long");
        }
        return new String(buf.toByteArray(), UTF8);
    }

    public static String urlDecode(String s) {
        try {
            return java.net.URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
