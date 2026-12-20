package tv.zenhome.web.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.util.Base64;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import tv.zenhome.web.MiniHttp;
import tv.zenhome.web.Routes;
import tv.zenhome.web.TestReq;
import tv.zenhome.config.WallStore;

public class WallsApiTest extends ApiTestBase {

    private Routes routes;
    private File dir;

    @Before
    public void setUp() {
        routes = new Routes();
        new WallsApi(app).register(routes);
        dir = WallStore.dir(app);
        for (File f : dir.listFiles()) f.delete();
    }

    private static byte[] jpeg() {
        byte[] b = new byte[64];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        return b;
    }

    private static byte[] png() {
        byte[] b = new byte[64];
        b[0] = (byte) 0x89; b[1] = 0x50; b[2] = 0x4E; b[3] = 0x47;
        return b;
    }

    private static byte[] webp() {
        byte[] b = new byte[64];
        System.arraycopy("RIFF".getBytes(), 0, b, 0, 4);
        System.arraycopy("WEBP".getBytes(), 0, b, 8, 4);
        return b;
    }

    // ---- upload

    @Test
    public void rawUploadStoresTheImage() throws Exception {
        MiniHttp.Response r = call(routes, TestReq.post("/api/walls").query("name=photo.jpg").body(jpeg()));
        assertEquals("{\"ok\":true,\"name\":\"photo.jpg\"}", body(r));
        assertTrue(new File(dir, "photo.jpg").isFile());
        r = call(routes, TestReq.post("/api/walls").query("name=other.jpg").header("content-type", "image/jpeg").body(jpeg()));
        assertEquals(200, r.status);                                 // another content type: raw body
    }

    @Test
    public void jsonUploadAcceptsNameInQueryOrBody() throws Exception {
        String b64 = Base64.encodeToString(png(), Base64.NO_WRAP);
        assertEquals(200, call(routes, TestReq.post("/api/walls").json("{\"name\":\"a.png\",\"data\":\"" + b64 + "\"}")).status);
        assertTrue(new File(dir, "a.png").isFile());
        assertEquals(200, call(routes, TestReq.post("/api/walls").query("name=b.png").json("{\"data\":\"" + b64 + "\"}")).status);
        assertTrue(new File(dir, "b.png").isFile());
        MiniHttp.Response r = call(routes, TestReq.post("/api/walls").json("{\"name\":\"c.png\"}"));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("JSON {name,data} required"));
        assertEquals(400, call(routes, TestReq.post("/api/walls").json("{\"name\":\"c.png\",\"data\":\"\"}")).status);
        r = call(routes, TestReq.post("/api/walls").json("{\"name\":\"c.png\",\"data\":\"a\"}"));
        assertEquals(400, r.status);
        assertTrue(body(r).contains("invalid base64 data"));
    }

    @Test
    public void uploadRefusesBadInput() throws Exception {
        assertTrue(body(call(routes, TestReq.post("/api/walls").body(jpeg()))).contains("bad name"));
        assertTrue(body(call(routes, TestReq.post("/api/walls").query("name=x.jpg").body(new byte[0]))).contains("empty body"));
        assertTrue(body(call(routes, TestReq.post("/api/walls").query("name=x.jpg").body(new byte[8 * 1024 * 1024 + 1]))).contains("file too large"));
        assertTrue(body(call(routes, TestReq.post("/api/walls").query("name=x.jpg").body(png()))).contains("not an image"));
        assertEquals(400, call(routes, TestReq.post("/api/walls").query("name=x.exe").body(jpeg())).status);
    }

    @Test
    public void uploadRefusesAFileThatWouldEscapeTheFolder() throws Exception {
        File elsewhere = Files.createTempDirectory("zen-out").toFile();
        File target = new File(elsewhere, "target.jpg");
        try (FileOutputStream o = new FileOutputStream(target)) { o.write(1); }
        Files.createSymbolicLink(new File(dir, "link.jpg").toPath(), target.toPath());
        MiniHttp.Response r = call(routes, TestReq.post("/api/walls").query("name=link.jpg").body(jpeg()));
        assertEquals(403, r.status);
        assertEquals(1, target.length());                            // nothing was written outside the folder
    }

    @Test
    public void uploadReportsAWriteFailure() throws Exception {
        assertTrue(new File(dir, "dir.jpg").mkdirs());               // a folder already has this name
        MiniHttp.Response r = call(routes, TestReq.post("/api/walls").query("name=dir.jpg").body(jpeg()));
        assertEquals(500, r.status);
    }

    // ---- read

    @Test
    public void readServesTheImageWithItsType() throws Exception {
        call(routes, TestReq.post("/api/walls").query("name=my photo.jpg").body(jpeg()));
        MiniHttp.Response r = call(routes, TestReq.get("/api/walls/my%20photo.jpg"));
        assertEquals(200, r.status);
        assertEquals("image/jpeg", r.mime);
        assertEquals("private, max-age=60", r.headers.get("Cache-Control"));
        assertEquals(64, r.body.length);
    }

    @Test
    public void readRefusesBadOrMissingNames() throws Exception {
        assertEquals(400, call(routes, TestReq.get("/api/walls/notanimage.txt")).status);
        assertEquals(404, call(routes, TestReq.get("/api/walls/missing.jpg")).status);
        assertEquals(404, call(routes, TestReq.get("/api/walls/" + dir.getName().toLowerCase() + ".png")).status);
    }

    @Test
    public void readRefusesASymlinkOutsideTheFolder() throws Exception {
        File elsewhere = Files.createTempDirectory("zen-out").toFile();
        File target = new File(elsewhere, "secret.jpg");
        try (FileOutputStream o = new FileOutputStream(target)) { o.write(jpeg()); }
        Files.createSymbolicLink(new File(dir, "leak.jpg").toPath(), target.toPath());
        assertEquals(403, call(routes, TestReq.get("/api/walls/leak.jpg")).status);
    }

    // ---- delete

    @Test
    public void deleteRemovesTheFileOnlyWhenItReallyLivesInTheFolder() throws Exception {
        call(routes, TestReq.post("/api/walls").query("name=old.jpg").body(jpeg()));
        assertEquals(400, call(routes, TestReq.delete("/api/walls").query("name=bad.txt")).status);
        assertEquals(200, call(routes, TestReq.delete("/api/walls").query("name=old.jpg")).status);
        assertFalse(new File(dir, "old.jpg").exists());
        assertEquals(200, call(routes, TestReq.delete("/api/walls").query("name=never.jpg")).status);
        File elsewhere = Files.createTempDirectory("zen-out").toFile();
        File target = new File(elsewhere, "keep.jpg");
        try (FileOutputStream o = new FileOutputStream(target)) { o.write(1); }
        Files.createSymbolicLink(new File(dir, "keep.jpg").toPath(), target.toPath());
        assertEquals(200, call(routes, TestReq.delete("/api/walls").query("name=keep.jpg")).status);
        assertTrue(target.exists());                                  // the file the link points to is untouched
    }

    @Test
    public void clearRemovesEveryPhoto() throws Exception {
        call(routes, TestReq.post("/api/walls").query("name=a.jpg").body(jpeg()));
        call(routes, TestReq.post("/api/walls").query("name=b.webp").body(webp()));
        assertEquals(200, call(routes, TestReq.post("/api/walls/clear")).status);
        assertEquals(0, WallStore.list(app).size());
    }

    // ---- pure functions

    @Test
    public void imageSignaturesMustMatchTheExtension() {
        assertFalse(WallsApi.looksLikeImage(new byte[5], "a.jpg"));
        assertTrue(WallsApi.looksLikeImage(jpeg(), "a.JPG"));
        assertTrue(WallsApi.looksLikeImage(jpeg(), "a.jpeg"));
        assertFalse(WallsApi.looksLikeImage(jpeg(), "a.png"));
        assertTrue(WallsApi.looksLikeImage(png(), "a.png"));
        assertFalse(WallsApi.looksLikeImage(png(), "a.jpg"));
        assertTrue(WallsApi.looksLikeImage(webp(), "a.webp"));
        assertFalse(WallsApi.looksLikeImage(webp(), "a.png"));
        byte[] riffNotWebp = webp();
        riffNotWebp[8] = 'X';
        assertFalse(WallsApi.looksLikeImage(riffNotWebp, "a.webp"));
        byte[] almostPng = png();
        almostPng[3] = 0;
        assertFalse(WallsApi.looksLikeImage(almostPng, "a.png"));
        byte[] almostRiff = webp();
        almostRiff[0] = 'X';
        assertFalse(WallsApi.looksLikeImage(almostRiff, "a.webp"));
        byte[] almostRiff2 = webp();
        almostRiff2[3] = 'X';
        assertFalse(WallsApi.looksLikeImage(almostRiff2, "a.webp"));
        byte[] almostJpg = jpeg();
        almostJpg[1] = 0;
        assertFalse(WallsApi.looksLikeImage(almostJpg, "a.jpg"));
        byte[] almostPng2 = png();
        almostPng2[1] = 0;
        assertFalse(WallsApi.looksLikeImage(almostPng2, "a.png"));
        byte[] almostPng3 = png();
        almostPng3[2] = 0;
        assertFalse(WallsApi.looksLikeImage(almostPng3, "a.png"));
        byte[] almostRiff3 = webp();
        almostRiff3[1] = 'X';
        assertFalse(WallsApi.looksLikeImage(almostRiff3, "a.webp"));
        byte[] almostRiff4 = webp();
        almostRiff4[2] = 'X';
        assertFalse(WallsApi.looksLikeImage(almostRiff4, "a.webp"));
        for (int i = 9; i <= 11; i++) {
            byte[] w = webp();
            w[i] = 'X';
            assertFalse(WallsApi.looksLikeImage(w, "a.webp"));
        }
    }

    @Test
    public void canonicalPathFailuresAreTreatedAsOutside() throws Exception {
        File broken = new File("/tmp/zen-broken") {
            private static final long serialVersionUID = 1L;
            @Override public String getCanonicalPath() throws IOException { throw new IOException("boom"); }
            @Override public File getCanonicalFile() throws IOException { throw new IOException("boom"); }
        };
        assertFalse(WallsApi.isKnown(broken, Collections.singletonList(dir)));
        assertFalse(WallsApi.sameDir(dir, broken));
        assertTrue(WallsApi.sameDir(dir, new File(dir, "x.jpg")));
        assertFalse(WallsApi.sameDir(dir, new File("/")));            // no parent folder
        assertTrue(WallsApi.isKnown(new File(dir, "x.jpg"), Arrays.asList(new File("/nowhere"), dir)));
        assertFalse(WallsApi.isKnown(new File(dir, "x.jpg"), Collections.singletonList(new File("/nowhere"))));
    }
}
