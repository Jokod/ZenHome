package tv.zenhome.ui;

/** Dock dimensions per layout (4, 6 or 8 apps), in units of a 1280-wide mockup. */
public final class DockGeometry {

    private DockGeometry() {}

    public static int bigW(int layout) { return layout == 4 ? 176 : 128; }
    public static int bigH(int layout) { return layout == 4 ? 99 : 72; }
    public static int bigM(int layout) { return layout == 4 ? 9 : 7; }
    public static int smallW(int layout) { return layout == 6 ? 64 : 86; }
    public static int smallH(int layout) { return layout == 6 ? 60 : (layout == 8 ? 72 : 80); }
    /** Margin between the screen bottom and the move hint, just above the dock. */
    public static int hintMargin(int layout) { return layout == 8 ? 266 : (layout == 6 ? 174 : 200); }
    public static int rows(int layout) { return layout == 8 ? 2 : 1; }
    public static int cols(int layout) { return layout == 8 ? 4 : layout; }
}
