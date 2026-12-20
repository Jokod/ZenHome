package tv.zenhome.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class AuthTest {

    private static final Auth.Pins PIN_1234 = new Auth.Pins() {
        public boolean check(String pin) { return "1234".equals(pin == null ? null : pin.trim()); }
    };

    private static final class Clock implements RateLimiter.Clock {
        long t = 1000;
        public long now() { return t; }
    }

    @Test
    public void normalizeIp() {
        assertEquals("", Auth.normalizeIp(null));
        assertEquals("192.168.1.1", Auth.normalizeIp("::ffff:192.168.1.1"));
        assertEquals("192.168.1.1", Auth.normalizeIp("192.168.1.1"));
        assertEquals("fe80::1", Auth.normalizeIp("fe80::1"));
    }

    @Test
    public void headerPinAndCookie() {
        assertNull(Auth.headerPin(null));
        Map<String, String> h = new HashMap<>();
        assertNull(Auth.headerPin(h));
        h.put("x-zen-pin", "1234");
        assertEquals("1234", Auth.headerPin(h));
        assertNull(Auth.pinFromCookie(null));
        assertNull(Auth.pinFromCookie(""));
        assertNull(Auth.pinFromCookie("a=b; c=d"));
        assertEquals("1234", Auth.pinFromCookie("a=b;  zen_pin=1234; c=d"));
    }

    @Test
    public void authorizedHeadersUsesHeaderThenCookie() {
        Auth a = new Auth(PIN_1234);
        assertFalse(a.authorizedHeaders(null));
        Map<String, String> h = new HashMap<>();
        assertFalse(a.authorizedHeaders(h));
        h.put("x-zen-pin", "1234");
        assertTrue(a.authorizedHeaders(h));
        h.put("x-zen-pin", "");
        h.put("cookie", "zen_pin=1234");
        assertTrue(a.authorizedHeaders(h));
        h.put("x-zen-pin", "9999");                    // a wrong header is not rescued by the cookie
        assertFalse(a.authorizedHeaders(h));
        assertTrue(a.pinOk("1234"));
        assertFalse(a.pinOk("0000"));
    }

    @Test
    public void authorizedRequests() {
        Auth a = new Auth(PIN_1234);
        assertTrue(a.authorized(TestReq.get("/api/status").pin("1234").build()));
        assertFalse(a.authorized(TestReq.get("/api/status").query("pin=1234").build()));          // query PIN: images only
        assertTrue(a.authorized(TestReq.get("/api/walls/a.jpg").query("pin=1234").build()));
        assertFalse(a.authorized(TestReq.post("/api/walls/a.jpg").query("pin=1234").build()));
        assertFalse(a.authorized(TestReq.get("/api/walls/a.jpg").query("pin=0000").build()));
        // APK upload: header only, the cookie is not enough
        assertTrue(a.authorized(TestReq.post("/api/apk").pin("1234").build()));
        assertFalse(a.authorized(TestReq.post("/api/apk").header("cookie", "zen_pin=1234").build()));
        assertTrue(a.authorized(TestReq.get("/api/status").header("cookie", "zen_pin=1234").build()));
    }

    @Test
    public void blockingPerIpAndGlobal() {
        Clock c = new Clock();
        Auth a = new Auth(PIN_1234, new RateLimiter(2, 1000, 10, c), new RateLimiter(3, 5000, 1, c));
        assertFalse(a.blocked("10.0.0.1"));
        a.fail("10.0.0.1");
        a.fail("::ffff:10.0.0.1");
        assertTrue(a.blocked("10.0.0.1"));
        assertFalse(a.blocked("10.0.0.2"));
        MiniHttp.Response r = a.tooMany("10.0.0.1");
        assertEquals(429, r.status);
        assertEquals("1", r.headers.get("Retry-After"));
        a.succeed("10.0.0.1");
        assertFalse(a.blocked("10.0.0.1"));
        a.fail("10.0.0.2");                              // 3rd global failure: everyone is blocked
        assertTrue(a.blocked("10.0.0.3"));
        assertEquals("5", a.tooMany("10.0.0.3").headers.get("Retry-After"));
        c.t += 5001;
        assertFalse(a.blocked("10.0.0.3"));
    }
}
