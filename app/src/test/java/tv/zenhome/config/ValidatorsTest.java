package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ValidatorsTest {

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    @Test
    public void packageNames() {
        assertTrue(Validators.isValidPackageName("com.netflix.ninja"));
        assertTrue(Validators.isValidPackageName("  com.a_b.c1  "));
        assertFalse(Validators.isValidPackageName(null));
        assertFalse(Validators.isValidPackageName("a."));                  // too short
        assertFalse(Validators.isValidPackageName("com." + repeat("a", 200)));
        assertFalse(Validators.isValidPackageName("nodots"));
        assertFalse(Validators.isValidPackageName("1com.x"));
        assertFalse(Validators.isValidPackageName("com..x"));
        assertFalse(Validators.isValidPackageName("com.x; rm"));
    }

    @Test
    public void mqttHosts() {
        assertTrue(Validators.isValidMqttHost("homeassistant.local"));
        assertTrue(Validators.isValidMqttHost(" broker "));
        assertTrue(Validators.isValidMqttHost("192.168.1.5"));
        assertTrue(Validators.isValidMqttHost("255.255.255.255"));
        assertTrue(Validators.isValidMqttHost("[::1]"));
        assertTrue(Validators.isValidMqttHost("[fe80::1]"));
        assertFalse(Validators.isValidMqttHost(null));
        assertFalse(Validators.isValidMqttHost("   "));
        assertFalse(Validators.isValidMqttHost(repeat("a", 254)));
        assertFalse(Validators.isValidMqttHost("a/b"));
        assertFalse(Validators.isValidMqttHost("a b"));
        assertFalse(Validators.isValidMqttHost("a\\b"));
        assertFalse(Validators.isValidMqttHost("[:]"));                    // empty between the brackets
        assertFalse(Validators.isValidMqttHost("[zz]"));
        assertFalse(Validators.isValidMqttHost("[abc"));                   // bracket at the start only
        assertFalse(Validators.isValidMqttHost("abc]"));                   // bracket at the end only
        assertFalse(Validators.isValidMqttHost("broker:1883"));
        assertFalse(Validators.isValidMqttHost("::1"));
        assertFalse(Validators.isValidMqttHost("256.1.1.1"));
        assertFalse(Validators.isValidMqttHost("1.2.3.999"));
        assertFalse(Validators.isValidMqttHost("-bad.com"));
        assertFalse(Validators.isValidMqttHost("a_b"));
    }

    @Test
    public void snapshotIds() {
        for (String ok : new String[] {"factory", "manual", "defaults", " FACTORY ", "s1abc", "a", "ok_id_1", repeat("a", 24)}) {
            assertTrue(ok, Validators.isValidSnapId(ok));
        }
        for (String bad : new String[] {null, "", "1abc", "bad-id", repeat("a", 25), "a b"}) {
            assertFalse(String.valueOf(bad), Validators.isValidSnapId(bad));
        }
    }

    @Test
    public void snapshotLabels() {
        assertEquals("", Validators.sanitizeSnapLabel(null));
        assertEquals("Salon", Validators.sanitizeSnapLabel("  Salon  "));
        assertEquals("ab", Validators.sanitizeSnapLabel("a\nb\r\t\u0001\u007f"));
        assertEquals(repeat("x", 40), Validators.sanitizeSnapLabel(repeat("x", 80)));
    }

    @Test
    public void imageNames() {
        for (String ok : new String[] {"a.jpg", "a.JPEG", "a.png", "a.WebP"}) assertTrue(ok, Validators.isImageName(ok));
        for (String bad : new String[] {"a.gif", "jpg", "a.jpg.txt"}) assertFalse(bad, Validators.isImageName(bad));
    }

    @Test
    public void wallNamesKeepOnlyTheLeaf() {
        assertEquals("a.jpg", Validators.safeWallName("a.jpg"));
        assertEquals("a.png", Validators.safeWallName("dir/a.png"));
        assertEquals("a.webp", Validators.safeWallName("C:\\x\\a.webp"));
        assertEquals("a b-c_d.JPG", Validators.safeWallName("  a b-c_d.JPG "));
        assertNull(Validators.safeWallName(null));
        assertNull(Validators.safeWallName(""));
        assertNull(Validators.safeWallName("."));
        assertNull(Validators.safeWallName(".."));
        assertNull(Validators.safeWallName("evil/.."));
        assertNull(Validators.safeWallName("dir/"));
        assertNull(Validators.safeWallName("a.txt"));
        assertNull(Validators.safeWallName("a$.jpg"));
        assertNull(Validators.safeWallName("a\u0000.jpg"));
    }
}
