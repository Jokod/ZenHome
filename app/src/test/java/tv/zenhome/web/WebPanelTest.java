package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import tv.zenhome.web.api.AppsApi;
import tv.zenhome.config.PinStore;

@RunWith(RobolectricTestRunner.class)
public class WebPanelTest {

    private final Application app = RuntimeEnvironment.getApplication();
    private WebPanel panel;
    private RateLimiter perIp, global, uploads;

    @Before
    public void setUp() {
        perIp = new RateLimiter(3, 60_000L, 10, RateLimiter.SYSTEM);
        global = new RateLimiter(100, 60_000L, 1, RateLimiter.SYSTEM);
        uploads = new RateLimiter(1, 60_000L, 10, RateLimiter.SYSTEM);
        Auth auth = new Auth(new Auth.Pins() {
            public boolean check(String pin) { return PinStore.check(app, pin); }
        }, perIp, global);
        StaticAssets assets = new StaticAssets(new StaticAssets.Source() {
            public InputStream open(String asset) throws IOException {
                if (!"web/index.html".equals(asset)) throw new IOException("missing");
                return new ByteArrayInputStream("<html>".getBytes("UTF-8"));
            }
        });
        panel = new WebPanel(app, auth, assets, new AppsApi(app, new AppsApi.Installer() {
            public boolean isValid(java.io.File apk) { return true; }
            public void install(android.content.Context c, java.io.File apk) { }
        }, uploads));
    }

    private String pin() { return PinStore.get(app); }

    private static Map<String, String> headers(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private MiniHttp.Response before(String method, String path, Map<String, String> h, String ip) {
        return panel.beforeBody(method, path, h, ip);
    }

    private MiniHttp.Response handle(TestReq r) throws Exception {
        return panel.handle(r.build());
    }

    // ---- before the body is read

    @Test
    public void beforeBodyRefusesOutsideTheLan() {
        MiniHttp.Response r = before("GET", "/api/status", headers(), "8.8.8.8");
        assertEquals(403, r.status);
        assertNull(before("GET", "/api/status", headers(), "::ffff:192.168.1.5"));
    }

    @Test
    public void beforeBodyLetsStaticAndGetRequestsThrough() {
        assertNull(before("GET", "/", headers(), "192.168.1.5"));
        assertNull(before("GET", null, headers(), "192.168.1.5"));
        assertNull(before("GET", "", headers(), "192.168.1.5"));
        assertNull(before("GET", "/api/status", headers(), "192.168.1.5"));
        assertNull(before("OPTIONS", "/api/status", headers(), "192.168.1.5"));
    }

    @Test
    public void beforeBodyDemandsThePinForWrites() {
        for (String method : new String[] {"POST", "DELETE", "PUT"}) {
            MiniHttp.Response r = before(method, "/api/config", headers(), "192.168.1.5");
            assertEquals(method, 401, r.status);
            assertEquals("ZenPin", r.headers.get("WWW-Authenticate"));
        }
        assertNull(before("POST", "//api//config", headers("x-zen-pin", pin()), "192.168.1.9"));
        assertNull(before("POST", "/api/config", headers("cookie", "zen_pin=" + pin()), "192.168.1.9"));
    }

    @Test
    public void failedPinsEndInAnHttp429() {
        for (int i = 0; i < 3; i++) assertEquals(401, before("POST", "/api/config", headers(), "192.168.1.5").status);
        MiniHttp.Response r = before("POST", "/api/config", headers("x-zen-pin", pin()), "192.168.1.5");
        assertEquals(429, r.status);
        assertTrue(r.headers.containsKey("Retry-After"));
        assertNull(before("POST", "/api/config", headers("x-zen-pin", pin()), "192.168.1.6"));
    }

    @Test
    public void aGoodPinForgivesEarlierFailures() {
        before("POST", "/api/config", headers(), "192.168.1.5");
        before("POST", "/api/config", headers(), "192.168.1.5");
        assertNull(before("POST", "/api/config", headers("x-zen-pin", pin()), "192.168.1.5"));
        assertFalse(perIp.isLimited("192.168.1.5"));
        before("POST", "/api/config", headers(), "192.168.1.5");
        assertEquals(0, perIp.retryAfterMs("192.168.1.5"));          // only one failure since: not blocked
    }

    @Test
    public void apkUploadNeedsThePinHeaderThenTheQuota() {
        MiniHttp.Response r = before("POST", "/api/apk", headers("cookie", "zen_pin=" + pin()), "192.168.1.5");
        assertEquals(401, r.status);
        assertTrue(new String(r.body).contains("PIN header required"));
        assertNull(before("POST", "/api/apk", headers("x-zen-pin", pin()), "192.168.1.5"));
        uploads.hit("192.168.1.5");
        r = before("POST", "/api/apk", headers("x-zen-pin", pin()), "192.168.1.5");
        assertEquals(429, r.status);
        assertTrue(new String(r.body).contains("Too many APK uploads"));
    }

    // ---- full request

    @Test
    public void optionsAnswersWithoutAuth() throws Exception {
        assertEquals(204, handle(TestReq.get("/api/status").method("OPTIONS").ip("8.8.8.8")).status);
    }

    @Test
    public void handleRefusesOutsideTheLan() throws Exception {
        assertEquals(403, handle(TestReq.get("/").ip("8.8.8.8")).status);
    }

    @Test
    public void handleServesStaticFilesAndNotFound() throws Exception {
        MiniHttp.Response r = handle(TestReq.get("/"));
        assertEquals(200, r.status);
        assertEquals("<html>", TestReq.text(r));
        assertEquals(200, handle(TestReq.get("//index.html")).status);   // "//" is reduced to "/"
        assertEquals(404, handle(TestReq.get("/unknown")).status);
        assertEquals(404, handle(TestReq.post("/")).status);          // static files are read with GET only
        assertEquals(404, handle(TestReq.get("/web/missing.js")).status);
    }

    @Test
    public void apiNeedsThePin() throws Exception {
        MiniHttp.Response r = handle(TestReq.get("/api/status"));
        assertEquals(401, r.status);
        assertEquals("ZenPin", r.headers.get("WWW-Authenticate"));
        assertEquals(200, handle(TestReq.get("/api/status").pin(pin())).status);
        assertEquals(200, handle(TestReq.get("/api/status").header("cookie", "zen_pin=" + pin())).status);
    }

    @Test
    public void apiPathsAreNormalisedBeforeTheDecision() throws Exception {
        assertEquals(200, handle(TestReq.get("//api//status").pin(pin())).status);
        // "//api/apk" must not bypass the "PIN in header only" rule
        MiniHttp.Response r = handle(TestReq.post("//api//apk").header("cookie", "zen_pin=" + pin()).body(new byte[] {1}));
        assertEquals(401, r.status);
    }

    @Test
    public void unknownApiRouteIs404() throws Exception {
        assertEquals(404, handle(TestReq.get("/api/nothing").pin(pin())).status);
        assertEquals(404, handle(TestReq.delete("/api/status").pin(pin())).status);
    }

    @Test
    public void onlyCountableFailuresAreCounted() throws Exception {
        // an image GET with an expired cookie does not count
        for (int i = 0; i < 5; i++) assertEquals(401, handle(TestReq.get("/api/walls/a.jpg")).status);
        assertFalse(perIp.isLimited("192.168.1.50"));
        // with a wrong PIN header, it does
        handle(TestReq.get("/api/walls/a.jpg").pin("0000x"));
        // an ordinary API GET counts
        handle(TestReq.get("/api/status"));
        // a write counts
        handle(TestReq.post("/api/config"));
        assertTrue(perIp.isLimited("192.168.1.50"));
        MiniHttp.Response r = handle(TestReq.get("/api/status").pin(pin()));
        assertEquals(429, r.status);
        assertTrue(r.headers.containsKey("Retry-After"));
    }

    @Test
    public void productionConstructorWiresEverything() throws Exception {
        WebPanel real = new WebPanel(app);
        MiniHttp.Request r = TestReq.get("/api/status").pin(pin()).build();
        assertEquals(200, real.handle(r).status);
        assertEquals(404, real.handle(TestReq.get("/web/none.js").build()).status);   // real asset handler: file missing
    }
}
