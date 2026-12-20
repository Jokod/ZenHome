# Zen Home · MQTT and Home Assistant discovery

## Security (important)

- The `zenhome/<id>/cmd` topic **controls the TV without the HTTP PIN**. Protect the broker: authentication, ACLs (only Home Assistant and Zen Home may publish), ideally an isolated network.
- MQTT is plain TCP for now (Zen Home has no TLS). On a public or untrusted Wi-Fi, do not enable MQTT, or put the broker behind a trusted VLAN.
- Do not leave Mosquitto anonymous on the LAN.

## Setup (web panel)

1. Open `http://TV_IP:8080` with the PIN shown on the TV.
2. Go to the **MQTT** tab.
3. Enter the broker IP (often that of Home Assistant / Mosquitto), port `1883`, and a user and password if needed.
4. Leave **HA discovery** ticked, with the `homeassistant` prefix.
5. Click **Save MQTT**.

The entities appear in Home Assistant under the device **Zen Home \<TV name\>**.

## Topics

| Topic | Direction | Content |
|---|---|---|
| `zenhome/<id>/cmd` | HA → TV | JSON commands |
| `zenhome/<id>/state` | TV → HA (retained) | state JSON (same as `/api/status`) |
| `zenhome/<id>/status` | TV → HA (retained) | `online`, published on each connection (no last-will message: `offline` is never published) |
| `homeassistant/.../config` | TV → HA (retained) | automatic discovery |

`<id>` is the TV's `ANDROID_ID` (lowercase hex), visible in the entity names. If it is unavailable, the TV's IP address with dashes is used.

## `…/cmd` payloads

```json
{"key":"home"}
{"key":"vol_up"}
{"key":"power"}
{"key":"play_pause"}
{"key":"stop"}
{"action":"launch","pkg":"com.netflix.ninja"}
{"action":"inputs"}
{"action":"settings"}
{"action":"restore"}
{"action":"config","layout":6,"interval":45,"title_mode":"custom","title":"Living room"}
```

Short forms are also accepted: `home`, `key:back`, `launch:com.netflix.ninja`.

Accepted keys: `home`, `back`, `up`, `down`, `left`, `right`, `ok` (`enter`, `center`), `menu`, `input` (`tv`, `source`), `power`, `sleep`, `wake`, `play`, `pause`, `play_pause`, `stop`, `prev`, `next`, `rewind`, `forward`, `ch_up`, `ch_down`, `vol_up`, `vol_down`, `mute`. A key is 1 to 32 letters, digits or underscores.

`config` fields (all optional):

| Field | Values |
|---|---|
| `title_mode` | `device` (the TV's name), `custom` (use `title`), `none` |
| `title` | your title text |
| `layout` | `4`, `6` or `8` (anything else becomes `4`) |
| `dock` | comma-separated package names, or `auto` |
| `interval` | seconds between photos, 10 to 600 |

## Entities created by discovery

- Buttons: power, home, back, OK, arrows, play, pause, play/pause, stop, previous, next, rewind, forward, volume up and down, mute, channel up and down, menu, source, HDMI inputs, TV settings, restore Zen Home
- Sensor: Zen Home state (value = title mode, JSON attributes)
- Number: photo interval (10 to 600 s, step 5)
- Select: layout 4 / 6 / 8

Entity names are in English (for example *Home*, *Back*, *Mute*, *TV settings*, *Photo interval*, *Layout*). The `unique_id` values (`zenhome_<id>_<key>`) are language independent; you can rename entities in Home Assistant.

## Without discovery

You can still use `mqtt.publish` or the REST API (`docs/home-assistant.yaml`).
