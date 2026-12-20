import { api } from "../api.js";
import { el, field, toast, setBusy } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t, locale } from "../i18n.js";

export function homePanel(ctx) {
  /** @type {{ pkg: string, label: string }[]} */
  let catalog = [];
  /** @type {string[]} */
  let selected = [];
  let autoMode = true;

  const msg = el("p", { class: "toast", hidden: true });
  const titleMode = el("select", { id: "titleMode" },
    el("option", { value: "device", text: t("home.titleDevice") }),
    el("option", { value: "custom", text: t("common.custom") }),
    el("option", { value: "none", text: t("home.titleNone") }),
  );
  const titleText = el("input", { id: "titleText", type: "text", maxlength: "40", placeholder: t("home.titlePlaceholder") });
  const layout = el("select", { id: "layout" },
    el("option", { value: "4", text: t("home.layout4") }),
    el("option", { value: "6", text: t("home.layout6") }),
    el("option", { value: "8", text: t("home.layout8") }),
  );
  const interval = el("input", { id: "interval", type: "number", min: "10", max: "600", inputmode: "numeric" });

  const dockMode = el("select", { id: "dockMode" },
    el("option", { value: "auto", text: t("home.dockAuto") }),
    el("option", { value: "custom", text: t("common.custom") }),
  );
  const chipList = el("div", { class: "dock-chips", id: "dockChips" });
  const addSelect = el("select", { id: "dockAdd", class: "dock-add" },
    el("option", { value: "", text: t("home.addApp") }),
  );
  const dockHint = el("p", { class: "dock-hint", text: "" });
  const dockEditor = el("div", { class: "dock-editor", hidden: true },
    chipList,
    addSelect,
    dockHint,
  );

  layout.addEventListener("change", () => {
    trimToLayout();
    renderChips();
    fillAddSelect();
    updateHint();
  });

  dockMode.addEventListener("change", () => {
    autoMode = dockMode.value === "auto";
    dockEditor.hidden = autoMode;
    updateHint();
    if (!autoMode) loadCatalog();
  });

  addSelect.addEventListener("change", () => {
    const pkg = addSelect.value;
    if (!pkg) return;
    const max = maxSlots();
    if (selected.includes(pkg)) {
      addSelect.value = "";
      return;
    }
    if (selected.length >= max) {
      toast(msg, t("home.max", { max }), true);
      addSelect.value = "";
      return;
    }
    selected.push(pkg);
    addSelect.value = "";
    renderChips();
    fillAddSelect();
    updateHint();
  });

  const save = el("button", {
    type: "button",
    class: "btn primary block",
    text: t("common.save"),
    onClick: async () => {
      setBusy(save, true);
      try {
        trimToLayout();
        const dockValue = autoMode ? "auto" : (selected.join(",") || "auto");
        await api("POST", "/api/config", {
          title_mode: titleMode.value,
          title: titleText.value,
          layout: layout.value,
          dock: dockValue,
          interval: interval.value,
        });
        toast(msg, t("home.saved"));
        flash(t("home.flashSaved"));
      } catch (e) {
        toast(msg, e.message, true);
        return;
      } finally {
        setBusy(save, false);
      }
      await ctx.refresh().catch(() => {});
    },
  });

  const root = el("section", { class: "sheet", id: "tab-home" },
    el("header", { class: "sheet-head" },
      el("h2", { text: t("home.title") }),
      el("p", { text: t("home.subtitle") }),
    ),
    el("div", { class: "stack" },
      field(t("home.titleMode"), titleMode),
      field(t("home.titleText"), titleText),
      el("div", { class: "duo" },
        field(t("home.layout"), layout),
        field(t("home.interval"), interval),
      ),
      field(t("home.dock"), dockMode),
      dockEditor,
      save,
      msg,
    ),
  );

  function maxSlots() {
    const n = parseInt(layout.value, 10);
    return n === 6 || n === 8 ? n : 4;
  }

  function labelFor(pkg) {
    const hit = catalog.find((a) => a.pkg === pkg);
    return hit ? hit.label : pkg;
  }

  function trimToLayout() {
    const max = maxSlots();
    if (selected.length > max) selected = selected.slice(0, max);
  }

  function renderChips() {
    chipList.replaceChildren();
    if (!selected.length) {
      chipList.append(el("p", { class: "empty-note", text: t("home.noApps") }));
      return;
    }
    selected.forEach((pkg, index) => {
      const remove = el("button", {
        type: "button",
        class: "dock-chip-x",
        "aria-label": t("home.remove", { label: labelFor(pkg) }),
        text: "×",
        onClick: () => {
          selected = selected.filter((p) => p !== pkg);
          renderChips();
          fillAddSelect();
          updateHint();
        },
      });
      const up = el("button", {
        type: "button",
        class: "dock-chip-move",
        "aria-label": t("home.up"),
        text: "↑",
        hidden: index === 0,
        onClick: () => {
          const t = selected[index - 1];
          selected[index - 1] = selected[index];
          selected[index] = t;
          renderChips();
        },
      });
      const down = el("button", {
        type: "button",
        class: "dock-chip-move",
        "aria-label": t("home.down"),
        text: "↓",
        hidden: index === selected.length - 1,
        onClick: () => {
          const t = selected[index + 1];
          selected[index + 1] = selected[index];
          selected[index] = t;
          renderChips();
        },
      });
      chipList.append(
        el("div", { class: "dock-chip", title: pkg },
          el("span", { class: "dock-chip-label", text: labelFor(pkg) }),
          el("span", { class: "dock-chip-pkg", text: pkg }),
          el("span", { class: "dock-chip-actions" }, up, down, remove),
        ),
      );
    });
  }

  function fillAddSelect() {
    const max = maxSlots();
    const available = catalog
      .filter((a) => !selected.includes(a.pkg))
      .sort((a, b) => a.label.localeCompare(b.label, locale, { sensitivity: "base" }));
    addSelect.replaceChildren(el("option", { value: "", text: t("home.addApp") }));
    addSelect.disabled = selected.length >= max || available.length === 0;
    for (const a of available) {
      addSelect.append(el("option", { value: a.pkg, text: `${a.label}  ·  ${a.pkg}` }));
    }
  }

  function updateHint() {
    if (autoMode) {
      dockHint.textContent = t("home.hintAuto");
      return;
    }
    const max = maxSlots();
    dockHint.textContent = t("home.hintSlots", { count: selected.length, max });
  }

  async function loadCatalog() {
    try {
      const j = await api("GET", "/api/apps");
      catalog = j.apps || [];
    } catch {
      catalog = [];
    }
    fillAddSelect();
    renderChips();
  }

  function parseDock(s) {
    const raw = s.dock || "";
    const isAuto = s.dock_auto === true
      || s.dock_auto === "true"
      || !raw
      || /^auto$/i.test(raw.trim());
    autoMode = isAuto;
    dockMode.value = autoMode ? "auto" : "custom";
    dockEditor.hidden = autoMode;
    if (autoMode) {
      selected = [];
    } else {
      selected = raw.split(/[,;\s]+/).map((p) => p.trim()).filter(Boolean);
      // de-duplicate, keeping the order
      const seen = new Set();
      selected = selected.filter((p) => (seen.has(p) ? false : (seen.add(p), true)));
      trimToLayout();
    }
    renderChips();
    fillAddSelect();
    updateHint();
  }

  return {
    root,
    fill(s) {
      titleMode.value = s.title_mode || "device";
      titleText.value = s.title || "";
      layout.value = String(s.layout || 4);
      interval.value = s.interval || 60;
      parseDock(s);
      if (!autoMode) loadCatalog();
    },
  };
}
