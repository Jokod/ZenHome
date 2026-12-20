package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

public class WallStoreTest extends ConfigTestBase {

    private static File write(File dir, String name) throws Exception {
        dir.mkdirs();
        File f = new File(dir, name);
        FileOutputStream out = new FileOutputStream(f);
        out.write(1);
        out.close();
        return f;
    }

    @Test
    public void writesToTheAppExternalFilesDirectory() {
        File d = WallStore.dir(app);
        assertTrue(d.isDirectory());
        assertEquals("ZenHome", d.getName());
        assertEquals(app.getExternalFilesDir(null), d.getParentFile());
        assertEquals(Arrays.asList(d, WallStore.legacyDir()), WallStore.searchDirs(app));
    }

    @Test
    public void usesInternalStorageWhenExternalIsUnavailable() {
        Context noExternal = new ContextWrapper(app) {
            @Override public File getExternalFilesDir(String type) { return null; }
        };
        assertEquals(app.getFilesDir(), WallStore.dir(noExternal).getParentFile());
    }

    @Test
    public void findsAFileInEitherDirectory() throws Exception {
        assertNull(WallStore.find(app, null));
        assertNull(WallStore.find(app, "a.jpg"));
        File inPrimary = write(WallStore.dir(app), "a.jpg");
        File inLegacy = write(WallStore.legacyDir(), "b.png");
        assertEquals(inPrimary, WallStore.find(app, "a.jpg"));
        assertEquals(inLegacy, WallStore.find(app, "b.png"));
    }

    @Test
    public void listsImagesOnceEachInOrder() throws Exception {
        assertTrue(WallStore.list(app).isEmpty());                     // legacy folder absent: ignored
        write(WallStore.dir(app), "b.png");
        write(WallStore.dir(app), "a.jpg");
        write(WallStore.dir(app), "notes.txt");
        new File(WallStore.dir(app), "folder.jpg").mkdirs();           // a folder is not an image
        write(WallStore.legacyDir(), "a.jpg");                         // duplicate
        write(WallStore.legacyDir(), "c.webp");
        assertEquals(Arrays.asList("a.jpg", "b.png", "c.webp"), WallStore.list(app));
    }

    @Test
    public void clearRemovesFilesButKeepsFolders() throws Exception {
        File a = write(WallStore.dir(app), "a.jpg");
        File notes = write(WallStore.dir(app), "notes.txt");
        File b = write(WallStore.legacyDir(), "b.jpg");
        File sub = new File(WallStore.dir(app), "sub");
        sub.mkdirs();
        WallStore.clear(app);
        assertFalse(a.exists() || notes.exists() || b.exists());
        assertTrue(sub.isDirectory());
        new File(WallStore.legacyDir(), "x").delete();
        WallStore.legacyDir().delete();                                // legacy folder absent: no error
        WallStore.clear(app);
    }
}
