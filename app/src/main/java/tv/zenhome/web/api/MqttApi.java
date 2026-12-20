package tv.zenhome.web.api;

import android.content.Context;

import tv.zenhome.mqtt.MqttBridge;
import tv.zenhome.web.Json;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.config.MqttConfig;
import tv.zenhome.config.StatusJson;
import tv.zenhome.config.Validators;

/** MQTT settings (Home Assistant). */
public final class MqttApi {

    /** Restarts the MQTT link (in production: MqttBridge). */
    public interface Bridge {
        void restart();
    }

    private final Context app;
    private final Bridge bridge;

    public MqttApi(final Context app) {
        this(app, new Bridge() {
            public void restart() { MqttBridge.get(app).restart(); }
        });
    }

    public MqttApi(Context app, Bridge bridge) {
        this.app = app;
        this.bridge = bridge;
    }

    public void register(Routes r) {
        r.add("POST", "/api/mqtt", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return post(req); }
        });
        r.add("POST", "/api/mqtt/restart", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                bridge.restart();
                return MiniHttp.Response.json(200, StatusJson.build(app));
            }
        });
    }

    private static Boolean toBool(String s) {
        if (s == null) return null;
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    private MiniHttp.Response post(MiniHttp.Request req) {
        Json body = Json.parse(req.bodyUtf8());
        Boolean enabled = toBool(body.str("enabled"));
        String host = body.str("host");
        if (host != null && host.length() > 0 && !Validators.isValidMqttHost(host)) {
            return MiniHttp.Response.error(400, "invalid MQTT host");
        }
        Integer port = ConfigApi.toInt(body.str("port"));
        String user = body.str("user");
        if (user != null && user.length() > 128) return MiniHttp.Response.error(400, "user too long");
        String pass = body.str("pass");
        if (pass != null && pass.length() > 256) return MiniHttp.Response.error(400, "pass too long");
        if (pass != null && pass.length() == 0 && "true".equalsIgnoreCase(body.str("keep_pass"))) {
            pass = null;   // field left empty: keep the stored password
        }
        Boolean discovery = toBool(body.str("discovery"));
        String prefix = body.str("prefix");
        if (prefix != null && !prefix.matches("[A-Za-z0-9_./-]{1,64}")) {
            return MiniHttp.Response.error(400, "invalid discovery prefix");
        }
        MqttConfig.apply(app, enabled, host, port, user, pass, discovery, prefix);
        return MiniHttp.Response.json(200, StatusJson.build(app));
    }
}
