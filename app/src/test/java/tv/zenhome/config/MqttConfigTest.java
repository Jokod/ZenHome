package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MqttConfigTest extends ConfigTestBase {

    @Test
    public void defaults() {
        assertFalse(MqttConfig.enabled(app));
        assertEquals("", MqttConfig.host(app));
        assertEquals(1883, MqttConfig.port(app));
        assertEquals("", MqttConfig.user(app));
        assertEquals("", MqttConfig.pass(app));
        assertTrue(MqttConfig.discovery(app));
        assertEquals("homeassistant", MqttConfig.discoveryPrefix(app));
    }

    @Test
    public void applyStoresEveryGivenValue() {
        MqttConfig.apply(app, false, " broker.local ", 1884, "u", "p", false, " ha ");
        assertFalse(MqttConfig.enabled(app));
        assertEquals("broker.local", MqttConfig.host(app));
        assertEquals(1884, MqttConfig.port(app));
        assertEquals("u", MqttConfig.user(app));
        assertEquals("p", MqttConfig.pass(app));
        assertFalse(MqttConfig.discovery(app));
        assertEquals("ha", MqttConfig.discoveryPrefix(app));
    }

    @Test
    public void applyKeepsWhatIsNotGiven() {
        MqttConfig.apply(app, false, "h", 1884, "u", "p", false, "ha");
        MqttConfig.apply(app, null, null, null, null, null, null, "   ");
        assertEquals("h", MqttConfig.host(app));
        assertEquals(1884, MqttConfig.port(app));
        assertEquals("u", MqttConfig.user(app));
        assertEquals("p", MqttConfig.pass(app));
        assertFalse(MqttConfig.discovery(app));
        assertEquals("ha", MqttConfig.discoveryPrefix(app));
    }

    @Test
    public void portIsClamped() {
        MqttConfig.apply(app, null, null, 0, null, null, null, null);
        assertEquals(1, MqttConfig.port(app));
        MqttConfig.apply(app, null, null, 70000, null, null, null, null);
        assertEquals(65535, MqttConfig.port(app));
    }
}
