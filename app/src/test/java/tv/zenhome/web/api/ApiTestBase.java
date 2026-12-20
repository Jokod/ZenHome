package tv.zenhome.web.api;

import static org.junit.Assert.assertNotNull;

import android.app.Application;

import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Route;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;
import tv.zenhome.config.PinStore;

/** Base for API tests: a simulated Android context and a direct route call. */
@RunWith(RobolectricTestRunner.class)
public abstract class ApiTestBase {

    protected final Application app = RuntimeEnvironment.getApplication();

    protected String pin() {
        return PinStore.get(app);
    }

    protected static MiniHttp.Response call(Routes routes, TestReq req) throws Exception {
        MiniHttp.Request r = req.build();
        Route route = routes.find(r.method, r.path);
        assertNotNull("route absente : " + r.method + " " + r.path, route);
        return route.handle(r);
    }

    protected static String body(MiniHttp.Response r) {
        return TestReq.text(r);
    }
}
