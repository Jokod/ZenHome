package tv.zenhome.web;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Web panel files (Vite build), served from the APK assets. */
public final class StaticAssets {

    /** Where files come from: Android's asset manager in production. */
    public interface Source {
        InputStream open(String asset) throws IOException;
    }

    private final Source source;
    private final Map<String, byte[]> cache = new ConcurrentHashMap<>();

    public StaticAssets(Source source) {
        this.source = source;
    }

    public static boolean isStatic(String path) {
        return "/".equals(path) || "/index.html".equals(path) || "/favicon.ico".equals(path)
                || path.startsWith("/web/") || path.startsWith("/assets/")
                || "/app.js".equals(path) || "/style.css".equals(path)
                || path.endsWith(".woff2") || path.endsWith(".woff") || path.endsWith(".ttf");
    }

    public MiniHttp.Response serve(String path) {
        if (path.contains("..") || path.indexOf('\\') >= 0) return Reply.notFound();
        String asset;
        if ("/".equals(path) || "/index.html".equals(path)) asset = "web/index.html";
        else if (path.startsWith("/web/")) asset = path.substring(1);
        else asset = "web" + path;
        if (!asset.startsWith("web/")) return Reply.notFound();
        try {
            byte[] data = cache.get(asset);
            if (data == null) {
                InputStream in = source.open(asset);
                try {
                    data = Bytes.readAll(in);
                } finally {
                    in.close();
                }
                cache.put(asset, data);
            }
            MiniHttp.Response r = MiniHttp.Response.bytes(Mime.of(asset), data);
            // pages, scripts and styles keep the same name across versions: always revalidate
            boolean code = asset.endsWith(".html") || asset.endsWith(".js") || asset.endsWith(".css");
            r.header("Cache-Control", code ? "no-cache" : "public, max-age=3600");
            return r;
        } catch (IOException e) {
            return Reply.notFound();
        }
    }
}
