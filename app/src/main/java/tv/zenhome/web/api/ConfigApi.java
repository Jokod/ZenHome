package tv.zenhome.web.api;

import android.content.Context;
import android.content.Intent;

import tv.zenhome.web.Json;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Reply;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.config.AppInfo;
import tv.zenhome.config.DockConfig;
import tv.zenhome.config.PinStore;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.StatusJson;

/** TV status, home screen configuration, PIN, logout, Home Assistant discovery. */
public final class ConfigApi {

    private static final String COOKIE_ATTRS = "; Path=/; HttpOnly; SameSite=Strict; Max-Age=";

    private final Context app;

    public ConfigApi(Context app) {
        this.app = app;
    }

    public void register(Routes r) {
        r.add("GET", "/api/status", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                MiniHttp.Response res = MiniHttp.Response.json(200, StatusJson.build(app));
                String pin = req.header("x-zen-pin");
                if (pin != null && PinStore.check(app, pin)) {
                    // HttpOnly: the JS keeps the PIN in sessionStorage; the cookie serves the <img> requests
                    res.header("Set-Cookie", "zen_pin=" + pin.trim() + COOKIE_ATTRS + "86400");
                }
                return res;
            }
        });
        r.add("GET", "/api/ha", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                return MiniHttp.Response.json(200, haDiscovery(NetUtil.localIpv4()));
            }
        });
        r.add("POST", "/api/config", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return postConfig(req); }
        });
        r.add("POST", "/api/logout", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                return Reply.ok().header("Set-Cookie", "zen_pin=" + COOKIE_ATTRS + "0");
            }
        });
        r.add("POST", "/api/pin/regenerate", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                PinStore.regenerate(app);
                app.sendBroadcast(new Intent(AppInfo.ACTION_RELOAD));
                String newPin = PinStore.get(app);
                return MiniHttp.Response.json(200, "{\"ok\":true,\"pin\":" + Json.quote(newPin) + "}")
                        .header("Set-Cookie", "zen_pin=" + newPin + COOKIE_ATTRS + "86400");
            }
        });
    }

    private MiniHttp.Response postConfig(MiniHttp.Request req) {
        Json body = Json.parse(req.bodyUtf8());
        String titleMode = body.str("title_mode");
        if (titleMode != null && !("device".equals(titleMode) || "custom".equals(titleMode) || "none".equals(titleMode))) {
            return MiniHttp.Response.error(400, "invalid title_mode");
        }
        String title = body.str("title");
        if (title != null && title.length() > 40) title = title.substring(0, 40);
        String dock = body.str("dock");
        if (dock != null && dock.length() > 500) return MiniHttp.Response.error(400, "dock too long");
        Integer layout = toInt(body.str("layout"));
        Integer interval = toInt(body.str("interval"));
        DockConfig.apply(app, titleMode, title, layout, dock, interval);
        return MiniHttp.Response.json(200, StatusJson.build(app));
    }

    /** An integer, or null if missing or unreadable (the existing value is then kept). */
    static Integer toInt(String s) {
        if (s == null) return null;
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** API entry points for Home Assistant (the TV address is derived from the network). */
    static String haDiscovery(String ip) {
        String base = ip.isEmpty() ? ("http://TV_IP:" + AppInfo.PORT) : ("http://" + ip + ":" + AppInfo.PORT);
        return "{"
                + "\"ok\":true,"
                + "\"name\":\"Zen Home\","
                + "\"base_url\":" + Json.quote(base) + ","
                + "\"auth_header\":\"X-Zen-Pin\","
                + "\"endpoints\":{"
                + "\"status\":\"GET /api/status\","
                + "\"config\":\"POST /api/config\","
                + "\"key\":\"POST /api/key\","
                + "\"launch\":\"POST /api/launch\","
                + "\"apps\":\"GET /api/apps\","
                + "\"apk\":\"POST /api/apk?name=app.apk (raw body, max " + (MiniHttp.MAX_APK_BYTES / (1024 * 1024)) + " MB)\","
                + "\"inputs\":\"POST /api/inputs\","
                + "\"settings\":\"POST /api/settings\","
                + "\"walls_upload\":\"POST /api/walls?name=photo.jpg (raw body)\","
                + "\"walls_delete\":\"DELETE /api/walls?name=photo.jpg\","
                + "\"walls_clear\":\"POST /api/walls/clear\""
                + "},"
                + "\"keys\":[\"home\",\"back\",\"up\",\"down\",\"left\",\"right\",\"ok\",\"menu\","
                + "\"vol_up\",\"vol_down\",\"mute\",\"input\","
                + "\"power\",\"sleep\",\"wake\",\"play\",\"pause\",\"play_pause\",\"stop\","
                + "\"next\",\"prev\",\"forward\",\"rewind\",\"ch_up\",\"ch_down\"],"
                + "\"example_key\":{\"key\":\"home\"},"
                + "\"example_launch\":{\"pkg\":\"com.netflix.ninja\"},"
                + "\"mqtt\":{\"docs\":\"docs/mqtt.md\",\"cmd_topic\":\"zenhome/<device_id>/cmd\",\"state_topic\":\"zenhome/<device_id>/state\"}"
                + "}";
    }
}
