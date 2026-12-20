package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.RateLimiter;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;
import tv.zenhome.config.Validators;

public class SnapshotApiTest extends ApiTestBase {

    private Routes routes;
    private RateLimiter saves;

    @Before
    public void setUp() {
        saves = new RateLimiter(2, 60_000L, 10, RateLimiter.SYSTEM);
        routes = new Routes();
        new SnapshotApi(app, saves).register(routes);
        new SnapshotApi(app).register(new Routes());           // default constructor
    }

    private TestReq withPin(TestReq r) { return r.pin(pin()); }

    @Test
    public void everyActionNeedsThePinHeader() throws Exception {
        assertEquals(401, call(routes, TestReq.post("/api/snapshot")).status);
        assertEquals(401, call(routes, TestReq.delete("/api/snapshot")).status);
        assertEquals(401, call(routes, TestReq.post("/api/restore")).status);
    }

    @Test
    public void saveCreatesANewPointOrOverwritesANamedOne() throws Exception {
        MiniHttp.Response r = call(routes, withPin(TestReq.post("/api/snapshot").json("{\"label\":\"Avant film\"}")));
        assertEquals(200, r.status);
        assertTrue(body(r).contains("\"saved\":\"s"));
        assertTrue(body(r).contains("Avant film"));
        r = call(routes, withPin(TestReq.post("/api/snapshot").json("{\"which\":\"New\"}")));
        assertEquals(200, r.status);
        saves.clear("192.168.1.50");
        assertEquals(200, call(routes, withPin(TestReq.post("/api/snapshot").json("{\"which\":\"\"}"))).status);   // empty = new point
        saves.clear("192.168.1.50");                               // the quota is 2 saves per minute
        r = call(routes, withPin(TestReq.post("/api/snapshot").query("which=mine&label=x")));
        assertTrue(body(r).contains("\"saved\":\"mine\""));
    }

    @Test
    public void saveRefusesReservedOrInvalidIds() throws Exception {
        for (String which : new String[] {"factory", "defaults", "9bad", "bad id"}) {
            MiniHttp.Response r = call(routes, withPin(TestReq.post("/api/snapshot").json("{\"which\":\"" + which + "\"}")));
            assertEquals(which, 400, r.status);
            assertTrue(body(r).contains("invalid snapshot id"));
        }
    }

    @Test
    public void saveIsRateLimitedPerClient() throws Exception {
        call(routes, withPin(TestReq.post("/api/snapshot")));
        call(routes, withPin(TestReq.post("/api/snapshot")));
        MiniHttp.Response r = call(routes, withPin(TestReq.post("/api/snapshot")));
        assertEquals(429, r.status);
        assertEquals(200, call(routes, withPin(TestReq.post("/api/snapshot").ip("192.168.1.99"))).status);
    }

    @Test
    public void deleteValidatesThenRemoves() throws Exception {
        assertTrue(body(call(routes, withPin(TestReq.delete("/api/snapshot")))).contains("missing which"));
        assertTrue(body(call(routes, withPin(TestReq.delete("/api/snapshot").json("{\"which\":\"\"}")))).contains("missing which"));
        MiniHttp.Response r = call(routes, withPin(TestReq.delete("/api/snapshot").json("{\"which\":\"factory\"}")));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("cannot delete factory"));
        saves.clear("192.168.1.50");
        call(routes, withPin(TestReq.post("/api/snapshot").query("which=gone")));
        r = call(routes, withPin(TestReq.delete("/api/snapshot").query("which=gone")));
        assertEquals(200, r.status);
        assertFalse(body(r).contains("gone"));
    }

    @Test
    public void restoreHandlesEveryKindOfPoint() throws Exception {
        assertEquals(400, call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"bad id\"}"))).status);
        MiniHttp.Response r = call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"nothere\"}")));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("no snapshot: nothere"));
        saves.clear("192.168.1.50");
        call(routes, withPin(TestReq.post("/api/snapshot").query("which=keep")));
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"keep\"}"))).status);
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore"))).status);                   // without "which": factory
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"\"}"))).status);
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"defaults\"}"))).status);
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore").json("{\"which\":\"defaults\",\"clear_walls\":\"true\"}"))).status);
        assertEquals(200, call(routes, withPin(TestReq.post("/api/restore").query("which=defaults&clear_walls=1"))).status);
        assertTrue(Validators.isValidSnapId("keep"));
    }
}
