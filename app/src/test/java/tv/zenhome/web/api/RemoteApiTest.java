package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;

public class RemoteApiTest extends ApiTestBase {

    private Routes routes;
    private String lastText;
    private boolean lastAppend, lastEnter;
    private Exception failure;
    private String result = "ok";

    @Before
    public void setUp() {
        routes = new Routes();
        new RemoteApi(app, new RemoteApi.Keyboard() {
            public String state() { return "{\"ok\":true,\"enabled\":false}"; }
            public String setText(String text, boolean append, boolean enter) throws Exception {
                lastText = text; lastAppend = append; lastEnter = enter;
                if (failure != null) throw failure;
                return result;
            }
        }).register(routes);
    }

    @Test
    public void keyIsValidatedThenSent() throws Exception {
        assertEquals(400, call(routes, TestReq.post("/api/key")).status);
        assertEquals(400, call(routes, TestReq.post("/api/key").json("{\"key\":\"a b\"}")).status);
        MiniHttp.Response r = call(routes, TestReq.post("/api/key").json("{\"key\":\"vol_up\"}"));
        assertEquals("{\"ok\":true,\"key\":\"vol_up\"}", body(r));
        r = call(routes, TestReq.post("/api/key").query("key=mute"));
        assertEquals("{\"ok\":true,\"key\":\"mute\"}", body(r));
    }

    @Test(expected = IllegalArgumentException.class)
    public void unknownKeyFails() throws Exception {
        call(routes, TestReq.post("/api/key").json("{\"key\":\"nope\"}"));
    }

    @Test
    public void textStateIsServed() throws Exception {
        assertEquals("{\"ok\":true,\"enabled\":false}", body(call(routes, TestReq.get("/api/text"))));
    }

    @Test
    public void textIsSentWithItsFlags() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.post("/api/text").json("{\"text\":\"salut\",\"append\":true,\"enter\":true}"));
        assertEquals("{\"ok\":true,\"enter\":true}", body(r));
        assertEquals("salut", lastText);
        assertTrue(lastAppend && lastEnter);
        result = "enter-unsupported";
        r = call(routes, TestReq.post("/api/text").json("{\"text\":\"x\",\"append\":false}"));
        assertEquals("{\"ok\":true,\"enter\":false}", body(r));
        assertTrue(!lastAppend && !lastEnter);
    }

    @Test
    public void textRefusalsBecome409() throws Exception {
        failure = new IllegalStateException("no active text field on the TV");
        MiniHttp.Response r = call(routes, TestReq.post("/api/text").json("{\"text\":\"x\"}"));
        assertEquals(409, r.status);
        assertTrue(body(r).contains("no active text field"));
        failure = new IllegalArgumentException("text too long");
        assertEquals(409, call(routes, TestReq.post("/api/text").json("{\"text\":\"x\"}")).status);
    }

    @Test(expected = java.io.IOException.class)
    public void otherTextFailuresPropagate() throws Exception {
        failure = new java.io.IOException("disque");
        call(routes, TestReq.post("/api/text").json("{\"text\":\"x\"}"));
    }

    @Test
    public void a11ySettingsOpen() throws Exception {
        assertEquals(200, call(routes, TestReq.post("/api/a11y")).status);
    }

    @Test
    public void defaultKeyboardIsTheAccessibilityService() throws Exception {
        Routes real = new Routes();
        new RemoteApi(app).register(real);
        assertTrue(body(call(real, TestReq.get("/api/text"))).contains("\"enabled\":false"));
        assertEquals(409, call(real, TestReq.post("/api/text").json("{\"text\":\"x\"}")).status);   // service not enabled

        tv.zenhome.TextService svc = tv.zenhome.TextServiceFixture.connect(true);
        try {
            assertTrue(body(call(real, TestReq.get("/api/text"))).contains("\"field\":true"));
            assertEquals(200, call(real, TestReq.post("/api/text").json("{\"text\":\"x\"}")).status);
        } finally {
            tv.zenhome.TextServiceFixture.disconnect(svc);
        }
    }
}
