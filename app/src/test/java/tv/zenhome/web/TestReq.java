package tv.zenhome.web;

import java.io.File;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;

/** Request factory for tests. */
public final class TestReq {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    public String method = "GET";
    public String path = "/";
    public String query = "";
    public final Map<String, String> headers = new HashMap<>();
    public byte[] body;
    public File file;
    public String ip = "192.168.1.50";

    public static TestReq get(String path) { return new TestReq().method("GET").path(path); }
    public static TestReq post(String path) { return new TestReq().method("POST").path(path); }
    public static TestReq delete(String path) { return new TestReq().method("DELETE").path(path); }

    public TestReq method(String m) { method = m; return this; }
    public TestReq path(String p) { path = p; return this; }
    public TestReq query(String q) { query = q; return this; }
    public TestReq header(String k, String v) { headers.put(k.toLowerCase(), v); return this; }
    public TestReq pin(String pin) { return header("x-zen-pin", pin); }
    public TestReq json(String s) { body = s.getBytes(UTF8); return header("content-type", "application/json"); }
    public TestReq body(byte[] b) { body = b; return this; }
    public TestReq file(File f) { file = f; return this; }
    public TestReq ip(String v) { ip = v; return this; }

    public MiniHttp.Request build() {
        return new MiniHttp.Request(method, path, query, headers, body, file, ip);
    }

    public static String text(MiniHttp.Response r) { return new String(r.body, UTF8); }
}
