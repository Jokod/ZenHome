import { api, clearPin } from "../api.js";
import { el, $$, icon } from "../ui/dom.js";
import { t } from "../i18n.js";
import { homePanel } from "../panels/home.js";
import { wallsPanel } from "../panels/walls.js";
import { remotePanel } from "../panels/remote.js";
import { appsPanel } from "../panels/apps.js";
import { mqttPanel } from "../panels/mqtt.js";
import { systemPanel } from "../panels/system.js";

const TABS = [
  { id: "home", ico: "house" },
  { id: "walls", ico: "image" },
  { id: "remote", ico: "gamepad" },
  { id: "apps", ico: "table-cells" },
  { id: "mqtt", ico: "network-wired" },
  { id: "system", ico: "gear" },
];

export function mountShell(root, { reload = () => location.reload() } = {}) {
  const urlHint = el("span", { class: "hint", id: "urlHint" });
  const mqttBadge = el("span", { class: "chip", id: "mqttBadge", hidden: true });

  let tab = "home";

  function applyStatus(s) {
    urlHint.textContent = `${s.url || ""}${s.version ? ` · v${s.version}` : ""}`;
    updateMqttBadge(s);
  }

  const ctx = {
    async refresh() {
      const s = await api("GET", "/api/status");
      applyStatus(s);
      home.fill(s);
      mqtt.fill(s);
      walls.render(s.walls || []);
      system.fill(s);
      return s;
    },
    /** Light poll: refreshes the MQTT badge and status without overwriting forms being edited. */
    async softRefresh() {
      const s = await api("GET", "/api/status");
      applyStatus(s);
      mqtt.fillStatus(s);
      return s;
    },
  };

  const home = homePanel(ctx);
  const walls = wallsPanel(ctx);
  const remote = remotePanel();
  const apps = appsPanel();
  const mqtt = mqttPanel(ctx);
  const system = systemPanel(ctx);

  const panels = { home, walls, remote, apps, mqtt, system };

  const content = el("main", { class: "content" },
    home.root, walls.root, remote.root, apps.root, mqtt.root, system.root,
  );

  const nav = el("nav", { class: "app-nav bottom-nav", role: "tablist", "aria-label": t("shell.nav") });
  for (const tabItem of TABS) {
    nav.append(
      el("button", {
        type: "button",
        class: `nav-item${tabItem.id === "home" ? " active" : ""}`,
        dataset: { tab: tabItem.id },
        onClick: () => setTab(tabItem.id),
      },
        icon(tabItem.ico, "nav-ico"),
        el("span", { text: t(`shell.tab.${tabItem.id}`) }),
      ),
    );
  }

  function setTab(id) {
    tab = id;
    Object.entries(panels).forEach(([k, p]) => {
      p.root.hidden = k !== id;
      p.root.classList.toggle("sheet-enter", k === id);
    });
    $$(".nav-item", nav).forEach((b) => b.classList.toggle("active", b.dataset.tab === id));
    window.scrollTo({ top: 0, behavior: "smooth" });
    if (id === "apps") apps.load();
    if (id === "remote") remote.load();
  }

  function updateMqttBadge(s) {
    const m = s.mqtt || {};
    if (m.enabled) {
      mqttBadge.hidden = false;
      mqttBadge.textContent = m.connected ? "MQTT OK" : "MQTT…";
      mqttBadge.className = "chip " + (m.connected ? "on" : "off");
    } else {
      mqttBadge.hidden = true;
    }
  }

  const shell = el("div", { id: "app", class: "view app-view" },
    el("header", { class: "app-bar" },
      el("div", { class: "app-bar-text" },
        el("strong", { text: "Zen Home" }),
        urlHint,
      ),
      el("div", { class: "app-bar-actions" },
        mqttBadge,
        el("button", {
          type: "button",
          id: "logout",
          class: "icon-btn",
          "aria-label": t("shell.logout"),
          title: t("shell.logout"),
          onClick: async () => {
            clearPin();
            try { await api("POST", "/api/logout", {}); } catch { /* ignore */ }
            reload();
          },
        }, icon("right-from-bracket")),
      ),
    ),
    el("div", { class: "app-body" }, nav, content),
  );

  root.replaceChildren(shell);

  ctx.refresh()
    .then(() => apps.load())
    .catch(() => {});

  let polling = false;
  const poll = setInterval(() => {
    if (document.hidden || polling || (tab !== "mqtt" && mqttBadge.hidden)) return;
    polling = true;
    ctx.softRefresh().catch(() => {}).finally(() => { polling = false; });
  }, 8000);

  return {
    destroy() {
      clearInterval(poll);
      root.replaceChildren();
    },
  };
}
