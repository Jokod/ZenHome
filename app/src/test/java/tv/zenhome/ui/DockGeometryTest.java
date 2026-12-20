package tv.zenhome.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DockGeometryTest {

    @Test
    public void fourLargeTiles() {
        assertEquals(176, DockGeometry.bigW(4));
        assertEquals(99, DockGeometry.bigH(4));
        assertEquals(9, DockGeometry.bigM(4));
        assertEquals(86, DockGeometry.smallW(4));
        assertEquals(80, DockGeometry.smallH(4));
        assertEquals(200, DockGeometry.hintMargin(4));
        assertEquals(1, DockGeometry.rows(4));
        assertEquals(4, DockGeometry.cols(4));
    }

    @Test
    public void sixInOneRow() {
        assertEquals(128, DockGeometry.bigW(6));
        assertEquals(72, DockGeometry.bigH(6));
        assertEquals(7, DockGeometry.bigM(6));
        assertEquals(64, DockGeometry.smallW(6));
        assertEquals(60, DockGeometry.smallH(6));
        assertEquals(174, DockGeometry.hintMargin(6));
        assertEquals(1, DockGeometry.rows(6));
        assertEquals(6, DockGeometry.cols(6));
    }

    @Test
    public void eightInTwoRows() {
        assertEquals(72, DockGeometry.smallH(8));
        assertEquals(86, DockGeometry.smallW(8));
        assertEquals(266, DockGeometry.hintMargin(8));
        assertEquals(2, DockGeometry.rows(8));
        assertEquals(4, DockGeometry.cols(8));
    }
}
