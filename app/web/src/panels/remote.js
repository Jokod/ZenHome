import { api } from "../api.js";
import { el, toast, icon } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t } from "../i18n.js";

// Labels come from the "remote.key.<key>" dictionary entries.
const MEDIA = [
  { key: "play_pause", ico: "circle-play" },
  { key: "play", ico: "play" },
  { key: "pause", ico: "pause" },
  { key: "stop", ico: "stop" },
  { key: "prev", ico: "backward-step" },
  { key: "next", ico: "forward-step" },
  { key: "rewind", ico: "backward" },
  { key: "forward", ico: "forward" },
];

const NAV = [
  { key: "home", ico: "house" },
  { key: "back", ico: "arrow-left" },
  { key: "menu", ico: "bars" },
  { key: "vol_up", ico: "volume-high" },
  { key: "vol_down", ico: "volume-low" },
  { key: "mute", ico: "volume-xmark" },
  { key: "ch_up", ico: "plus" },
  { key: "ch_down", ico: "minus" },
];

function keyboardCard() {
  const status = el("p", { class: "kbd-status", text: "…" });
  const ta = el("textarea", {
    id: "kbdText",
    rows: "3",
    maxlength: "2000",
    placeholder: t("remote.kbdPlaceholder"),
    autocomplete: "off",
    autocapitalize: "sentences",
  });
  const msg = el("p", { class: "toast err", hidden: true });
  let enabled = false;

  async function refresh() {
    try {
      const j = await api("GET", "/api/text");
      enabled = !!j.enabled;
      status.classList.toggle("on", enabled && j.field);
      if (!enabled) {
        status.textContent = t("remote.kbdDisabled");
      } else if (!j.field) {
        status.textContent = t("remote.kbdNoField");
      } else {
        status.textContent = t(j.password ? "remote.kbdPassword" : "remote.kbdField");
        return j;
      }
    } catch (e) {
      status.textContent = e.message;
    }
    return null;
  }

  async function send({ append, enter }) {
    const text = ta.value;
    try {
      const j = await api("POST", "/api/text", { text, append: !!append, enter: !!enter });
      toast(msg, "");
      if (enter && j.enter === false) {
        toast(msg, t("remote.noEnter"), true);
      } else {
        flash(t("remote.flashSent"));
      }
      if (append) ta.value = "";
    } catch (e) {
      toast(msg, e.message, true);
      refresh();
    }
  }

  const root = el("div", { class: "kbd-card" },
    el("p", { class: "remote-label", text: t("remote.keyboard") }),
    status,
    ta,
    el("div", { class: "btn-row" },
      el("button", { type: "button", class: "btn primary", onClick: () => send({ append: false }) },
        icon("keyboard"), ` ${t("remote.replace")}`),
      el("button", { type: "button", class: "btn", onClick: () => send({ append: true }) },
        icon("plus"), ` ${t("remote.append")}`),
      el("button", { type: "button", class: "btn", onClick: () => send({ append: false, enter: true }) },
        icon("arrow-turn-down"), ` ${t("remote.sendEnter")}`),
    ),
    el("div", { class: "btn-row" },
      el("button", { type: "button", class: "btn ghost", onClick: async () => {
        const j = await refresh();
        if (j && !j.password) ta.value = j.text || "";
      } }, icon("rotate"), ` ${t("remote.read")}`),
      el("button", { type: "button", class: "btn ghost", onClick: () => {
        ta.value = "";
        send({ append: false });
      } }, icon("eraser"), ` ${t("remote.clear")}`),
      el("button", { type: "button", class: "btn ghost", onClick: async () => {
        try { await api("POST", "/api/a11y", {}); } catch (e) { toast(msg, e.message, true); }
      } }, icon("universal-access"), ` ${t("remote.openA11y")}`),
    ),
    msg,
  );
  return { root, refresh };
}

export function remotePanel() {
  const msg = el("p", { class: "toast err", hidden: true });

  async function sendKey(key, btn) {
    btn?.classList.add("pulse");
    setTimeout(() => btn?.classList.remove("pulse"), 180);
    if (navigator.vibrate) navigator.vibrate(key === "power" ? 30 : 12);
    try {
      await api("POST", "/api/key", { key });
      toast(msg, "");
    } catch (e) {
      toast(msg, e.message, true);
    }
  }

  const power = el("button", {
    type: "button",
    class: "key power",
    "aria-label": t("remote.key.power"),
    title: t("remote.key.power"),
    dataset: { key: "power" },
    onClick: () => sendKey("power", power),
  }, icon("power-off"));

  const dpad = el("div", { class: "dpad" },
    keyBtn("up", "chevron-up"),
    el("div", { class: "dpad-row" },
      keyBtn("left", "chevron-left"),
      keyBtn("ok", "circle-check", "ok"),
      keyBtn("right", "chevron-right"),
    ),
    keyBtn("down", "chevron-down"),
  );

  const mediaGrid = el("div", { class: "key-grid media" });
  for (const k of MEDIA) mediaGrid.append(softKey(k.key, k.ico));

  const navGrid = el("div", { class: "key-grid" });
  for (const k of NAV) navGrid.append(softKey(k.key, k.ico));
  navGrid.append(
    softKey("input", "tv"),
    actionBtn(t("remote.hdmi"), "plug", () => api("POST", "/api/inputs", {})),
    actionBtn(t("remote.settings"), "sliders", () => api("POST", "/api/settings", {})),
  );

  function keyBtn(key, ico, extra = "") {
    const label = t(`remote.key.${key}`);
    const b = el("button", {
      type: "button",
      class: `key ${extra}`.trim(),
      "aria-label": label,
      title: label,
      dataset: { key },
      onClick: () => sendKey(key, b),
    }, icon(ico));
    return b;
  }

  function softKey(key, ico) {
    const label = t(`remote.key.${key}`);
    const b = el("button", {
      type: "button",
      class: "key soft",
      "aria-label": label,
      title: label,
      dataset: { key },
      onClick: () => sendKey(key, b),
    }, icon(ico), el("span", { class: "key-cap", text: label }));
    return b;
  }

  function actionBtn(label, ico, fn) {
    const b = el("button", {
      type: "button",
      class: "key soft",
      "aria-label": label,
      title: label,
      onClick: async () => {
        b.classList.add("pulse");
        setTimeout(() => b.classList.remove("pulse"), 180);
        try {
          await fn();
          toast(msg, "");
        } catch (e) {
          toast(msg, e.message, true);
        }
      },
    }, icon(ico), el("span", { class: "key-cap", text: label }));
    return b;
  }

  const kbd = keyboardCard();

  const root = el("section", { class: "sheet", id: "tab-remote", hidden: true },
    el("header", { class: "sheet-head" },
      el("h2", { text: t("remote.title") }),
      el("p", { text: t("remote.subtitle") }),
    ),
    el("div", { class: "remote-stage stacked" },
      el("div", { class: "remote-main" },
        el("div", { class: "remote-pad" },
          power,
          dpad,
        ),
        el("div", { class: "remote-side" },
          el("p", { class: "remote-label", text: t("remote.playback") }),
          mediaGrid,
          el("p", { class: "remote-label", text: t("remote.navVolume") }),
          navGrid,
        ),
      ),
    ),
    kbd.root,
    msg,
  );

  return { root, load: () => kbd.refresh() };
}
