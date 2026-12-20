package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Shadows;

import java.io.File;
import java.io.FileOutputStream;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.RateLimiter;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;

public class AppsApiTest extends ApiTestBase {

    private Routes routes;
    private AppsApi api;
    private boolean valid = true;
    private int installs;
    private File installed;
    private Exception installFailure;
    private Runnable duringInstall;
    private RateLimiter uploads;

    @Before
    public void setUp() {
        uploads = new RateLimiter(2, 60_000L, 10, RateLimiter.SYSTEM);
        api = new AppsApi(app, new AppsApi.Installer() {
            public boolean isValid(File apk) { return valid; }
            public void install(android.content.Context c, File apk) throws Exception {
                installs++;
                installed = apk;
                if (duringInstall != null) duringInstall.run();
                if (installFailure != null) throw installFailure;
            }
        }, uploads);
        routes = new Routes();
        api.register(routes);
    }

    private void makeLaunchable(String pkg) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = pkg;
        ri.activityInfo.name = pkg + ".Main";
        Shadows.shadowOf(app.getPackageManager()).addResolveInfoForIntent(q, ri);
    }

    private MiniHttp.Response uploadWith(TestReq r) throws Exception {
        return call(routes, r.pin(pin()));
    }

    // ---- list, launch, store, settings

    @Test
    public void appsListIsServed() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.get("/api/apps"));
        assertEquals(200, r.status);
        assertTrue(body(r).startsWith("{\"ok\":true,\"apps\":["));
    }

    @Test
    public void uninstallRefusesSensitiveAppsAndAsksForTheOthers() throws Exception {
        try {
            call(routes, TestReq.post("/api/uninstall"));
            org.junit.Assert.fail("missing package: exception expected");
        } catch (IllegalArgumentException e) {
            assertEquals("invalid package", e.getMessage());
        }
        try {
            call(routes, TestReq.post("/api/uninstall").json("{\"pkg\":\"com.android.vending\"}"));
            org.junit.Assert.fail("sensitive app: exception expected");
        } catch (IllegalArgumentException e) {
            assertEquals("protected app: com.android.vending", e.getMessage());
        }
        assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        android.content.pm.PackageInfo pi = new android.content.pm.PackageInfo();
        pi.packageName = "my.app";
        pi.applicationInfo = new android.content.pm.ApplicationInfo();
        pi.applicationInfo.packageName = "my.app";
        Shadows.shadowOf(app.getPackageManager()).installPackage(pi);
        MiniHttp.Response ok = call(routes, TestReq.post("/api/uninstall").json("{\"pkg\":\" my.app \"}"));
        assertEquals("{\"ok\":true,\"pkg\":\"my.app\"}", body(ok));
        assertEquals(Intent.ACTION_DELETE, Shadows.shadowOf(app).getNextStartedActivity().getAction());
    }

    @Test
    public void launchValidatesThenStartsTheApp() throws Exception {
        assertEquals(400, call(routes, TestReq.post("/api/launch")).status);
        assertEquals(400, call(routes, TestReq.post("/api/launch").json("{\"pkg\":\"not a package\"}")).status);
        makeLaunchable("my.app");
        MiniHttp.Response r = call(routes, TestReq.post("/api/launch").json("{\"pkg\":\"my.app\"}"));
        assertEquals("{\"ok\":true,\"pkg\":\"my.app\"}", body(r));
        assertEquals("my.app", Shadows.shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        assertEquals(200, call(routes, TestReq.post("/api/launch").query("pkg=my.app")).status);
    }

    @Test(expected = IllegalArgumentException.class)
    public void launchOfAnUnknownAppFails() throws Exception {
        call(routes, TestReq.post("/api/launch").json("{\"pkg\":\"ghost.app\"}"));
    }

    @Test
    public void storeOpensTheFicheOrTheHome() throws Exception {
        assertEquals(400, call(routes, TestReq.post("/api/store").json("{\"pkg\":\"bad pkg\"}")).status);
        assertEquals(200, call(routes, TestReq.post("/api/store").json("{\"pkg\":\"some.app\"}")).status);
        assertEquals("market", Shadows.shadowOf(app).getNextStartedActivity().getData().getScheme());
        makeLaunchable("com.android.vending");
        assertEquals(200, call(routes, TestReq.post("/api/store")).status);            // no package: Play Store home
        assertEquals(200, call(routes, TestReq.post("/api/store").query("pkg=")).status);
    }

    @Test
    public void inputsAndSettingsOpen() throws Exception {
        try {
            call(routes, TestReq.post("/api/inputs"));          // no inputs app on this simulated TV
            throw new AssertionError("exception expected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("no inputs menu"));
        }
        ResolveInfo ri = new ResolveInfo();
        ri.activityInfo = new ActivityInfo();
        ri.activityInfo.packageName = "com.android.tv";
        ri.activityInfo.name = "com.android.tv.Inputs";
        Shadows.shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent("com.android.tv.action.VIEW_INPUTS"), ri);
        assertEquals(200, call(routes, TestReq.post("/api/inputs")).status);
        assertEquals(200, call(routes, TestReq.post("/api/settings")).status);
    }

    // ---- APK upload: quotas

    @Test
    public void gateRefusesWhenOverQuotaOrBusy() throws Exception {
        assertNull(api.gate("192.168.1.50"));
        uploads.hit("192.168.1.50");
        uploads.hit("192.168.1.50");
        MiniHttp.Response r = api.gate("::ffff:192.168.1.50");
        assertEquals(429, r.status);
        assertTrue(body(r).contains("Too many APK uploads"));
        assertNull(api.gate("192.168.1.51"));
    }

    @Test
    public void gateRefusesDuringAnInstallation() throws Exception {
        final MiniHttp.Response[] seen = new MiniHttp.Response[1];
        duringInstall = new Runnable() {
            public void run() { seen[0] = api.gate("192.168.1.99"); }
        };
        assertEquals(200, uploadWith(TestReq.post("/api/apk").body(new byte[] {1, 2, 3})).status);
        assertEquals(429, seen[0].status);
        assertTrue(body(seen[0]).contains("already in progress"));
        assertNull(api.gate("192.168.1.99"));                      // the installation is over
    }

    // ---- APK upload: request

    @Test
    public void uploadNeedsThePinHeader() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.post("/api/apk").body(new byte[] {1}));
        assertEquals(401, r.status);
        assertEquals(0, installs);
    }

    @Test
    public void uploadIsRefusedOverQuota() throws Exception {
        uploads.hit("192.168.1.50");
        uploads.hit("192.168.1.50");
        assertEquals(429, uploadWith(TestReq.post("/api/apk").body(new byte[] {1})).status);
        assertEquals(0, installs);
    }

    @Test
    public void emptyBodyWithoutFileIsRefused() throws Exception {
        MiniHttp.Response r = uploadWith(TestReq.post("/api/apk").body(new byte[0]));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("empty body"));
        r = uploadWith(TestReq.post("/api/apk").file(new File("/does/not/exist.apk")));
        assertEquals(400, r.status);
    }

    @Test
    public void bodyInMemoryIsCopiedInstalledAndDeleted() throws Exception {
        MiniHttp.Response r = uploadWith(TestReq.post("/api/apk").body(new byte[] {1, 2, 3}).query("name=my%20app.apkm"));
        assertEquals(200, r.status);
        assertTrue(body(r).contains("\"name\":\"my_app.apkm\""));
        assertEquals(1, installs);
        assertFalse(installed.exists());                           // temporary copy deleted
        assertFalse(uploads.isLimited("192.168.1.50"));
        uploadWith(TestReq.post("/api/apk").body(new byte[] {1}));
        assertTrue(uploads.isLimited("192.168.1.50"));              // 2 uploads = quota reached
    }

    @Test
    public void streamedFileIsInstalledAndKept() throws Exception {
        File f = File.createTempFile("zen-test", ".apk");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(7); }
        assertEquals(200, uploadWith(TestReq.post("/api/apk").file(f)).status);
        assertEquals(f, installed);
        assertTrue(f.exists());                                    // deleted by MiniHttp, not by the route
        f.delete();
    }

    @Test
    public void invalidPackageIsRefusedAndTheCopyDeleted() throws Exception {
        valid = false;
        assertEquals(400, uploadWith(TestReq.post("/api/apk").body(new byte[] {1})).status);
        assertEquals(0, installs);
        File f = File.createTempFile("zen-test", ".apk");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(7); }
        assertEquals(400, uploadWith(TestReq.post("/api/apk").file(f)).status);
        assertTrue(f.exists());                                    // MiniHttp's file is not the route's to delete
        f.delete();
    }

    @Test
    public void secondUploadWhileBusyIsRefusedAndItsCopyDeleted() throws Exception {
        final MiniHttp.Response[] inner = new MiniHttp.Response[1];
        duringInstall = new Runnable() {
            public void run() {
                try {
                    inner[0] = uploadWith(TestReq.post("/api/apk").body(new byte[] {9}));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        assertEquals(200, uploadWith(TestReq.post("/api/apk").body(new byte[] {1})).status);
        assertEquals(429, inner[0].status);
        assertEquals(1, installs);
    }

    @Test
    public void secondUploadWhileBusyKeepsAStreamedFile() throws Exception {
        final File f = File.createTempFile("zen-test", ".apk");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(7); }
        final MiniHttp.Response[] inner = new MiniHttp.Response[1];
        duringInstall = new Runnable() {
            public void run() {
                try {
                    inner[0] = uploadWith(TestReq.post("/api/apk").file(f));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        uploadWith(TestReq.post("/api/apk").body(new byte[] {1}));
        assertEquals(429, inner[0].status);
        assertTrue(f.exists());
        f.delete();
    }

    @Test
    public void installRefusalBecomes400AndOtherFailuresPropagate() throws Exception {
        installFailure = new IllegalArgumentException("missing split");
        MiniHttp.Response r = uploadWith(TestReq.post("/api/apk").body(new byte[] {1}));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("missing split"));
        installFailure = new IllegalArgumentException();
        assertTrue(body(uploadWith(TestReq.post("/api/apk").body(new byte[] {1}))).contains("install failed"));
        installFailure = new java.io.IOException("disque plein");
        uploads.clear("192.168.1.50");                              // the quota (2 uploads) is reached at this point
        try {
            uploadWith(TestReq.post("/api/apk").body(new byte[] {1}));
            throw new AssertionError("exception expected");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("disque"));
        }
        assertNull(api.gate("192.168.1.77"));                       // "busy" was reset
    }

    @Test
    public void defaultInstallerChecksRealPackages() throws Exception {
        Routes real = new Routes();
        new AppsApi(app).register(real);
        MiniHttp.Response r = call(real, TestReq.post("/api/apk").pin(pin()).body(new byte[] {1, 2, 3}));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("not a valid APK"));
        // A real package (a zip holding AndroidManifest.xml): passes validation, the system install does the rest
        File zip = File.createTempFile("zen-test", ".apk");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(zip))) {
            z.putNextEntry(new java.util.zip.ZipEntry("AndroidManifest.xml"));
            byte[] pad = new byte[400];
            z.write(pad);
            z.closeEntry();
        }
        try {
            call(real, TestReq.post("/api/apk").pin(pin()).file(zip));
        } catch (Exception installerFailure) {
            // Robolectric does not simulate the whole install session: only going through the real class matters here
        }
        zip.delete();
    }

    @Test
    public void safeNameCleansWhatItShows() {
        assertEquals("app.apk", AppsApi.safeName(null));
        assertEquals("app.apk", AppsApi.safeName(""));
        assertEquals("evil.apk", AppsApi.safeName("../../evil.apk"));
        assertEquals("evil.apk", AppsApi.safeName("C:\\x\\evil.apk"));
        assertEquals("a_b_c.APKM", AppsApi.safeName("a b!c.APKM"));
        assertEquals("film.apk", AppsApi.safeName("film"));
        assertEquals("x.apk", AppsApi.safeName("x"));
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 100; i++) longName.append('a');
        assertEquals(84, AppsApi.safeName(longName.toString() + ".apk").length());   // 80 characters cut + ".apk"
        assertEquals("app.apk", AppsApi.safeName(".apk"));          // too short to be a name
        assertEquals("..apk", AppsApi.safeName("."));
    }
}
