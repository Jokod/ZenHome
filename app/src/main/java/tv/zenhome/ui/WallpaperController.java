package tv.zenhome.ui;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.util.Log;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

import tv.zenhome.config.GlobalSettings;
import tv.zenhome.config.Validators;
import tv.zenhome.config.WallStore;

/**
 * Wallpapers: the user's photos (WallStore folders), otherwise bundled photos (assets/walls),
 * with a cross-fade between two images and a slow zoom. Decoding happens on another thread.
 */
public final class WallpaperController {

    /** Reading of the bundled photos: the APK in production, fake bytes in tests. */
    public interface Assets {
        String[] list(String dir) throws IOException;
        InputStream open(String path) throws IOException;
    }

    static final long FADE_MS = 2500L;

    /** Photos bundled in the APK. */
    public static Assets assets(final AssetManager am) {
        return new Assets() {
            @Override public String[] list(String dir) throws IOException {
                return orEmpty(am.list(dir));
            }
            @Override public InputStream open(String path) throws IOException {
                return am.open(path);
            }
        };
    }

    static String[] orEmpty(String[] names) {
        return names == null ? new String[0] : names;
    }

    private final Activity activity;
    private final Handler h;
    private final Assets assets;
    private final ExecutorService pool;
    private final ImageView wallA, wallB;
    private boolean aOnTop = true;
    private boolean released = false;
    private int gen;                         // number of the latest request: stale decodes are dropped
    private final List<String> walls = new ArrayList<>();
    private boolean fromFiles = false;
    private int index = 0;
    private long rotationMs = 60_000L;

    /** Adds the two image layers to {@code layer}. */
    public WallpaperController(Activity activity, Handler h, FrameLayout layer, Assets assets, ExecutorService pool) {
        this.activity = activity;
        this.h = h;
        this.assets = assets;
        this.pool = pool;
        wallA = newWall();
        wallB = newWall();
        layer.addView(wallB);
        layer.addView(wallA);
    }

    private ImageView newWall() {
        ImageView v = new ImageView(activity);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        return v;
    }

    public long rotationMs() { return rotationMs; }

    List<String> walls() { return walls; }

    int index() { return index; }

    /** Time between two photos: the zenhome_interval setting (10 s minimum); the current value if unreadable. */
    public void loadInterval() {
        String iv = GlobalSettings.get(activity, "zenhome_interval");
        if (iv == null) return;
        try {
            rotationMs = Math.max(10, Integer.parseInt(iv.trim())) * 1000L;
        } catch (NumberFormatException ignored) {
            // unreadable setting: keep the current duration
        }
    }

    /** Lists the available photos and picks the current one. */
    public void load() {
        walls.clear();
        fromFiles = false;
        for (File dir : WallStore.searchDirs(activity)) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            Arrays.sort(files);
            for (File f : files) {
                if (f.isFile() && Validators.isImageName(f.getName())) walls.add(f.getAbsolutePath());
            }
        }
        if (!walls.isEmpty()) {
            fromFiles = true;
        } else {
            try {
                String[] names = assets.list("walls");
                Arrays.sort(names);
                for (String n : names) {
                    String l = n.toLowerCase(Locale.ROOT);
                    if (l.endsWith(".jpg") || l.endsWith(".png")) walls.add(n);
                }
            } catch (IOException ignored) {
                // no bundled photos: black background
            }
        }
        index = walls.isEmpty() ? 0 : (int) ((System.currentTimeMillis() / rotationMs) % walls.size());
    }

    /** Power-of-2 downscale: never keep more pixels than the screen shows. */
    static int sampleFor(int width, int maxW) {
        int s = 1;
        while (width / (s * 2) >= maxW) s *= 2;
        return s;
    }

    /** Decodes a wallpaper (worker thread: never touches views). Null if the image is unreadable. */
    Bitmap decode(String name, boolean files, int maxW) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            if (files) {
                BitmapFactory.decodeFile(name, bounds);
            } else {
                try (InputStream probe = assets.open("walls/" + name)) {
                    BitmapFactory.decodeStream(probe, null, bounds);
                }
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sampleFor(bounds.outWidth, maxW);
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            if (files) return BitmapFactory.decodeFile(name, o);
            try (InputStream is = assets.open("walls/" + name)) {
                return BitmapFactory.decodeStream(is, null, o);
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {   // the decode thread must never crash
            Log.w("ZenHome", "wallpaper decode failed: " + name, e);
            return null;
        }
    }

    /** Shows the current wallpaper: decoded in the background, applied on the main thread. */
    public void show(final boolean instant) {
        if (walls.isEmpty()) return;
        final int mine = ++gen;
        final String name = walls.get(index);
        final boolean files = fromFiles;
        final int maxW = Math.max(activity.getResources().getDisplayMetrics().widthPixels, 1280);
        try {
            pool.execute(new Runnable() {
                @Override public void run() {
                    final Bitmap bm = decode(name, files, maxW);
                    if (bm == null) return;
                    h.post(new Runnable() {
                        @Override public void run() {
                            // stale request (another wallpaper was requested since) or screen released: discard
                            if (mine != gen || released || activity.isDestroyed()) {
                                bm.recycle();
                                return;
                            }
                            apply(bm, instant);
                        }
                    });
                }
            });
        } catch (RejectedExecutionException ignored) {
            // the activity is closing
        }
    }

    void apply(Bitmap bm, boolean instant) {
        final ImageView next = aOnTop ? wallB : wallA;
        final ImageView cur = aOnTop ? wallA : wallB;
        Drawable old = next.getDrawable();
        next.setImageBitmap(bm);
        recycleBitmapOf(old, bm);
        next.bringToFront();              // only within the wallpaper layer
        next.setScaleX(1f);
        next.setScaleY(1f);
        next.animate().cancel();
        if (instant) {
            next.setAlpha(1f);
            cur.setAlpha(0f);
        } else {
            next.setAlpha(0f);
            ObjectAnimator.ofFloat(next, "alpha", 0f, 1f).setDuration(FADE_MS).start();
        }
        next.animate().scaleX(1.06f).scaleY(1.06f).setDuration(rotationMs + FADE_MS)
                .setInterpolator(new LinearInterpolator()).start();
        aOnTop = !aOnTop;
    }

    private static void recycleBitmapOf(Drawable d, Bitmap keep) {
        if (!(d instanceof BitmapDrawable)) return;
        Bitmap b = ((BitmapDrawable) d).getBitmap();
        if (b != null && b != keep) b.recycle();
    }

    /** Moves to the next photo, then reschedules itself. */
    public final Runnable rotate = new Runnable() {
        @Override public void run() {
            if (walls.size() > 1) {
                index = (index + 1) % walls.size();
                show(false);
            }
            h.postDelayed(this, rotationMs);
        }
    };

    public void startRotation() {
        h.postDelayed(rotate, rotationMs);
    }

    /** Frees the photo memory while a video or another app is open. */
    public void release() {
        for (ImageView v : new ImageView[] {wallA, wallB}) {
            v.animate().cancel();
            Drawable d = v.getDrawable();
            v.setImageDrawable(null);
            recycleBitmapOf(d, null);
        }
        released = true;
    }

    /** Reloads the photos if they had been released. */
    public void restore() {
        if (!released) return;
        released = false;
        load();
        show(true);
    }

    public void close() {
        pool.shutdownNow();
    }
}
