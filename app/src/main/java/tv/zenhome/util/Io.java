package tv.zenhome.util;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;

/** Small shared file helpers. */
public final class Io {

    private Io() {}

    /** Closes without throwing: a failed close must not mask the original error. */
    public static void closeQuietly(Closeable c) {
        try {
            c.close();
        } catch (IOException ignored) {
            // nothing useful to do: the resource is already unusable
        }
    }

    /** Deletes a file, or a directory with its contents. */
    public static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
