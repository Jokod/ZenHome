package tv.zenhome.actions;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import tv.zenhome.ApkInstallReceiver;
import tv.zenhome.web.MiniHttp;

/**
 * Installs a plain .apk or an .apkm bundle (a ZIP of splits, APKMirror format) with a PackageInstaller session.
 * Bundle splits are written straight into the session, with no intermediate copy on disk:
 * the space needed is the received file plus the session, not a third copy.
 * Android then shows a confirmation on the TV, to be accepted with the remote.
 */
public final class ApkInstaller {

    static final int MAX_SPLITS = 64;
    private static final long MAX_MANIFEST_BYTES = 5L * 1024 * 1024;
    private static final int MIN_APK_BYTES = 100;
    private static final int MIN_BUNDLE_BYTES = 200;
    /** Value of PendingIntent.FLAG_MUTABLE (API 31): the system must be able to add the status to the intent. */
    private static final int FLAG_MUTABLE = 0x02000000;

    /** An extracted bundle can exceed the received file (base.apk is already compressed, plus splits): twice the size is tolerated. */
    static final int EXTRACT_FACTOR = 2;

    /** Maximum size of a received file (a bundle's extracted total may reach EXTRACT_FACTOR times that). Lowered by tests. */
    static long maxBytes = MiniHttp.MAX_APK_BYTES;

    private ApkInstaller() {}

    /** True for a usable plain APK or APKM bundle. */
    public static boolean isValidPackage(File f) {
        return isValidApk(f) || isValidApkm(f);
    }

    private static boolean sizeInRange(File f, int min) {
        if (f == null || !f.isFile()) return false;
        long len = f.length();
        return len >= min && len <= maxBytes;
    }

    /** A real ZIP file? (the first two bytes are "PK"; reading 4 bytes rules out truncated files) */
    private static boolean hasZipMagic(InputStream in) throws IOException {
        byte[] m = new byte[4];
        return in.read(m) == 4 && m[0] == 'P' && m[1] == 'K';
    }

    private static boolean entryHasZipMagic(ZipFile z, ZipEntry e) throws IOException {
        try (InputStream in = z.getInputStream(e)) {
            return hasZipMagic(in);
        }
    }

    /** Plain APK: a ZIP with an AndroidManifest.xml of reasonable size (nothing is extracted). */
    public static boolean isValidApk(File f) {
        if (!sizeInRange(f, MIN_APK_BYTES)) return false;
        try (InputStream in = new FileInputStream(f); ZipFile z = new ZipFile(f)) {
            if (!hasZipMagic(in)) return false;
            ZipEntry entry = z.getEntry("AndroidManifest.xml");
            return entry != null && !entry.isDirectory()
                    && entry.getSize() >= 1 && entry.getSize() <= MAX_MANIFEST_BYTES;
        } catch (IOException e) {
            return false;
        }
    }

    /** Normalized path of a bundle .apk entry, or null for a directory or another file type. */
    private static String apkName(ZipEntry e) {
        if (e.isDirectory()) return null;
        String name = e.getName().replace('\\', '/');
        return name.toLowerCase(Locale.ROOT).endsWith(".apk") ? name : null;
    }

    /** APKM bundle: a ZIP holding 1 to 64 .apk files (themselves ZIPs), with no ".." path. */
    public static boolean isValidApkm(File f) {
        if (!sizeInRange(f, MIN_BUNDLE_BYTES)) return false;
        try (InputStream in = new FileInputStream(f); ZipFile z = new ZipFile(f)) {
            if (!hasZipMagic(in)) return false;
            int count = 0;
            for (ZipEntry e : Collections.list(z.entries())) {
                String name = apkName(e);
                if (name == null) continue;
                if (name.contains("..") || ++count > MAX_SPLITS) return false;
                if (!entryHasZipMagic(z, e)) return false;
            }
            return count > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Creates the session, writes the APK or splits into it, then commits. Throws if the file is not recognized
     * or the write fails: the session is then abandoned and the existing app stays in place.
     */
    public static void install(Context c, File file) throws IOException {
        boolean plain = isValidApk(file);
        if (!plain && !isValidApkm(file)) {
            throw new IllegalArgumentException("file not recognized as an APK or APKM");
        }
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        int sessionId = installer.createSession(new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL));
        PackageInstaller.Session session = installer.openSession(sessionId);
        try {
            if (plain) {
                try (InputStream in = new FileInputStream(file)) {
                    copy(session, "split_0.apk", in, file.length(), 0);
                }
            } else {
                writeBundle(session, file);
            }
            Intent callback = new Intent(c, ApkInstallReceiver.class).setAction(ApkInstallReceiver.ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= FLAG_MUTABLE;
            session.commit(PendingIntent.getBroadcast(c, sessionId, callback, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(sessionId);
            throw e;
        } finally {
            session.close();
        }
    }

    private static void writeBundle(PackageInstaller.Session session, File bundle) throws IOException {
        long used = 0;
        int index = 0;
        try (ZipFile z = new ZipFile(bundle)) {
            for (ZipEntry e : Collections.list(z.entries())) {
                // tiny entries are not APKs: skip them
                if (apkName(e) == null || e.getSize() < MIN_APK_BYTES) continue;
                try (InputStream in = z.getInputStream(e)) {
                    used += copy(session, "split_" + index++ + ".apk", in, e.getSize(), used);
                }
            }
        }
        if (index == 0) throw new IllegalArgumentException("no APK inside the .apkm file");
    }

    /** Copies the stream into the session; {@code used} = bytes already written for this bundle. Returns the bytes written. */
    private static long copy(PackageInstaller.Session session, String name, InputStream in, long size, long used)
            throws IOException {
        long written = 0;
        try (OutputStream out = session.openWrite(name, 0, size)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) >= 0) {
                written += n;
                // the size declared by the ZIP can lie: count what is really written
                if (used + written > maxBytes * EXTRACT_FACTOR) throw new IllegalArgumentException("APKM too large once extracted");
                out.write(buf, 0, n);
            }
            session.fsync(out);
        }
        return written;
    }
}
