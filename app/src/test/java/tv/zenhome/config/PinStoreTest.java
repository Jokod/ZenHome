package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PinStoreTest extends ConfigTestBase {

    @Test
    public void createsAFourDigitPinAndKeepsIt() {
        String pin = PinStore.get(app);
        assertTrue(pin.matches("\\d{4}"));
        assertEquals(pin, PinStore.get(app));
    }

    @Test
    public void replacesACorruptedPin() {
        for (String bad : new String[] {"12", "abcd", "12345"}) {
            Prefs.of(app).edit().putString("web_pin", bad).commit();
            assertTrue(bad, PinStore.get(app).matches("\\d{4}"));
        }
    }

    @Test
    public void regenerateStoresANewValidPin() {
        Prefs.of(app).edit().putString("web_pin", "0000").commit();
        boolean changed = false;
        for (int i = 0; i < 50 && !changed; i++) {            // 1 in 10,000 chance of drawing 0000 on each try
            PinStore.regenerate(app);
            assertTrue(PinStore.get(app).matches("\\d{4}"));
            changed = !"0000".equals(PinStore.get(app));
        }
        assertTrue(changed);
    }

    @Test
    public void checkComparesTheTrimmedPin() {
        Prefs.of(app).edit().putString("web_pin", "4821").commit();
        assertTrue(PinStore.check(app, "4821"));
        assertTrue(PinStore.check(app, " 4821\n"));
        assertFalse(PinStore.check(app, "4822"));
        assertFalse(PinStore.check(app, "482"));
        assertFalse(PinStore.check(app, ""));
        assertFalse(PinStore.check(app, null));
        assertNotEquals("", PinStore.get(app));
    }
}
