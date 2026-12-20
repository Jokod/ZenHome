import { api, setPin } from "../api.js";
import { el, toast, setBusy, icon } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t, locale } from "../i18n.js";

function formatAt(ms) {
  const n = Number(ms) || 0;
  if (!n) return "—";
  return new Date(n).toLocaleString(locale, {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function systemPanel(ctx) {
  const msg = el("p", { class: "toast", hidden: true });
  const version = el("strong", { id: "appVersion", text: "—" });
  const sysUrl = el("div", { id: "sysUrl" });
  const snapList = el("div", { class: "snap-list" });
  const labelInput = el("input", {
    type: "text",
    maxlength: "40",
    placeholder: t("system.snapName"),
    autocomplete: "off",
  });

  function action(kids, classes, confirmMsg, run) {
    const b = el("button", {
      type: "button",
      class: `btn block ${classes}`,
      onClick: async () => {
        if (!confirm(confirmMsg)) return;
        setBusy(b, true);
        try {
          await run();
        } catch (e) {
          toast(msg, e.message, true);
        } finally {
          setBusy(b, false);
        }
      },
    }, ...kids);
    return b;
  }

  const saveBtn = el("button", {
    type: "button",
    class: "btn primary",
    onClick: async () => {
      setBusy(saveBtn, true);
      try {
        const label = (labelInput.value || "").trim();
        const j = await api("POST", "/api/snapshot", label ? { label } : {});
        labelInput.value = "";
        toast(msg, t("system.snapSaved"));
        flash(t("system.flashSnap"));
        renderSnaps(j.snapshots);
        await ctx.refresh();
      } catch (e) {
        toast(msg, e.message, true);
      } finally {
        setBusy(saveBtn, false);
      }
    },
  }, icon("floppy-disk"), ` ${t("common.save")}`);

  function renderSnaps(list) {
    snapList.replaceChildren();
    if (!list?.length) {
      snapList.append(el("p", { class: "empty-note", text: t("system.noSnaps") }));
      return;
    }
    for (const s of list) {
      const restore = el("button", {
        type: "button",
        class: "btn primary",
        onClick: async () => {
          if (!confirm(t("system.confirmRestore", { name: s.label || s.id }))) return;
          setBusy(restore, true);
          try {
            await api("POST", "/api/restore", { which: s.id });
            toast(msg, t("system.restored"));
            flash(t("system.flashRestored"));
            await ctx.refresh();
          } catch (e) {
            toast(msg, e.message, true);
          } finally {
            setBusy(restore, false);
          }
        },
      }, icon("rotate-left"), ` ${t("system.restore")}`);

      const rowActions = el("div", { class: "snap-actions" }, restore);

      if (!s.locked) {
        const del = el("button", {
          type: "button",
          class: "btn ghost danger-text",
          onClick: async () => {
            if (!confirm(t("system.confirmDelete", { name: s.label || s.id }))) return;
            setBusy(del, true);
            try {
              const j = await api("DELETE", `/api/snapshot?which=${encodeURIComponent(s.id)}`);
              flash(t("system.flashDeleted"));
              renderSnaps(j.snapshots);
              await ctx.refresh();
            } catch (e) {
              toast(msg, e.message, true);
            } finally {
              setBusy(del, false);
            }
          },
        }, icon("trash"), ` ${t("system.delete")}`);
        rowActions.append(del);
      } else {
        rowActions.append(el("span", { class: "snap-lock" }, icon("lock"), ` ${t("system.locked")}`));
      }

      snapList.append(
        el("article", { class: "snap-item" },
          el("div", { class: "snap-meta" },
            el("strong", { text: s.label || s.id }),
            el("span", { class: "snap-date", text: formatAt(s.at) }),
            el("span", { class: "snap-id", text: s.id }),
          ),
          rowActions,
        ),
      );
    }
  }

  const root = el("section", { class: "sheet", id: "tab-system", hidden: true },
    el("header", { class: "sheet-head" },
      el("h2", { text: t("system.title") }),
      el("p", { text: t("system.subtitle") }),
    ),
    el("div", { class: "stack" },
      el("div", { class: "snap-create" },
        el("label", { class: "field" },
          el("span", { text: t("system.newSnap") }),
          labelInput,
        ),
        saveBtn,
      ),
      el("p", { class: "remote-label", text: t("system.saved") }),
      snapList,
      action(
        [icon("clock-rotate-left"), ` ${t("system.reset")}`],
        "danger",
        t("system.confirmReset"),
        async () => {
          await api("POST", "/api/restore", { which: "defaults", clear_walls: "true" });
          toast(msg, t("system.resetDone"));
          flash(t("system.flashReset"));
          await ctx.refresh();
        },
      ),
      action(
        [icon("key"), ` ${t("system.newPin")}`],
        "danger",
        t("system.confirmPin"),
        async () => {
          const j = await api("POST", "/api/pin/regenerate", {});
          setPin(j.pin);
          toast(msg, t("system.pinDone", { pin: j.pin }));
          flash(t("system.flashPin"));
          await ctx.refresh();
        },
      ),
      msg,
      el("div", { class: "meta" },
        el("div", {}, `${t("system.version")} `, version),
        sysUrl,
      ),
    ),
  );

  return {
    root,
    fill(s) {
      version.textContent = s.version || "—";
      sysUrl.textContent = s.url || "";
      renderSnaps(s.snapshots || []);
    },
  };
}
