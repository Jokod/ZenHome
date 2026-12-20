package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Shadows;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;
import tv.zenhome.config.AppInfo;
import tv.zenhome.config.Prefs;

public class ConfigApiTest extends ApiTestBase {

    private Routes routes;

    @Before
    public void setUp() {
        routes = new Routes();
        new ConfigApi(app).register(routes);
    }

    @Test
    public void statusSetsTheCookieOnlyForTheRightPin() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.get("/api/status"));
        assertEquals(200, r.status);
        assertTrue(body(r).contains("\"ok\":true"));
        assertNull(r.headers.get("Set-Cookie"));
        assertNull(call(routes, TestReq.get("/api/status").pin("0000x")).headers.get("Set-Cookie"));
        r = call(routes, TestReq.get("/api/status").pin(" " + pin() + " "));
        assertEquals("zen_pin=" + pin() + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=86400", r.headers.get("Set-Cookie"));
    }

    @Test
    public void statusReportsTheInstalledVersion() throws Exception {
        assertTrue(body(call(routes, TestReq.get("/api/status"))).contains("\"version\":"));
        assertEquals("", AppInfo.version(new android.content.ContextWrapper(app) {
            @Override public android.content.pm.PackageManager getPackageManager() { throw new IllegalStateException(); }
        }));
    }

    @Test
    public void haDiscoveryIsServed() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.get("/api/ha"));
        assertEquals(200, r.status);
        assertTrue(body(r).contains("max " + (MiniHttp.MAX_APK_BYTES / (1024 * 1024)) + " MB"));
    }

    @Test
    public void logoutClearsTheCookie() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.post("/api/logout"));
        assertEquals("zen_pin=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0", r.headers.get("Set-Cookie"));
    }

    @Test
    public void regeneratePinChangesItAndAnnouncesIt() throws Exception {
        String before = pin();
        String after = before;
        MiniHttp.Response r = null;
        for (int i = 0; i < 20 && after.equals(before); i++) {      // 1 in 10,000 chance of drawing the same one
            r = call(routes, TestReq.post("/api/pin/regenerate"));
            after = pin();
        }
        assertNotEquals(before, after);
        assertTrue(body(r).contains("\"pin\":\"" + after + "\""));
        assertTrue(r.headers.get("Set-Cookie").startsWith("zen_pin=" + after + ";"));
        assertFalse(Shadows.shadowOf(app).getBroadcastIntents().isEmpty());
    }

    @Test
    public void configValidation() throws Exception {
        assertEquals(400, call(routes, TestReq.post("/api/config").json("{\"title_mode\":\"weird\"}")).status);
        StringBuilder dock = new StringBuilder();
        for (int i = 0; i < 501; i++) dock.append('a');
        MiniHttp.Response r = call(routes, TestReq.post("/api/config").json("{\"dock\":\"" + dock + "\"}"));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("dock too long"));
    }

    @Test
    public void configIsAppliedAndTitleIsCut() throws Exception {
        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 60; i++) longTitle.append('t');
        assertEquals(200, call(routes, TestReq.post("/api/config").json("{\"title\":\"Salon\"}")).status);   // short title: kept as is
        assertEquals("Salon", Prefs.of(app).getString("title", ""));
        for (String mode : new String[] {"device", "custom", "none"}) {
            assertEquals(200, call(routes, TestReq.post("/api/config").json("{\"title_mode\":\"" + mode + "\"}")).status);
        }
        MiniHttp.Response r = call(routes, TestReq.post("/api/config").json(
                "{\"title_mode\":\"custom\",\"title\":\"" + longTitle + "\",\"layout\":\"6\",\"interval\":\" 30 \",\"dock\":\"a.b,c.d\"}"));
        assertEquals(200, r.status);
        assertEquals(40, Prefs.of(app).getString("title", "").length());
        assertEquals("6", Prefs.of(app).getString("layout", ""));
        // unreadable values: ignored, the existing config stays
        r = call(routes, TestReq.post("/api/config").json("{\"layout\":\"abc\",\"interval\":\"x\"}"));
        assertEquals(200, r.status);
        assertEquals("6", Prefs.of(app).getString("layout", ""));
    }

    @Test
    public void toIntParsing() {
        assertNull(ConfigApi.toInt(null));
        assertNull(ConfigApi.toInt("x"));
        assertEquals(Integer.valueOf(7), ConfigApi.toInt(" 7 "));
    }

    @Test
    public void haDiscoveryNamesTheTvAddressOrAPlaceholder() {
        assertTrue(ConfigApi.haDiscovery("").contains("\"base_url\":\"http://TV_IP:8080\""));
        assertTrue(ConfigApi.haDiscovery("192.168.1.25").contains("\"base_url\":\"http://192.168.1.25:8080\""));
    }
}
