package tv.zenhome.web.api;

import android.content.Context;

import tv.zenhome.TextService;
import tv.zenhome.web.Json;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Reply;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.actions.AppLauncher;
import tv.zenhome.actions.KeyInjector;

/** Remote control: keys, remote keyboard, accessibility settings. */
public final class RemoteApi {

    /** Remote keyboard (in production: the TextService accessibility service). */
    public interface Keyboard {
        String state();

        String setText(String text, boolean append, boolean enter) throws Exception;
    }

    private static final Keyboard ACCESSIBILITY = new Keyboard() {
        public String state() { return TextService.state(); }
        public String setText(String text, boolean append, boolean enter) throws Exception {
            return TextService.setText(text, append, enter);
        }
    };

    private final Context app;
    private final Keyboard keyboard;

    public RemoteApi(Context app) {
        this(app, ACCESSIBILITY);
    }

    public RemoteApi(Context app, Keyboard keyboard) {
        this.app = app;
        this.keyboard = keyboard;
    }

    public void register(Routes r) {
        r.add("POST", "/api/key", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                String key = Route.param(req, Json.parse(req.bodyUtf8()), "key");
                if (key == null || !key.matches("(?i)[a-z0-9_]{1,32}")) {
                    return MiniHttp.Response.error(400, "invalid key");
                }
                String done = KeyInjector.send(app, key);
                return MiniHttp.Response.json(200, "{\"ok\":true,\"key\":" + Json.quote(done) + "}");
            }
        });
        r.add("GET", "/api/text", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                return MiniHttp.Response.json(200, keyboard.state());
            }
        });
        r.add("POST", "/api/text", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                Json body = Json.parse(req.bodyUtf8());
                boolean append = "true".equals(body.str("append"));
                boolean enter = "true".equals(body.str("enter"));
                try {
                    String res = keyboard.setText(body.str("text"), append, enter);
                    return MiniHttp.Response.json(200,
                            "{\"ok\":true,\"enter\":" + !"enter-unsupported".equals(res) + "}");
                } catch (IllegalStateException | IllegalArgumentException e) {
                    return MiniHttp.Response.error(409, e.getMessage());
                }
            }
        });
        r.add("POST", "/api/a11y", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                AppLauncher.openAccessibilitySettings(app);
                return Reply.ok();
            }
        });
    }
}
