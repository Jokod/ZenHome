import { api } from "../api.js";
import { el, field, toast, setBusy } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t } from "../i18n.js";

export function mqttPanel(ctx) {
  const msg = el("p", { class: "toast", hidden: true });
  const statusChip = el("span", { class: "chip", id: "mqttStatus" });
  const hint = el("pre", { class: "hint-box", id: "mqttHint" });

  const enabled = el("input", { id: "mqttEnabled", type: "checkbox" });
  const host = el("input", { id: "mqttHost", type: "text", placeholder: "192.168.1.10", autocomplete: "off" });
  const port = el("input", { id: "mqttPort", type: "number", min: "1", max: "65535", value: "1883", inputmode: "numeric" });
  const prefix = el("input", { id: "mqttPrefix", type: "text", placeholder: "homeassistant" });
  const user = el("input", { id: "mqttUser", type: "text", autocomplete: "username" });
  const pass = el("input", { id: "mqttPass", type: "password", autocomplete: "current-password" });
  const discovery = el("input", { id: "mqttDiscovery", type: "checkbox", checked: true });

  const save = el("button", {
    type: "button",
    class: "btn primary",
    text: t("common.save"),
    onClick: async () => {
      setBusy(save, true);
      try {
        const body = {
          enabled: enabled.checked ? "true" : "false",
          host: host.value,
          port: port.value,
          user: user.value,
          discovery: discovery.checked ? "true" : "false",
          prefix: prefix.value || "homeassistant",
        };
        if (pass.value) body.pass = pass.value;
        else body.keep_pass = "true";
        await api("POST", "/api/mqtt", body);
        toast(msg, t("mqtt.saved"));
        flash(t("mqtt.flashSaved"));
        await ctx.refresh();
      } catch (e) {
        toast(msg, e.message, true);
      } finally {
        setBusy(save, false);
      }
    },
  });

  const restart = el("button", {
    type: "button",
    class: "btn ghost",
    text: t("mqtt.reconnect"),
    onClick: async () => {
      setBusy(restart, true);
      try {
        await api("POST", "/api/mqtt/restart", {});
        toast(msg, t("mqtt.reconnecting"));
        setTimeout(() => ctx.refresh().catch(() => {}), 1200);
      } catch (e) {
        toast(msg, e.message, true);
      } finally {
        setBusy(restart, false);
      }
    },
  });

  const root = el("section", { class: "sheet", id: "tab-mqtt", hidden: true },
    el("header", { class: "sheet-head" },
      el("h2", { text: "MQTT" }),
      el("p", { text: t("mqtt.subtitle") }),
    ),
    el("div", { class: "stack" },
      toggle(enabled, t("mqtt.enable")),
      field(t("mqtt.broker"), host),
      el("div", { class: "duo" }, field(t("mqtt.port"), port), field(t("mqtt.prefix"), prefix)),
      field(t("mqtt.user"), user),
      field(t("mqtt.password"), pass),
      toggle(discovery, t("mqtt.discovery")),
      el("div", { class: "btn-row" }, save, restart),
      statusChip,
      msg,
      hint,
    ),
  );

  return {
    root,
    fillStatus(s) {
      const m = s.mqtt || {};
      if (m.enabled) {
        statusChip.textContent = m.connected ? t("mqtt.connected") : (m.error || t("mqtt.offline"));
        statusChip.className = "chip " + (m.connected ? "on" : "off");
      } else {
        statusChip.textContent = t("mqtt.disabled");
        statusChip.className = "chip";
      }
      hint.textContent = t("mqtt.hint") + (m.error ? t("mqtt.lastError", { error: m.error }) : "");
    },
    fill(s) {
      const m = s.mqtt || {};
      enabled.checked = !!m.enabled;
      host.value = m.host || "";
      port.value = m.port || 1883;
      user.value = m.user || "";
      pass.value = "";
      pass.placeholder = m.has_pass ? t("mqtt.passKept") : t("mqtt.passOptional");
      discovery.checked = m.discovery !== false;
      prefix.value = m.prefix || "homeassistant";
      this.fillStatus(s);
    },
  };
}

function toggle(input, label) {
  return el("label", { class: "toggle" }, input, el("span", { class: "toggle-ui" }), el("span", { text: label }));
}
