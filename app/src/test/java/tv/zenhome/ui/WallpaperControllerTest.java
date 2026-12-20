package tv.zenhome.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import tv.zenhome.config.GlobalSettings;
import tv.zenhome.config.WallStore;

public class WallpaperControllerTest extends UiTestBase {

    /** Runs right away, or keeps the tasks to run them by hand. */
    static final class Pool extends AbstractExecutorService {
        final boolean direct;
        final List<Runnable> queued = new ArrayList<>();
        boolean down;
        Pool(boolean direct) { this.direct = direct; }
        @Override public void execute(Runnable r) {
            if (direct) r.run(); else queued.add(r);
        }
        @Override public void shutdown() { down = true; }
        @Override public List<Runnable> shutdownNow() { down = true; return new ArrayList<>(); }
        @Override public boolean isShutdown() { return down; }
        @Override public boolean isTerminated() { return down; }
        @Override public boolean awaitTermination(long t, TimeUnit u) { return true; }
    }

    /** Fake bundled photos. */
    static final class FakeAssets implements WallpaperController.Assets {
        String[] names = {};
        byte[] data = png();
        IOException listError;
        Throwable openError;
        final List<String> opened = new ArrayList<>();
        @Override public String[] list(String dir) throws IOException {
            if (listError != null) throw listError;
            return names;
        }
        @Override public InputStream open(String path) throws IOException {
            opened.add(path);
            if (openError instanceof IOException) throw (IOException) openError;
            if (openError instanceof RuntimeException) throw (RuntimeException) openError;
            if (openError instanceof Error) throw (Error) openError;
            return new ByteArrayInputStream(data);
        }
    }

    static byte[] png() {
        Bitmap b = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    private ActivityController<Activity> ctl;
    private Activity act;
    private FrameLayout layer;
    private Handler handler;
    private FakeAssets assets;

    @Before
    public void setUp() {
        ctl = Robolectric.buildActivity(Activity.class).setup();
        act = ctl.get();
        layer = new FrameLayout(act);
        handler = new Handler(Looper.getMainLooper());
        assets = new FakeAssets();
        assets.names = new String[] {"b.jpg", "c.txt", "A.PNG"};
    }

    @After
    public void tearDown() {
        for (File f : WallStore.dir(app).listFiles()) f.delete();
    }

    private WallpaperController make(Pool pool) {
        return new WallpaperController(act, handler, layer, assets, pool);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private ImageView wallA() { return (ImageView) layer.getChildAt(layer.getChildCount() - 1 == 1 ? 1 : 0); }

    private static void write(File f, byte[] data) throws IOException {
        FileOutputStream o = new FileOutputStream(f);
        o.write(data);
        o.close();
    }

    @Test
    public void sampleSizeKeepsEnoughPixelsForTheScreen() {
        assertEquals(1, WallpaperController.sampleFor(0, 1280));
        assertEquals(1, WallpaperController.sampleFor(1000, 1280));
        assertEquals(1, WallpaperController.sampleFor(2559, 1280));
        assertEquals(2, WallpaperController.sampleFor(2560, 1280));
        assertEquals(4, WallpaperController.sampleFor(5120, 1280));
    }

    @Test
    public void theAssetAdapterListsAndOpensApkAssets() throws Exception {
        WallpaperController.Assets a = WallpaperController.assets(app.getAssets());
        assertTrue(a.list("walls").length > 0);
        assertEquals(0, a.list("no-such-dir").length);
        InputStream in = a.open("walls/p01.jpg");
        assertTrue(in.read() >= 0);
        in.close();
        try {
            a.open("no-such-file.jpg");
            fail("open should fail");
        } catch (IOException expected) {
            // file missing
        }
    }

    @Test
    public void aNullListIsAnEmptyOne() {
        assertArrayEquals(new String[0], WallpaperController.orEmpty(null));
        String[] some = {"a"};
        assertSame(some, WallpaperController.orEmpty(some));
    }

    @Test
    public void rotationIntervalComesFromTheSettingWithAMinimum() {
        WallpaperController w = make(new Pool(true));
        assertEquals(60_000L, w.rotationMs());
        w.loadInterval();                                   // no setting: unchanged
        assertEquals(60_000L, w.rotationMs());
        GlobalSettings.put(app, "zenhome_interval", " 30 ");
        w.loadInterval();
        assertEquals(30_000L, w.rotationMs());
        GlobalSettings.put(app, "zenhome_interval", "2");
        w.loadInterval();
        assertEquals(10_000L, w.rotationMs());
        GlobalSettings.put(app, "zenhome_interval", "abc");
        w.loadInterval();
        assertEquals(10_000L, w.rotationMs());
    }

    @Test
    public void loadsEmbeddedPhotosInNameOrderWhenTheUserHasNone() {
        WallpaperController w = make(new Pool(true));
        w.load();
        assertEquals(Arrays.asList("A.PNG", "b.jpg"), w.walls());
        assertTrue(w.index() == 0 || w.index() == 1);
    }

    @Test
    public void noEmbeddedPhotosGivesAnEmptyList() {
        assets.listError = new IOException("boom");
        WallpaperController w = make(new Pool(true));
        w.load();
        assertTrue(w.walls().isEmpty());
        assertEquals(0, w.index());
        w.show(true);                                       // nothing to show
        assertEquals(0, assets.opened.size());
    }

    @Test
    public void userPhotosComeBeforeEmbeddedOnes() throws Exception {
        File dir = WallStore.dir(app);
        write(new File(dir, "b.jpg"), png());
        write(new File(dir, "a.png"), png());
        write(new File(dir, "notes.txt"), new byte[] {1});
        new File(dir, "folder.jpg").mkdirs();
        WallpaperController w = make(new Pool(true));
        w.load();
        assertEquals(Arrays.asList(new File(dir, "a.png").getAbsolutePath(), new File(dir, "b.jpg").getAbsolutePath()),
                w.walls());
        w.show(true);
        idle();
        assertEquals(0, assets.opened.size());              // files do not go through the assets
        new File(dir, "folder.jpg").delete();
    }

    @Test
    public void showDecodesInTheBackgroundAndFadesBetweenTwoLayers() {
        WallpaperController w = make(new Pool(true));
        w.load();
        ImageView below = (ImageView) layer.getChildAt(0);
        ImageView above = (ImageView) layer.getChildAt(1);
        assertNull(above.getDrawable());
        w.show(true);
        idle();
        assertNotNull(below.getDrawable());                 // the lower layer receives the photo and comes to the front
        assertEquals(1f, below.getAlpha(), 0f);
        assertEquals(0f, above.getAlpha(), 0f);
        assertSame(below, layer.getChildAt(1));
        w.show(false);                                      // fade to the other layer
        idle();
        assertNotNull(above.getDrawable());
        w.show(true);
        idle();
        w.show(true);
        idle();
        assertFalse(below.getDrawable() == null);
    }

    private static void assertSame(Object a, Object b) {
        org.junit.Assert.assertSame(a, b);
    }

    @Test
    public void anUnreadableImageLeavesTheScreenAsItWas() throws Exception {
        WallpaperController w = make(new Pool(true));
        w.load();
        Throwable[] errors = {new IOException("x"), new IllegalStateException("x"), new OutOfMemoryError("x")};
        for (Throwable t : errors) {
            assets.openError = t;
            w.show(true);
            idle();
            assertNull(((ImageView) layer.getChildAt(0)).getDrawable());
            assertNull(((ImageView) layer.getChildAt(1)).getDrawable());
        }
        File dir = WallStore.dir(app);
        write(new File(dir, "bad.jpg"), new byte[] {1, 2, 3});
        w.load();
        w.decode(new File(dir, "bad.jpg").getAbsolutePath(), true, 1280);   // throws nothing
    }

    @Test
    public void aStaleReleasedOrDestroyedRequestIsDropped() {
        Pool pool = new Pool(false);
        WallpaperController w = make(pool);
        w.load();
        w.show(true);                                       // request 1, made stale by request 2
        w.show(true);
        pool.queued.get(0).run();
        pool.queued.get(1).run();
        idle();
        // only the second applies: a single layer has an image
        int withImage = 0;
        for (int i = 0; i < 2; i++) if (((ImageView) layer.getChildAt(i)).getDrawable() != null) withImage++;
        assertEquals(1, withImage);

        pool.queued.clear();
        w.show(true);
        w.release();                                        // screen released before decoding ends
        pool.queued.get(0).run();
        idle();
        assertNull(((ImageView) layer.getChildAt(0)).getDrawable());
        assertNull(((ImageView) layer.getChildAt(1)).getDrawable());
    }

    @Test
    public void aRequestFinishingAfterDestroyIsDropped() {
        Pool pool = new Pool(false);
        WallpaperController w = make(pool);
        w.load();
        w.show(true);
        ctl.pause().stop().destroy();
        pool.queued.get(0).run();
        idle();
        assertNull(((ImageView) layer.getChildAt(0)).getDrawable());
        assertNull(((ImageView) layer.getChildAt(1)).getDrawable());
    }

    @Test
    public void aShutDownPoolIsIgnored() {
        ExecutorService dead = Executors.newSingleThreadExecutor();
        dead.shutdown();
        WallpaperController w = new WallpaperController(act, handler, layer, assets, dead);
        w.load();
        w.show(true);                                       // throws nothing
        assertNull(((ImageView) layer.getChildAt(0)).getDrawable());
    }

    @Test
    public void applyRecyclesTheBitmapItReplaces() {
        WallpaperController w = make(new Pool(true));
        Bitmap first = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        Bitmap second = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        ImageView below = (ImageView) layer.getChildAt(0);
        w.apply(first, true);                               // lower layer
        w.apply(second, false);                             // upper layer
        assertFalse(first.isRecycled());
        w.apply(second, true);                              // replaces first on the lower layer
        assertTrue(first.isRecycled());
        w.apply(second, true);                              // replaces second with itself: never recycled
        assertFalse(second.isRecycled());
        below.setImageDrawable(new BitmapDrawable(app.getResources(), (Bitmap) null));
        w.apply(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888), true);
    }

    @Test
    public void rotationShowsTheNextPhotoAndReschedules() {
        WallpaperController w = make(new Pool(true));
        w.load();
        int start = w.index();
        w.startRotation();
        assertFalse(shadowOf(Looper.getMainLooper()).getNextScheduledTaskTime().isZero());
        w.rotate.run();
        assertEquals((start + 1) % 2, w.index());
        w.rotate.run();
        assertEquals(start, w.index());
        handler.removeCallbacks(w.rotate);
    }

    @Test
    public void rotationWithASinglePhotoKeepsIt() {
        assets.names = new String[] {"only.jpg"};
        WallpaperController w = make(new Pool(true));
        w.load();
        w.rotate.run();
        assertEquals(0, w.index());
        assertEquals(0, assets.opened.size());
        handler.removeCallbacks(w.rotate);
    }

    @Test
    public void releaseFreesTheImagesAndRestoreBringsThemBack() {
        WallpaperController w = make(new Pool(true));
        w.load();
        w.restore();                                        // nothing was released: nothing happens
        assertEquals(0, assets.opened.size());
        w.show(true);
        idle();
        w.show(false);
        idle();
        w.release();
        for (int i = 0; i < 2; i++) assertNull(((ImageView) layer.getChildAt(i)).getDrawable());
        int before = assets.opened.size();
        w.restore();
        idle();
        assertTrue(assets.opened.size() > before);
        assertNotNull(((ImageView) layer.getChildAt(0)).getDrawable() != null
                ? ((ImageView) layer.getChildAt(0)).getDrawable() : ((ImageView) layer.getChildAt(1)).getDrawable());
    }

    @Test
    public void closeStopsTheDecodingPool() {
        Pool pool = new Pool(true);
        make(pool).close();
        assertTrue(pool.isShutdown());
    }
}
