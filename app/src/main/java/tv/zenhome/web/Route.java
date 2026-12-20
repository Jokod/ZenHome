package tv.zenhome.web;

/** An API entry point: called once the request is authenticated. */
public interface Route {

    MiniHttp.Response handle(MiniHttp.Request req) throws Exception;

    /** Parameter read from the JSON body first, then from the query string (?key=value); null if in neither. */
    static String param(MiniHttp.Request req, Json body, String key) {
        String v = body.str(key);
        return v != null ? v : req.queryParam(key);
    }
}
