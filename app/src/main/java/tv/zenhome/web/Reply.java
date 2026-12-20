package tv.zenhome.web;

/** Recurring HTTP replies. */
public final class Reply {

    private Reply() { }

    public static MiniHttp.Response ok() {
        return MiniHttp.Response.json(200, "{\"ok\":true}");
    }

    public static MiniHttp.Response notFound() {
        return MiniHttp.Response.text(404, "text/plain; charset=utf-8", "Not found");
    }

    /** 401 asking for the PIN. */
    public static MiniHttp.Response pinRequired(String message) {
        return MiniHttp.Response.error(401, message).header("WWW-Authenticate", "ZenPin");
    }

    /** The exception message, or this fallback text when it has none. */
    public static String messageOr(Exception e, String fallback) {
        return e.getMessage() == null ? fallback : e.getMessage();
    }
}
