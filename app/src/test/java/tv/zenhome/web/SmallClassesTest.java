package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
public class SmallClassesTest {

    // ---- Routes
    @Test
    public void routesFindExactThenPrefix() {
        Route a = new Route() { public MiniHttp.Response handle(MiniHttp.Request r) { return null; } };
        Route b = new Route() { public MiniHttp.Response handle(MiniHttp.Request r) { return null; } };
        Route c = new Route() { public MiniHttp.Response handle(MiniHttp.Request r) { return null; } };
        Routes routes = new Routes().add("GET", "/api/x", a).add("POST", "/api/x", b).addPrefix("GET", "/api/w/", c);
        assertSame(a, routes.find("GET", "/api/x"));
        assertSame(b, routes.find("POST", "/api/x"));
        assertSame(c, routes.find("GET", "/api/w/photo.jpg"));
        assertNull(routes.find("POST", "/api/w/photo.jpg"));
        assertNull(routes.find("GET", "/api/y"));
        routes.add("GET", "/api/w/special", a);
        assertSame(a, routes.find("GET", "/api/w/special"));        // exact wins over prefix
    }

    @Test
    public void routeParamPrefersBodyThenQuery() {
        MiniHttp.Request r = TestReq.post("/x").query("k=fromquery&only=q").build();
        assertEquals("frombody", Route.param(r, Json.parse("{\"k\":\"frombody\"}"), "k"));
        assertEquals("fromquery", Route.param(r, Json.parse("{}"), "k"));
        assertNull(Route.param(r, Json.parse("{}"), "none"));
    }

    // ---- Reply
    @Test
    public void replies() {
        assertEquals(200, Reply.ok().status);
        assertEquals("{\"ok\":true}", TestReq.text(Reply.ok()));
        assertEquals(404, Reply.notFound().status);
        MiniHttp.Response p = Reply.pinRequired("PIN required");
        assertEquals(401, p.status);
        assertEquals("ZenPin", p.headers.get("WWW-Authenticate"));
        assertEquals("boom", Reply.messageOr(new IllegalStateException("boom"), "x"));
        assertEquals("fallback", Reply.messageOr(new IllegalStateException(), "fallback"));
    }

    // ---- Bytes
    @Test
    public void bytesReadStreamsAndFiles() throws Exception {
        byte[] big = new byte[20000];
        for (int i = 0; i < big.length; i++) big[i] = (byte) i;
        assertTrue(java.util.Arrays.equals(big, Bytes.readAll(new ByteArrayInputStream(big))));
        File f = File.createTempFile("zen", ".bin");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(big); }
        assertTrue(java.util.Arrays.equals(big, Bytes.readFile(f)));
        f.delete();
    }

    // ---- Mime
    @Test
    public void mimeTypes() {
        String[][] cases = {
                {"a.html", "text/html; charset=utf-8"}, {"a.JS", "application/javascript; charset=utf-8"},
                {"a.css", "text/css; charset=utf-8"}, {"a.json", "application/json; charset=utf-8"},
                {"a.png", "image/png"}, {"a.jpg", "image/jpeg"}, {"a.jpeg", "image/jpeg"},
                {"a.webp", "image/webp"}, {"a.svg", "image/svg+xml"}, {"a.ico", "image/x-icon"},
                {"a.woff2", "font/woff2"}, {"a.woff", "font/woff"}, {"a.ttf", "font/ttf"},
                {"a.map", "application/json"}, {"a.bin", "application/octet-stream"}};
        for (String[] c : cases) assertEquals(c[0], c[1], Mime.of(c[0]));
    }

    // ---- StaticAssets
    private static StaticAssets assetsWith(final Map<String, String> files, final int[] opens) {
        return new StaticAssets(new StaticAssets.Source() {
            public InputStream open(String asset) throws IOException {
                opens[0]++;
                String v = files.get(asset);
                if (v == null) throw new IOException("missing " + asset);
                return new ByteArrayInputStream(v.getBytes("UTF-8"));
            }
        });
    }

    @Test
    public void staticPathsAreRecognised() {
        for (String p : new String[] {"/", "/index.html", "/favicon.ico", "/web/a.js", "/assets/a.js", "/app.js",
                "/style.css", "/f.woff2", "/f.woff", "/f.ttf"}) assertTrue(p, StaticAssets.isStatic(p));
        for (String p : new String[] {"/api/status", "/other", "/x.js"}) assertTrue(p, !StaticAssets.isStatic(p));
    }

    @Test
    public void staticServingHeadersAndCache() {
        Map<String, String> files = new HashMap<>();
        files.put("web/index.html", "<html>");
        files.put("web/assets/app-1.js", "js");
        files.put("web/style.css", "css");
        files.put("web/assets/icons.woff2", "font");
        int[] opens = {0};
        StaticAssets s = assetsWith(files, opens);
        MiniHttp.Response idx = s.serve("/");
        assertEquals("no-cache", idx.headers.get("Cache-Control"));
        assertEquals("<html>", TestReq.text(idx));
        assertEquals("no-cache", s.serve("/index.html").headers.get("Cache-Control"));
        assertEquals(1, opens[0]);                                      // 2nd read: cached
        assertEquals("no-cache", s.serve("/web/assets/app-1.js").headers.get("Cache-Control"));
        assertEquals("no-cache", s.serve("/style.css").headers.get("Cache-Control"));
        assertEquals("public, max-age=3600", s.serve("/web/assets/icons.woff2").headers.get("Cache-Control"));
        assertEquals("text/css; charset=utf-8", s.serve("/style.css").mime);
    }

    @Test
    public void staticRefusesTraversalAndUnknownFiles() {
        StaticAssets s = assetsWith(new HashMap<String, String>(), new int[] {0});
        assertEquals(404, s.serve("/web/../secret").status);
        assertEquals(404, s.serve("/web\\x").status);
        assertEquals(404, s.serve("nothing").status);
        assertEquals(404, s.serve("/web/missing.js").status);
    }

    // ---- RateLimiter / ConnectionLimiter are tested elsewhere
}
