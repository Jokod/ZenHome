package tv.zenhome.web.api;

import android.content.Context;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

import tv.zenhome.web.Bytes;
import tv.zenhome.web.Json;
import tv.zenhome.web.Mime;
import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Reply;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.config.DockConfig;
import tv.zenhome.config.Validators;
import tv.zenhome.config.WallStore;

/** Background photos: upload, delete, read. */
public final class WallsApi {

    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final String PREFIX = "/api/walls/";

    private final Context app;

    public WallsApi(Context app) {
        this.app = app;
    }

    public void register(Routes r) {
        r.add("POST", "/api/walls", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception { return upload(req); }
        });
        r.add("DELETE", "/api/walls", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) { return delete(req); }
        });
        r.add("POST", "/api/walls/clear", new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) {
                WallStore.clear(app);
                DockConfig.bumpRev(app);
                return Reply.ok();
            }
        });
        r.addPrefix("GET", PREFIX, new Route() {
            public MiniHttp.Response handle(MiniHttp.Request req) throws Exception { return read(req); }
        });
    }

    private MiniHttp.Response upload(MiniHttp.Request req) {
        String ct = req.header("content-type");
        boolean json = ct != null && ct.toLowerCase(Locale.ROOT).contains("application/json");
        String name = Validators.safeWallName(req.queryParam("name"));
        byte[] data;
        if (json) {
            Json body = Json.parse(req.bodyUtf8());
            if (name == null) name = Validators.safeWallName(body.str("name"));
            String b64 = body.str("data");
            if (b64 == null || b64.length() == 0) return MiniHttp.Response.error(400, "JSON {name,data} required");
            try {
                data = Base64.decode(b64, Base64.DEFAULT);
            } catch (IllegalArgumentException e) {
                return MiniHttp.Response.error(400, "invalid base64 data");
            }
        } else {
            data = req.body;
        }
        if (name == null) return MiniHttp.Response.error(400, "bad name");
        if (data.length == 0) return MiniHttp.Response.error(400, "empty body");
        if (data.length > MAX_IMAGE_BYTES) return MiniHttp.Response.error(400, "file too large");
        if (!looksLikeImage(data, name)) return MiniHttp.Response.error(400, "not an image");
        File dir = WallStore.dir(app);   // creates the folder; if it is still missing, the write below fails (500)
        File out = new File(dir, name);
        if (!sameDir(dir, out)) return MiniHttp.Response.error(403, "forbidden");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(data);
        } catch (IOException e) {
            return MiniHttp.Response.error(500, Reply.messageOr(e, "write failed"));
        }
        DockConfig.bumpRev(app);
        return MiniHttp.Response.json(200, "{\"ok\":true,\"name\":" + Json.quote(name) + "}");
    }

    private MiniHttp.Response delete(MiniHttp.Request req) {
        String name = Validators.safeWallName(req.queryParam("name"));
        if (name == null) return MiniHttp.Response.error(400, "bad name");
        for (File dir : WallStore.searchDirs(app)) {
            File f = new File(dir, name);
            if (f.isFile() && sameDir(dir, f)) f.delete();
        }
        DockConfig.bumpRev(app);
        return Reply.ok();
    }

    private MiniHttp.Response read(MiniHttp.Request req) throws IOException {
        String raw = req.path.substring(PREFIX.length());
        String name = Validators.safeWallName(MiniHttp.urlDecode(raw));   // handles %20 etc. without letting "/" through
        if (name == null) return MiniHttp.Response.error(400, "bad name");
        File f = WallStore.find(app, name);
        if (f == null) return Reply.notFound();   // find only returns files
        if (!isKnown(f, WallStore.searchDirs(app))) return MiniHttp.Response.error(403, "forbidden");
        return MiniHttp.Response.bytes(Mime.of(name), Bytes.readFile(f)).header("Cache-Control", "private, max-age=60");
    }

    /** Is the file really inside one of the photo folders (symlinks resolved)? */
    static boolean isKnown(File f, List<File> dirs) {
        try {
            String path = f.getCanonicalPath();
            for (File dir : dirs) {
                if (path.startsWith(dir.getCanonicalPath() + File.separator)) return true;
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    static boolean sameDir(File dir, File file) {
        try {
            File parent = file.getCanonicalFile().getParentFile();
            return parent != null && parent.equals(dir.getCanonicalFile());
        } catch (IOException e) {
            return false;
        }
    }

    static boolean looksLikeImage(byte[] data, String name) {
        if (data.length < 12) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        if (data[0] == (byte) 0xFF && data[1] == (byte) 0xD8) return lower.endsWith(".jpg") || lower.endsWith(".jpeg");
        if (data[0] == (byte) 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) return lower.endsWith(".png");
        // WEBP: "RIFF", 4 size bytes, then "WEBP"
        if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return lower.endsWith(".webp");
        }
        return false;
    }
}
