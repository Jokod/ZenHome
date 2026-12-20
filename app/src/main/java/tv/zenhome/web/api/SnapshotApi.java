package tv.zenhome.web.api;

import android.content.Context;

import java.util.Locale;

import tv.zenhome.web.Auth;
import tv.zenhome.web.Json;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.RateLimiter;
import tv.zenhome.web.Reply;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.config.DockConfig;
import tv.zenhome.config.PinStore;
import tv.zenhome.config.SnapshotStore;
import tv.zenhome.config.StatusJson;
import tv.zenhome.config.Validators;

/** Configuration snapshots: create, delete, restore. Always with the PIN in the header. */
public final class SnapshotApi {

    private final Context app;
    private final RateLimiter saves;

    public SnapshotApi(Context app) {
        this(app, new RateLimiter(10, 60_000L, 256, RateLimiter.SYSTEM));
    }

    public SnapshotApi(Context app, RateLimiter saves) {
        this.app = app;
        this.saves = saves;
    }

    public void register(Routes r) {
        r.add("POST", "/api/snapshot", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return save(req); }
        });
        r.add("DELETE", "/api/snapshot", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return delete(req); }
        });
        r.add("POST", "/api/restore", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return restore(req); }
        });
    }

    /** Destructive or write actions: the cookie alone is not enough. */
    private boolean pinHeaderOk(MiniHttp.Request req) {
        return PinStore.check(app, req.header("x-zen-pin"));
    }

    private MiniHttp.Response save(MiniHttp.Request req) {
        if (!pinHeaderOk(req)) return MiniHttp.Response.error(401, "PIN header required");
        String ip = Auth.normalizeIp(req.remoteIp);
        if (saves.isLimited(ip)) return MiniHttp.Response.error(429, "Too many snapshots — retry later");
        Json body = Json.parse(req.bodyUtf8());
        String label = Route.param(req, body, "label");
        String which = Route.param(req, body, "which");
        String id;
        if (which != null && which.length() > 0 && !"new".equalsIgnoreCase(which)) {
            String w = which.trim().toLowerCase(Locale.ROOT);
            if ("factory".equals(w) || "defaults".equals(w) || !Validators.isValidSnapId(w)) {
                return MiniHttp.Response.error(400, "invalid snapshot id");
            }
            SnapshotStore.save(app, w, label);
            id = w;
        } else {
            id = SnapshotStore.saveNew(app, label);
        }
        saves.hit(ip);
        return MiniHttp.Response.json(200, "{\"ok\":true,\"saved\":" + Json.quote(id)
                + ",\"snapshots\":" + SnapshotStore.json(app) + "}");
    }

    private MiniHttp.Response delete(MiniHttp.Request req) {
        if (!pinHeaderOk(req)) return MiniHttp.Response.error(401, "PIN header required");
        String which = Route.param(req, Json.parse(req.bodyUtf8()), "which");
        if (which == null || which.length() == 0) return MiniHttp.Response.error(400, "missing which");
        try {
            SnapshotStore.delete(app, which);
        } catch (IllegalArgumentException e) {
            return MiniHttp.Response.error(400, Reply.messageOr(e, "delete failed"));
        }
        return MiniHttp.Response.json(200, "{\"ok\":true,\"snapshots\":" + SnapshotStore.json(app) + "}");
    }

    private MiniHttp.Response restore(MiniHttp.Request req) {
        if (!pinHeaderOk(req)) return MiniHttp.Response.error(401, "PIN header required");
        Json body = Json.parse(req.bodyUtf8());
        String which = Route.param(req, body, "which");
        if (which == null || which.length() == 0) which = "factory";
        if (!Validators.isValidSnapId(which)) return MiniHttp.Response.error(400, "invalid which");
        try {
            if ("defaults".equals(which)) {
                boolean clearWalls = "true".equalsIgnoreCase(body.str("clear_walls"))
                        || "1".equals(req.queryParam("clear_walls"));
                DockConfig.resetDefaults(app, clearWalls);
            } else {
                SnapshotStore.restore(app, which);
            }
        } catch (IllegalStateException e) {
            return MiniHttp.Response.error(400, Reply.messageOr(e, "restore failed"));
        }
        return MiniHttp.Response.json(200, StatusJson.build(app));
    }
}
