package tv.zenhome.web;

import android.content.Context;

import java.util.Map;

import tv.zenhome.web.api.AppsApi;
import tv.zenhome.web.api.ConfigApi;
import tv.zenhome.web.api.MqttApi;
import tv.zenhome.web.api.RemoteApi;
import tv.zenhome.web.api.SnapshotApi;
import tv.zenhome.web.api.WallsApi;
import tv.zenhome.config.NetUtil;
import tv.zenhome.config.PinStore;

/** HTTP router of the Zen Home web panel: local network, PIN, static files, then a route table. */
public final class WebPanel implements MiniHttp.Handler {

    private final Auth auth;
    private final StaticAssets assets;
    private final Routes routes = new Routes();
    private final AppsApi apps;

    public WebPanel(final Context context) {
        this(context.getApplicationContext(), null, null, null);
    }

    /** Injectable parts for tests: null means the production ones. */
    WebPanel(final Context app, Auth auth, StaticAssets assets, AppsApi apps) {
        this.auth = auth != null ? auth : new Auth(new Auth.Pins() {
            public boolean check(String pin) { return PinStore.check(app, pin); }
        });
        this.assets = assets != null ? assets : new StaticAssets(app.getAssets()::open);
        this.apps = apps != null ? apps : new AppsApi(app);
        new ConfigApi(app).register(routes);
        this.apps.register(routes);
        new RemoteApi(app).register(routes);
        new SnapshotApi(app).register(routes);
        new MqttApi(app).register(routes);
        new WallsApi(app).register(routes);
    }

    private static boolean onLan(String ip) {
        return NetUtil.isPrivateIp(Auth.normalizeIp(ip));
    }

    private static String cleanPath(String path) {
        if (path == null || path.isEmpty()) path = "/";
        while (path.contains("//")) path = path.replace("//", "/");
        return path;
    }

    /** Local network and authentication before the body is read: critical for POST /api/apk (up to 300 MB). */
    @Override
    public MiniHttp.Response beforeBody(String method, String path, Map<String, String> headers, String remoteIp) {
        path = cleanPath(path);
        if (!onLan(remoteIp)) return MiniHttp.Response.error(403, "LAN only");
        // nothing to block early for static files and OPTIONS
        if (!path.startsWith("/api/")) return null;
        if (auth.blocked(remoteIp)) return auth.tooMany(remoteIp);
        if ("POST".equals(method) && "/api/apk".equals(path)) {
            // header PIN only (no cookie): mitigates CSRF even if SameSite is lax
            if (!auth.pinOk(Auth.headerPin(headers))) {
                auth.fail(remoteIp);
                return Reply.pinRequired("PIN header required");
            }
            MiniHttp.Response refused = apps.gate(remoteIp);
            if (refused != null) return refused;
            auth.succeed(remoteIp);
            return null;
        }
        // other APIs with a body: require auth before accepting the body
        if ("POST".equals(method) || "DELETE".equals(method) || "PUT".equals(method)) {
            if (!auth.authorizedHeaders(headers)) {
                auth.fail(remoteIp);
                return Reply.pinRequired("PIN required");
            }
            auth.succeed(remoteIp);
        }
        return null;
    }

    @Override
    public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
        if ("OPTIONS".equals(req.method)) {
            return new MiniHttp.Response(204, "text/plain", new byte[0]);
        }
        if (!onLan(req.remoteIp)) return MiniHttp.Response.error(403, "LAN only");
        String path = cleanPath(req.path);
        if (!path.equals(req.path)) {   // "//api//x" becomes "/api/x" before any decision (auth included)
            req = new MiniHttp.Request(req.method, path, req.query, req.headers, req.body, req.bodyFile, req.remoteIp);
        }

        if ("GET".equals(req.method) && StaticAssets.isStatic(path)) return assets.serve(path);
        if (!path.startsWith("/api/")) return Reply.notFound();

        if (auth.blocked(req.remoteIp)) return auth.tooMany(req.remoteIp);
        if (!auth.authorized(req)) {
            // an image GET with an expired cookie does not count: avoids locking out a panel left open
            boolean count = req.header("x-zen-pin") != null
                    || !"GET".equals(req.method)
                    || !path.startsWith("/api/walls/");
            if (count) auth.fail(req.remoteIp);
            return Reply.pinRequired("PIN required");
        }
        auth.succeed(req.remoteIp);
        Route route = routes.find(req.method, path);
        return route == null ? Reply.notFound() : route.handle(req);
    }
}
