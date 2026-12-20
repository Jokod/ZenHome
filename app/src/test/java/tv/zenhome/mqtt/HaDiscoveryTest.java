package tv.zenhome.mqtt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import tv.zenhome.actions.ActionsTestBase;
import tv.zenhome.config.MqttConfig;

public class HaDiscoveryTest extends ActionsTestBase {

    @Test
    public void publishesTheWholeDiscoveryRetained() throws Exception {
        FakeClient c = new FakeClient();
        HaDiscovery.publish(c, app, "abc");
        // 1 availability + 23 remote buttons + sensor + interval + layout + 3 action buttons
        assertEquals(30, c.topics.size());
        assertEquals("zenhome/abc/status", c.topics.get(0));
        assertEquals("online", c.published.get(0));
        assertTrue(c.topics.contains("homeassistant/button/zenhome_abc_home/config"));
        assertTrue(c.topics.contains("homeassistant/sensor/zenhome_abc_state/config"));
        assertTrue(c.topics.contains("homeassistant/number/zenhome_abc_interval/config"));
        assertTrue(c.topics.contains("homeassistant/select/zenhome_abc_layout/config"));
        assertTrue(c.topics.contains("homeassistant/button/zenhome_abc_restore/config"));
        String home = c.published.get(c.topics.indexOf("homeassistant/button/zenhome_abc_home/config"));
        assertTrue(home.contains("\"command_topic\":\"zenhome/abc/cmd\""));
        assertTrue(home.contains("zenhome_abc_home"));
    }

    @Test
    public void usesTheConfiguredPrefix() throws Exception {
        MqttConfig.apply(app, null, null, null, null, null, null, "ha");
        FakeClient c = new FakeClient();
        HaDiscovery.publish(c, app, "x");
        assertTrue(c.topics.contains("ha/button/zenhome_x_home/config"));
    }

    @Test
    public void publishesNothingWhenDiscoveryIsOff() throws Exception {
        MqttConfig.apply(app, null, null, null, null, null, Boolean.FALSE, null);
        FakeClient c = new FakeClient();
        HaDiscovery.publish(c, app, "x");
        assertEquals(0, c.topics.size());
    }
}
