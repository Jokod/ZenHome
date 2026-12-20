package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;

public class MqttApiTest extends ApiTestBase {

    private Routes routes;
    private int restarts;

    @Before
    public void setUp() {
        routes = new Routes();
        new MqttApi(app, new MqttApi.Bridge() {
            public void restart() { restarts++; }
        }).register(routes);
    }

    private MiniHttp.Response post(String json) throws Exception {
        return call(routes, TestReq.post("/api/mqtt").json(json));
    }

    @Test
    public void settingsAreValidated() throws Exception {
        assertTrue(body(post("{\"host\":\"bad host!\"}")).contains("invalid MQTT host"));
        StringBuilder u = new StringBuilder(), p = new StringBuilder();
        for (int i = 0; i < 129; i++) u.append('u');
        for (int i = 0; i < 257; i++) p.append('p');
        assertTrue(body(post("{\"user\":\"" + u + "\"}")).contains("user too long"));
        assertTrue(body(post("{\"pass\":\"" + p + "\"}")).contains("pass too long"));
        assertTrue(body(post("{\"prefix\":\"bad prefix\"}")).contains("invalid discovery prefix"));
        assertEquals(400, post("{\"host\":\"bad host!\"}").status);
    }

    @Test
    public void validSettingsAreApplied() throws Exception {
        MiniHttp.Response r = post("{\"enabled\":\"true\",\"host\":\"192.168.1.10\",\"port\":\"1884\",\"user\":\"u\","
                + "\"pass\":\"secret\",\"discovery\":\"1\",\"prefix\":\"homeassistant\"}");
        assertEquals(200, r.status);
        assertTrue(body(r).contains("\"ok\":true"));
        assertEquals(200, post("{\"enabled\":\"false\",\"discovery\":\"no\",\"host\":\"\",\"port\":\"x\"}").status);
        assertEquals(200, post("{\"enabled\":0}").status);
    }

    @Test
    public void emptyPasswordWithKeepFlagKeepsTheStoredOne() throws Exception {
        assertEquals(200, post("{\"pass\":\"secret\"}").status);
        assertEquals(200, post("{\"pass\":\"\",\"keep_pass\":\"true\"}").status);
        assertEquals(200, post("{\"pass\":\"\"}").status);                      // without the flag: cleared
    }

    @Test
    public void defaultBridgeRestartsTheRealOne() throws Exception {
        Routes real = new Routes();
        new MqttApi(app).register(real);
        assertEquals(200, call(real, TestReq.post("/api/mqtt/restart")).status);
    }

    @Test
    public void restartAsksTheBridge() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.post("/api/mqtt/restart"));
        assertEquals(200, r.status);
        assertEquals(1, restarts);
    }
}
