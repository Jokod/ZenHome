package tv.zenhome.config;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** User-chosen wallpapers (the app's private folder, then the toolkit's legacy folder). */
public final class WallStore {

    private WallStore() {}

    /**
     * Write folder: the app's private storage, always creatable without permission
     * (the /sdcard root is often refused on Android TV).
     */
    public static File dir(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File dir = new File(base, "ZenHome");
        dir.mkdirs();
        return dir;
    }

    /** Legacy adb toolkit folder (/sdcard/ZenHome): read if present, never created by the app. */
    public static File legacyDir() {
        return new File(Environment.getExternalStorageDirectory(), "ZenHome");
    }

    /** Folders searched for wallpapers: the write folder first, then the legacy toolkit folder. */
    public static List<File> searchDirs(Context c) {
        List<File> dirs = new ArrayList<>(2);
        dirs.add(dir(c));
        dirs.add(legacyDir());
        return dirs;
    }

    public static File find(Context c, String name) {
        if (name == null) return null;
        for (File dir : searchDirs(c)) {
            File f = new File(dir, name);
            if (f.isFile()) return f;
        }
        return null;
    }

    /** Image names, sorted per folder; a name present in both folders appears once. */
    public static List<String> list(Context c) {
        List<String> out = new ArrayList<>();
        for (File dir : searchDirs(c)) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            Arrays.sort(files);
            for (File f : files) {
                if (f.isFile() && Validators.isImageName(f.getName()) && !out.contains(f.getName())) {
                    out.add(f.getName());
                }
            }
        }
        return out;
    }

    /** Deletes every file in both folders. */
    public static void clear(Context c) {
        for (File dir : searchDirs(c)) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile()) f.delete();
            }
        }
    }
}
