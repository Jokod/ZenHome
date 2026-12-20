package tv.zenhome.mqtt;

import android.content.Context;

import java.io.IOException;

import tv.zenhome.config.AppInfo;
import tv.zenhome.config.MqttConfig;
import tv.zenhome.web.Json;

/** Home Assistant auto-discovery: the configuration messages published on connect. */
final class HaDiscovery {

    private HaDiscovery() {}

    /** Publishes (retained) the Home Assistant configuration: buttons, state sensor, interval and layout. */
    static void publish(MqttClient c, Context app, String id) throws IOException {
        if (!MqttConfig.discovery(app)) return;
        String prefix = MqttConfig.discoveryPrefix(app);
        String name = "Zen Home " + AppInfo.deviceName(app);
        String base = "zenhome/" + id;
        String avail = base + "/status";
        c.publish(avail, "online", true);

        String device = "{\"identifiers\":[\"zenhome_" + id + "\"],"
                + "\"name\":" + Json.quote(name) + ","
                + "\"manufacturer\":\"Zen Home\","
                + "\"model\":\"Android TV launcher\","
                + "\"sw_version\":" + Json.quote(AppInfo.version(app)) + "}";

        String[][] buttons = {
                {"power", "Power", "mdi:power"},
                {"home", "Home", "mdi:home"},
                {"back", "Back", "mdi:arrow-left"},
                {"ok", "OK", "mdi:checkbox-marked-circle"},
                {"up", "Up", "mdi:arrow-up"},
                {"down", "Down", "mdi:arrow-down"},
                {"left", "Left", "mdi:arrow-left"},
                {"right", "Right", "mdi:arrow-right"},
                {"play_pause", "Play/Pause", "mdi:play-pause"},
                {"play", "Play", "mdi:play"},
                {"pause", "Pause", "mdi:pause"},
                {"stop", "Stop", "mdi:stop"},
                {"prev", "Previous", "mdi:skip-previous"},
                {"next", "Next", "mdi:skip-next"},
                {"rewind", "Rewind", "mdi:rewind"},
                {"forward", "Forward", "mdi:fast-forward"},
                {"vol_up", "Volume +", "mdi:volume-plus"},
                {"vol_down", "Volume −", "mdi:volume-minus"},
                {"mute", "Mute", "mdi:volume-off"},
                {"ch_up", "Channel +", "mdi:plus"},
                {"ch_down", "Channel −", "mdi:minus"},
                {"menu", "Menu", "mdi:menu"},
                {"input", "Source", "mdi:video-input-hdmi"},
        };
        for (String[] b : buttons) {
            String cfg = "{"
                    + "\"name\":" + Json.quote(b[1]) + ","
                    + "\"unique_id\":\"zenhome_" + id + "_" + b[0] + "\","
                    + "\"command_topic\":" + Json.quote(base + "/cmd") + ","
                    + "\"payload_press\":" + Json.quote("{\"key\":\"" + b[0] + "\"}") + ","
                    + "\"availability_topic\":" + Json.quote(avail) + ","
                    + "\"icon\":" + Json.quote(b[2]) + ","
                    + "\"device\":" + device
                    + "}";
            c.publish(prefix + "/button/zenhome_" + id + "_" + b[0] + "/config", cfg, true);
        }

        String sensor = "{"
                + "\"name\":\"Zen Home\","
                + "\"unique_id\":\"zenhome_" + id + "_state\","
                + "\"state_topic\":" + Json.quote(base + "/state") + ","
                + "\"value_template\":\"{{ value_json.title_mode }}\","
                + "\"json_attributes_topic\":" + Json.quote(base + "/state") + ","
                + "\"availability_topic\":" + Json.quote(avail) + ","
                + "\"icon\":\"mdi:television\","
                + "\"device\":" + device
                + "}";
        c.publish(prefix + "/sensor/zenhome_" + id + "_state/config", sensor, true);

        String number = "{"
                + "\"name\":\"Photo interval\","
                + "\"unique_id\":\"zenhome_" + id + "_interval\","
                + "\"command_topic\":" + Json.quote(base + "/cmd") + ","
                + "\"command_template\":\"{\\\"action\\\":\\\"config\\\",\\\"interval\\\":{{ value }}}\","
                + "\"state_topic\":" + Json.quote(base + "/state") + ","
                + "\"value_template\":\"{{ value_json.interval }}\","
                + "\"min\":10,\"max\":600,\"step\":5,"
                + "\"unit_of_measurement\":\"s\","
                + "\"availability_topic\":" + Json.quote(avail) + ","
                + "\"device\":" + device
                + "}";
        c.publish(prefix + "/number/zenhome_" + id + "_interval/config", number, true);

        String select = "{"
                + "\"name\":\"Layout\","
                + "\"unique_id\":\"zenhome_" + id + "_layout\","
                + "\"command_topic\":" + Json.quote(base + "/cmd") + ","
                + "\"command_template\":\"{\\\"action\\\":\\\"config\\\",\\\"layout\\\":{{ value }}}\","
                + "\"state_topic\":" + Json.quote(base + "/state") + ","
                + "\"value_template\":\"{{ value_json.layout }}\","
                + "\"options\":[\"4\",\"6\",\"8\"],"
                + "\"availability_topic\":" + Json.quote(avail) + ","
                + "\"device\":" + device
                + "}";
        c.publish(prefix + "/select/zenhome_" + id + "_layout/config", select, true);

        String[][] extras = {
                {"inputs", "HDMI inputs", "{\"action\":\"inputs\"}", "mdi:video-input-hdmi"},
                {"settings", "TV settings", "{\"action\":\"settings\"}", "mdi:cog"},
                {"restore", "Restore Zen Home", "{\"action\":\"restore\"}", "mdi:backup-restore"},
        };
        for (String[] b : extras) {
            String cfg = "{"
                    + "\"name\":" + Json.quote(b[1]) + ","
                    + "\"unique_id\":\"zenhome_" + id + "_" + b[0] + "\","
                    + "\"command_topic\":" + Json.quote(base + "/cmd") + ","
                    + "\"payload_press\":" + Json.quote(b[2]) + ","
                    + "\"availability_topic\":" + Json.quote(avail) + ","
                    + "\"icon\":" + Json.quote(b[3]) + ","
                    + "\"device\":" + device
                    + "}";
            c.publish(prefix + "/button/zenhome_" + id + "_" + b[0] + "/config", cfg, true);
        }
    }
}
