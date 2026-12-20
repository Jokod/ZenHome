package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class GlobalSettingsTest extends ConfigTestBase {

    @Test
    public void putGetDelete() {
        assertNull(GlobalSettings.get(app, "zenhome_test"));
        GlobalSettings.put(app, "zenhome_test", "42");
        assertEquals("42", GlobalSettings.get(app, "zenhome_test"));
        GlobalSettings.delete(app, "zenhome_test");
        assertNull(GlobalSettings.get(app, "zenhome_test"));
    }

    @Test
    public void aRefusedAccessNeverThrows() {
        assertNull(GlobalSettings.get(broken(app), "k"));
        GlobalSettings.put(broken(app), "k", "v");
        GlobalSettings.delete(broken(app), "k");
    }
}
