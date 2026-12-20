package tv.zenhome.web;

import java.util.Map;

/**
 * PIN authentication and attempt limiting.
 * The PIN is read from the X-Zen-Pin header, then from the zen_pin cookie; the query string (?pin=) is accepted
 * only for images (img tags cannot send headers).
 */
public final class Auth {

    /** PIN check (in production: the PIN stored on the TV). */
    public interface Pins {
        boolean check(String pin);
    }

    private static final String GLOBAL_KEY = "*";
    private static final int MAX_TRACKED_IPS = 256;

    private final Pins pins;
    /** PIN failures: a cap per IP, plus a global cap (against an attacker who changes address). */
    private final RateLimiter perIp;
    private final RateLimiter global;

    public Auth(Pins pins) {
        this(pins,
                new RateLimiter(12, 60_000L, MAX_TRACKED_IPS, RateLimiter.SYSTEM),
                new RateLimiter(60, 10 * 60_000L, 1, RateLimiter.SYSTEM));
    }

    Auth(Pins pins, RateLimiter perIp, RateLimiter global) {
        this.pins = pins;
        this.perIp = perIp;
        this.global = global;
    }

    /** ::ffff:192.168.1.1 becomes 192.168.1.1; null becomes empty. */
    public static String normalizeIp(String ip) {
        if (ip == null) return "";
        int idx = ip.lastIndexOf(':');
        if (ip.contains(".") && idx >= 0) return ip.substring(idx + 1);
        return ip;
    }

    public static String headerPin(Map<String, String> headers) {
        if (headers == null) return null;
        return headers.get("x-zen-pin");
    }

    static String pinFromCookie(String cookie) {
        if (cookie == null || cookie.length() == 0) return null;
        for (String part : cookie.split(";")) {
            String p = part.trim();
            if (p.startsWith("zen_pin=")) return p.substring("zen_pin=".length());
        }
        return null;
    }

    public boolean pinOk(String pin) {
        return pins.check(pin);
    }

    /** PIN from the header, or else from the cookie. */
    public boolean authorizedHeaders(Map<String, String> headers) {
        String pin = headerPin(headers);
        if (pin == null || pin.length() == 0) {
            pin = pinFromCookie(headers != null ? headers.get("cookie") : null);
        }
        return pins.check(pin);
    }

    public boolean authorized(MiniHttp.Request req) {
        // APK install: header PIN only (never the cookie alone)
        if ("POST".equals(req.method) && "/api/apk".equals(req.path)) {
            return pins.check(req.header("x-zen-pin"));
        }
        return authorizedHeaders(req.headers)
                || (pinFromQueryAllowed(req) && pins.check(req.queryParam("pin")));
    }

    private static boolean pinFromQueryAllowed(MiniHttp.Request req) {
        return "GET".equals(req.method) && req.path.startsWith("/api/walls/");
    }

    public boolean blocked(String ip) {
        return perIp.isLimited(normalizeIp(ip)) || global.isLimited(GLOBAL_KEY);
    }

    /** 429 "too many attempts" with the remaining delay in Retry-After. */
    public MiniHttp.Response tooMany(String ip) {
        long ms = Math.max(perIp.retryAfterMs(normalizeIp(ip)), global.retryAfterMs(GLOBAL_KEY));
        return MiniHttp.Response.error(429, "Too many attempts — retry later")
                .header("Retry-After", String.valueOf((ms + 999) / 1000));
    }

    public void fail(String ip) {
        perIp.hit(normalizeIp(ip));
        global.hit(GLOBAL_KEY);
    }

    /** Success: the IP counter restarts from zero (the global cap is not reset). */
    public void succeed(String ip) {
        perIp.clear(normalizeIp(ip));
    }
}
