package tv.zenhome.config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;

public class StatusJsonTest extends ConfigTestBase {

    private JSONObject status(String ip) throws Exception {
        return new JSONObject(StatusJson.build(app, ip));
    }

    @Test
    public void defaultsWithoutAddress() throws Exception {
        JSONObject s = status("");
        assertTrue(s.getBoolean("ok"));
        assertEquals("", s.getString("ip"));
        assertEquals("", s.getString("url"));
        assertEquals(8080, s.getInt("port"));
        assertEquals("device", s.getString("title_mode"));
        assertEquals(4, s.getInt("layout"));
        assertTrue(s.getBoolean("dock_auto"));
        assertEquals(60, s.getInt("interval"));
        assertEquals(0, s.getJSONArray("walls").length());
        assertFalse(s.getBoolean("walls_custom"));
        assertFalse(s.getBoolean("has_factory"));
        assertFalse(s.getBoolean("has_backup"));
        assertEquals(0, s.getJSONArray("snapshots").length());
        JSONObject mqtt = s.getJSONObject("mqtt");
        assertFalse(mqtt.getBoolean("enabled"));
        assertFalse(mqtt.getBoolean("connected"));
        assertEquals(1883, mqtt.getInt("port"));
        assertFalse(mqtt.getBoolean("has_pass"));
        assertTrue(mqtt.getBoolean("discovery"));
        assertEquals("homeassistant", mqtt.getString("prefix"));
    }

    @Test
    public void withAnAddressAndAConfiguredHome() throws Exception {
        File dir = WallStore.dir(app);
        for (String n : new String[] {"a.jpg", "b.png"}) {
            FileOutputStream out = new FileOutputStream(new File(dir, n));
            out.write(1);
            out.close();
        }
        DockConfig.apply(app, "custom", "Salon", 6, "a.b,c.d", 90);
        SnapshotStore.save(app, "manual", null);
        MqttConfig.apply(app, false, "broker", 1884, "u", "secret", true, "ha");
        JSONObject s = status("192.168.1.25");
        assertEquals("http://192.168.1.25:8080", s.getString("url"));
        assertEquals("custom", s.getString("title_mode"));
        assertEquals("Salon", s.getString("title"));
        assertEquals(6, s.getInt("layout"));
        assertEquals("a.b,c.d", s.getString("dock"));
        assertFalse(s.getBoolean("dock_auto"));
        assertEquals(2, s.getJSONArray("walls").length());
        assertEquals("a.jpg", s.getJSONArray("walls").getString(0));
        assertTrue(s.getBoolean("walls_custom"));
        assertTrue(s.getBoolean("has_factory"));
        assertTrue(s.getBoolean("has_backup"));
        assertEquals(2, s.getJSONArray("snapshots").length());
        assertTrue(s.getJSONObject("mqtt").getBoolean("has_pass"));
        assertEquals("broker", s.getJSONObject("mqtt").getString("host"));
        assertNotNull(s.getString("device_name"));
    }

    @Test
    public void hasFactoryIsTrueWithJustTheSnapshotKey() throws Exception {
        Prefs.of(app).edit().putString("snap_factory_title_mode", "device").commit();
        assertTrue(status("").getBoolean("has_factory"));
    }

    @Test
    public void intervalPrefersTheSystemSettingWhenReadable() throws Exception {
        GlobalSettings.put(app, "zenhome_interval", " 120 ");
        assertEquals(120, status("").getInt("interval"));
        GlobalSettings.put(app, "zenhome_interval", "3");
        assertEquals(10, status("").getInt("interval"));
        GlobalSettings.put(app, "zenhome_interval", "abc");
        assertEquals(60, status("").getInt("interval"));
    }

    @Test
    public void buildUsesTheRealAddress() throws Exception {
        JSONObject s = new JSONObject(StatusJson.build(app));
        assertEquals(NetUtil.localIpv4(), s.getString("ip"));
    }
}
