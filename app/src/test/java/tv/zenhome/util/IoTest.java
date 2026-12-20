package tv.zenhome.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class IoTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void closeQuietlyClosesAndSwallowsFailures() {
        final boolean[] closed = {false};
        Io.closeQuietly(new Closeable() {
            @Override public void close() { closed[0] = true; }
        });
        assertTrue(closed[0]);
        Io.closeQuietly(new Closeable() {
            @Override public void close() throws IOException { throw new IOException("already closed"); }
        });
    }

    @Test
    public void deleteTreeRemovesFilesAndFolders() throws Exception {
        File root = tmp.newFolder("root");
        File deep = new File(root, "a/b");
        assertTrue(deep.mkdirs());
        FileOutputStream out = new FileOutputStream(new File(deep, "f.txt"));
        out.write(1);
        out.close();
        Io.deleteTree(root);
        assertFalse(root.exists());
        Io.deleteTree(root);                                   // already absent: no error
        File single = tmp.newFile("single");
        Io.deleteTree(single);
        assertFalse(single.exists());
    }
}
