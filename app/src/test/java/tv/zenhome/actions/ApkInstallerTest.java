package tv.zenhome.actions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.pm.PackageInstaller;
import android.os.Build;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import tv.zenhome.web.MiniHttp;

public class ApkInstallerTest extends ActionsTestBase {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @After
    public void restoreLimit() {
        ApkInstaller.maxBytes = MiniHttp.MAX_APK_BYTES;
    }

    /** Barely compressible bytes: the file size stays reasonable for the minimum thresholds. */
    private static byte[] noise(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) ((i * 31 + 7) ^ (i >> 3));
        return b;
    }

    private static byte[] zip(Map<String, byte[]> entries) throws Exception {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bytes);
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue());
            z.closeEntry();
        }
        z.close();
        return bytes.toByteArray();
    }

    private static Map<String, byte[]> map(Object... kv) {
        Map<String, byte[]> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (byte[]) kv[i + 1]);
        return m;
    }

    private byte[] apkBytes() throws Exception {
        return zip(map("AndroidManifest.xml", noise(300)));
    }

    private File file(String name, byte[] content) throws Exception {
        File f = tmp.newFile(name);
        FileOutputStream out = new FileOutputStream(f);
        out.write(content);
        out.close();
        return f;
    }

    private File bundle(Object... kv) throws Exception {
        return file("b" + System.nanoTime() + ".apkm", zip(map(kv)));
    }

    // ---- plain APK validation ----

    @Test
    public void aRealApkIsAccepted() throws Exception {
        File apk = file("a.apk", apkBytes());
        assertTrue(ApkInstaller.isValidApk(apk));
        assertTrue(ApkInstaller.isValidPackage(apk));
        assertFalse(ApkInstaller.isValidApkm(apk));
    }

    @Test
    public void notAFileOrWrongSize() throws Exception {
        assertFalse(ApkInstaller.isValidApk(null));
        assertFalse(ApkInstaller.isValidApk(tmp.newFolder("dir")));
        assertFalse(ApkInstaller.isValidApk(new File(tmp.getRoot(), "absent.apk")));
        assertFalse(ApkInstaller.isValidApk(file("tiny.apk", new byte[] {'P', 'K', 3, 4})));
        File apk = file("a.apk", apkBytes());
        ApkInstaller.maxBytes = apk.length() - 1;
        assertFalse(ApkInstaller.isValidApk(apk));
        ApkInstaller.maxBytes = apk.length();
        assertTrue(ApkInstaller.isValidApk(apk));
    }

    @Test
    public void notAZipOrACorruptZip() throws Exception {
        assertFalse(ApkInstaller.isValidApk(file("text.apk", noise(300))));
        byte[] corrupt = noise(300);
        corrupt[0] = 'P';
        corrupt[1] = 'K';
        assertFalse(ApkInstaller.isValidApk(file("corrupt.apk", corrupt)));
    }

    @Test
    public void aZipWithAPrefixIsNotAnApk() throws Exception {
        byte[] zip = apkBytes();
        byte[] prefixed = new byte[zip.length + 10];
        System.arraycopy(zip, 0, prefixed, 10, zip.length);
        assertFalse(ApkInstaller.isValidApk(file("prefixed.apk", prefixed)));
    }

    @Test
    public void theManifestMustExistAndHaveAReasonableSize() throws Exception {
        assertFalse(ApkInstaller.isValidApk(file("nomanifest.apk", zip(map("classes.dex", noise(300))))));
        assertFalse(ApkInstaller.isValidApk(file("dirmanifest.apk", zip(map("AndroidManifest.xml/", new byte[0], "x", noise(200))))));
        assertFalse(ApkInstaller.isValidApk(file("empty.apk", zip(map("AndroidManifest.xml", new byte[0], "x", noise(200))))));
        assertFalse(ApkInstaller.isValidApk(file("huge.apk", zip(map("AndroidManifest.xml", new byte[5 * 1024 * 1024 + 1])))));
    }

    // ---- bundle validation ----

    @Test
    public void aBundleOfApksIsAccepted() throws Exception {
        File b = bundle("base.apk", apkBytes(), "config.APK", apkBytes(), "info.json", noise(50), "splits/", new byte[0]);
        assertTrue(ApkInstaller.isValidApkm(b));
        assertTrue(ApkInstaller.isValidPackage(b));
        assertFalse(ApkInstaller.isValidApk(b));
    }

    @Test
    public void aBundleNeedsApksAndAReasonableSize() throws Exception {
        assertFalse(ApkInstaller.isValidApkm(null));
        assertFalse(ApkInstaller.isValidApkm(file("small.apkm", zip(map("a.apk", new byte[] {'P', 'K', 3, 4})))));   // < 200 bytes
        assertFalse(ApkInstaller.isValidApkm(file("txt.apkm", noise(400))));
        byte[] corrupt = noise(400);
        corrupt[0] = 'P';
        corrupt[1] = 'K';
        assertFalse(ApkInstaller.isValidApkm(file("corrupt.apkm", corrupt)));
        assertFalse(ApkInstaller.isValidApkm(bundle("readme.txt", noise(300))));              // no .apk
        File ok = bundle("base.apk", apkBytes());
        ApkInstaller.maxBytes = ok.length() - 1;
        assertFalse(ApkInstaller.isValidApkm(ok));
    }

    @Test
    public void aBundleRefusesBadPathsFakeApksAndTooManySplits() throws Exception {
        assertFalse(ApkInstaller.isValidApkm(bundle("../evil.apk", apkBytes(), "pad", noise(300))));
        assertFalse(ApkInstaller.isValidApkm(bundle("a\\..\\evil.apk", apkBytes(), "pad", noise(300))));
        assertFalse(ApkInstaller.isValidApkm(bundle("fake.apk", noise(300))));                  // not a ZIP
        assertFalse(ApkInstaller.isValidApkm(bundle("fake.apk", new byte[] {'P', 'K'}, "pad", noise(300))));   // short read
        assertFalse(ApkInstaller.isValidApkm(bundle("fake.apk", new byte[] {'P', 'X', 3, 4}, "pad", noise(300))));
        byte[] zip = zip(map("base.apk", apkBytes(), "pad", noise(300)));
        byte[] prefixed = new byte[zip.length + 10];
        System.arraycopy(zip, 0, prefixed, 10, zip.length);
        assertFalse(ApkInstaller.isValidApkm(file("prefixed.apkm", prefixed)));
        Map<String, byte[]> many = new LinkedHashMap<>();
        for (int i = 0; i < ApkInstaller.MAX_SPLITS; i++) many.put("s" + i + ".apk", apkBytes());
        assertTrue(ApkInstaller.isValidApkm(file("max.apkm", zip(many))));
        many.put("one-more.apk", apkBytes());
        assertFalse(ApkInstaller.isValidApkm(file("over.apkm", zip(many))));
    }

    // ---- installation ----

    private PackageInstaller installer() {
        return app.getPackageManager().getPackageInstaller();
    }

    @Test
    public void installsASimpleApkInOneSession() throws Exception {
        ApkInstaller.install(app, file("a.apk", apkBytes()));
        assertEquals(1, installer().getAllSessions().size());
    }

    @Test
    public void installsEverySplitOfABundle() throws Exception {
        ApkInstaller.install(app, bundle("base.apk", apkBytes(), "config.apk", apkBytes(), "tiny.apk", new byte[] {'P', 'K', 3, 4, 0, 0},
                "info.json", noise(300), "dir/", new byte[0]));
        assertEquals(1, installer().getAllSessions().size());
    }

    @Test
    public void commitsWithAMutableIntentOnAndroid12AndAbove() throws Exception {
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 31);
        try {
            ApkInstaller.install(app, file("a.apk", apkBytes()));
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 28);
        }
        assertEquals(1, installer().getAllSessions().size());
    }

    @Test
    public void refusesAnUnknownFileBeforeCreatingASession() throws Exception {
        for (File f : new File[] {null, file("junk.apk", noise(300))}) {
            try {
                ApkInstaller.install(app, f);
                fail();
            } catch (IllegalArgumentException e) {
                assertEquals("file not recognized as an APK or APKM", e.getMessage());
            }
        }
        assertEquals(0, installer().getAllSessions().size());
    }

    @Test
    public void abandonsTheSessionWhenABundleHasNoRealApk() throws Exception {
        File b = bundle("tiny.apk", new byte[] {'P', 'K', 3, 4, 0, 0}, "info.json", noise(400));
        assertTrue(ApkInstaller.isValidApkm(b));
        try {
            ApkInstaller.install(app, b);
            fail();
        } catch (IllegalArgumentException e) {
            assertEquals("no APK inside the .apkm file", e.getMessage());
        }
        assertEquals(0, installer().getAllSessions().size());
    }

    @Test
    public void abandonsTheSessionWhenTheBundleInflatesBeyondTheLimit() throws Exception {
        byte[] big = new byte[20000];
        big[0] = 'P';
        big[1] = 'K';
        File b = bundle("big.apk", big, "pad", noise(300));
        ApkInstaller.maxBytes = 9000;                       // extraction capped at 2 x 9000 = 18000 < 20000
        assertTrue(ApkInstaller.isValidApkm(b));          // the file itself is small: only the extraction exceeds the cap
        try {
            ApkInstaller.install(app, b);
            fail();
        } catch (IllegalArgumentException e) {
            assertEquals("APKM too large once extracted", e.getMessage());
        }
        assertEquals(0, installer().getAllSessions().size());
    }
}
