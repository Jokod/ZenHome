package tv.zenhome.mqtt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.provider.Settings;

import org.junit.Test;

import tv.zenhome.actions.ActionsTestBase;
import tv.zenhome.config.Prefs;

public class MqttCommandsTest extends ActionsTestBase {

    private Intent started() {
        return shadowOf(app).getNextStartedActivity();
    }

    @Test
    public void launchesAnAppInEveryAcceptedForm() throws Exception {
        installLaunchable("com.app.x");
        String[] forms = {"launch:com.app.x", "{\"action\":\"launch\",\"pkg\":\"com.app.x\"}",
                "{\"pkg\":\"com.app.x\"}", "{\"cmd\":\"launch\",\"pkg\":\"com.app.x\"}"};
        for (String f : forms) {
            MqttCommands.run(app, f);
            assertNotNull(f, started());
        }
    }

    @Test
    public void aPackageWithAKeyIsAKeyPress() throws Exception {
        MqttCommands.run(app, "{\"pkg\":\"com.app.x\",\"key\":\"vol_up\"}");
        assertNull(started());
    }

    @Test
    public void keysAreSentThroughTheKeyInjector() throws Exception {
        MqttCommands.run(app, "vol_up");
        MqttCommands.run(app, "key:vol_down");
        MqttCommands.run(app, "{\"key\":\"mute\"}");
        try {
            MqttCommands.run(app, "{\"key\":\"not a key!\"}");
            fail("touche invalide attendue");
        } catch (IllegalArgumentException e) {
            assertEquals("invalid key", e.getMessage());
        }
    }

    @Test
    public void inputsAndSettingsOpenTheTvScreens() throws Exception {
        try {
            MqttCommands.run(app, "{\"action\":\"inputs\"}");
            fail("no known input: expected an error");
        } catch (IllegalArgumentException expected) {
            assertEquals("no inputs menu found", expected.getMessage());
        }
        installLaunchable("com.tcl.tv");
        MqttCommands.run(app, "{\"key\":\"inputs\"}");
        assertNotNull(started());
        MqttCommands.run(app, "{\"action\":\"settings\"}");
        assertEquals(Settings.ACTION_SETTINGS, started().getAction());
        MqttCommands.run(app, "{\"key\":\"settings\"}");
        assertEquals(Settings.ACTION_SETTINGS, started().getAction());
    }

    @Test
    public void restoreGoesBackToTheFactorySetup() throws Exception {
        MqttCommands.run(app, "{\"action\":\"restore\"}");
        MqttCommands.run(app, "{\"key\":\"restore\"}");
    }

    @Test
    public void configChangesTheDockSettings() throws Exception {
        MqttCommands.run(app, "{\"action\":\"config\",\"title_mode\":\"custom\",\"title\":\"Salon\","
                + "\"layout\":\"6\",\"dock\":\"auto\",\"interval\":\"30\"}");
        assertEquals("Salon", Prefs.of(app).getString("title", ""));
        assertEquals("6", Prefs.of(app).getString("layout", ""));
        MqttCommands.run(app, "{\"action\":\"config\",\"layout\":\"x\",\"interval\":\"y\"}");
        assertEquals("6", Prefs.of(app).getString("layout", ""));
    }

    @Test
    public void anUnknownCommandDoesNothing() throws Exception {
        MqttCommands.run(app, "{\"foo\":1}");
        assertNull(started());
    }

    @Test
    public void toIntReadsNumbersOnly() {
        assertNull(MqttCommands.toInt(null));
        assertNull(MqttCommands.toInt("abc"));
        assertEquals(Integer.valueOf(12), MqttCommands.toInt(" 12 "));
    }
}
