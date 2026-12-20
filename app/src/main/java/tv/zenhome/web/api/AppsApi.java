package tv.zenhome.web.api;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

import tv.zenhome.web.Auth;
import tv.zenhome.web.Json;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.RateLimiter;
import tv.zenhome.web.Reply;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.actions.ApkInstaller;
import tv.zenhome.actions.AppCatalog;
import tv.zenhome.actions.AppLauncher;
import tv.zenhome.config.PinStore;
import tv.zenhome.config.Validators;

/** Applications: list, launch, Play Store, Android settings, APK upload. */
public final class AppsApi {

    /** Installs an APK or APKM (in production: PackageInstaller through ApkInstaller). */
    public interface Installer {
        boolean isValid(File apk);

        void install(Context c, File apk) throws Exception;
    }

    private static final Installer SYSTEM_INSTALLER = new Installer() {
        public boolean isValid(File apk) { return ApkInstaller.isValidPackage(apk); }
        public void install(Context c, File apk) throws Exception { ApkInstaller.install(c, apk); }
    };

    private final Context app;
    private final Installer installer;
    private final RateLimiter uploads;
    private final Object installLock = new Object();
    private volatile boolean busy;

    public AppsApi(Context app) {
        this(app, SYSTEM_INSTALLER, new RateLimiter(3, 15 * 60_000L, 256, RateLimiter.SYSTEM));
    }

    public AppsApi(Context app, Installer installer, RateLimiter uploads) {
        this.app = app;
        this.installer = installer;
        this.uploads = uploads;
    }

    public void register(Routes r) {
        r.add("GET", "/api/apps", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                return MiniHttp.Response.json(200, AppCatalog.json(app));
            }
        });
        r.add("POST", "/api/apk", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception { return uploadApk(req); }
        });
        r.add("POST", "/api/launch", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                String pkg = Route.param(req, Json.parse(req.bodyUtf8()), "pkg");
                if (!Validators.isValidPackageName(pkg)) return MiniHttp.Response.error(400, "invalid package");
                AppLauncher.launch(app, pkg);
                return MiniHttp.Response.json(200, "{\"ok\":true,\"pkg\":" + Json.quote(pkg) + "}");
            }
        });
        r.add("POST", "/api/uninstall", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                String pkg = Route.param(req, Json.parse(req.bodyUtf8()), "pkg");
                AppLauncher.uninstall(app, pkg);
                return MiniHttp.Response.json(200, "{\"ok\":true,\"pkg\":" + Json.quote(pkg.trim()) + "}");
            }
        });
        r.add("POST", "/api/store", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                String pkg = Route.param(req, Json.parse(req.bodyUtf8()), "pkg");
                if (pkg != null && pkg.length() > 0 && !Validators.isValidPackageName(pkg)) {
                    return MiniHttp.Response.error(400, "invalid package");
                }
                AppLauncher.openStore(app, pkg);
                return Reply.ok();
            }
        });
        r.add("POST", "/api/inputs", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                AppLauncher.openInputs(app);
                return Reply.ok();
            }
        });
        r.add("POST", "/api/settings", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception {
                AppLauncher.openSettings(app);
                return Reply.ok();
            }
        });
    }

    /** Checks done before an APK is read (upload quota, install already running); null means go on. */
    public MiniHttp.Response gate(String remoteIp) {
        if (uploads.isLimited(Auth.normalizeIp(remoteIp))) {
            return MiniHttp.Response.error(429, "Too many APK uploads — retry later");
        }
        if (busy) return MiniHttp.Response.error(429, "Installation already in progress");
        return null;
    }

    private MiniHttp.Response uploadApk(MiniHttp.Request req) throws Exception {
        // defense in depth: header PIN (never the cookie alone), then the same quotas as beforeBody
        if (!PinStore.check(app, req.header("x-zen-pin"))) {
            return MiniHttp.Response.error(401, "PIN header required");
        }
        String ip = Auth.normalizeIp(req.remoteIp);
        if (uploads.isLimited(ip)) return MiniHttp.Response.error(429, "Too many APK uploads — retry later");
        File apk = req.bodyFile;
        boolean ownedCopy = false;
        if (apk == null || !apk.isFile()) {
            if (req.body.length == 0) return MiniHttp.Response.error(400, "empty body");
            apk = File.createTempFile("zen-apk-", ".apk", app.getCacheDir());
            ownedCopy = true;
            FileOutputStream fos = new FileOutputStream(apk);
            try {
                fos.write(req.body);
            } finally {
                fos.close();
            }
        }
        if (!installer.isValid(apk)) {
            if (ownedCopy) apk.delete();
            return MiniHttp.Response.error(400, "not a valid APK or APKM");
        }
        String name = safeName(req.queryParam("name"));
        synchronized (installLock) {
            if (busy) {
                if (ownedCopy) apk.delete();
                return MiniHttp.Response.error(429, "Installation already in progress");
            }
            busy = true;
        }
        try {
            uploads.hit(ip);
            installer.install(app, apk);
            return MiniHttp.Response.json(200,
                    "{\"ok\":true,\"name\":" + Json.quote(name)
                            + ",\"message\":" + Json.quote("Confirm the installation on the TV with the remote.")
                            + "}");
        } catch (IllegalArgumentException e) {
            return MiniHttp.Response.error(400, Reply.messageOr(e, "install failed"));
        } finally {
            busy = false;
            if (ownedCopy) apk.delete();
        }
    }

    /** Display name only, never a path. */
    static String safeName(String name) {
        if (name == null || name.length() == 0) return "app.apk";
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.length() > 80) name = name.substring(0, 80);
        String lower = name.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".apk") || lower.endsWith(".apkm"))) name = name + ".apk";
        if (name.length() < 5) return "app.apk";
        return name;
    }
}
