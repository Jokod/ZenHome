import { api } from "../api.js";
import { $, el, toast, setBusy, bindDropzone } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t } from "../i18n.js";

export function wallsPanel(ctx) {
  const msg = el("p", { class: "toast", hidden: true });
  const grid = el("div", { class: "wall-grid", id: "wallGrid" });
  const fileInput = el("input", {
    id: "wallFiles",
    type: "file",
    accept: "image/jpeg,image/png,image/webp",
    multiple: true,
  });
  const drop = el("div", { class: "dropzone", id: "drop" },
    fileInput,
    el("strong", { text: t("walls.add") }),
    el("span", { text: t("walls.formats") }),
    el("div", { class: "drop-progress", hidden: true }),
  );
  const progress = $(".drop-progress", drop);

  let uploading = false;

  async function uploadFiles(files) {
    if (uploading || !files.length) return;
    uploading = true;
    setBusy(uploadBtn, true);
    const list = [...files];
    progress.hidden = false;
    progress.style.setProperty("--p", "0%");
    progress.textContent = `0 / ${list.length}`;
    try {
      for (let i = 0; i < list.length; i++) {
        const f = list[i];
        const buf = await f.arrayBuffer();
        await api("POST", `/api/walls?name=${encodeURIComponent(f.name)}`, buf, true);
        const p = Math.round(((i + 1) / list.length) * 100);
        progress.style.setProperty("--p", `${p}%`);
        progress.textContent = `${i + 1} / ${list.length}`;
      }
      toast(msg, t("walls.imported"));
      flash(t("walls.flashImported", { count: list.length }));
      fileInput.value = "";
      await ctx.refresh();
    } catch (e) {
      toast(msg, e.message, true);
    } finally {
      progress.hidden = true;
      uploading = false;
      setBusy(uploadBtn, false);
    }
  }

  fileInput.addEventListener("change", () => uploadFiles(fileInput.files));
  bindDropzone(drop, uploadFiles);

  const uploadBtn = el("button", {
    type: "button",
    class: "btn primary",
    text: t("walls.import"),
    onClick: () => uploadFiles(fileInput.files),
  });
  const clearBtn = el("button", {
    type: "button",
    class: "btn ghost",
    text: t("walls.original"),
    onClick: async () => {
      if (!confirm(t("walls.confirmOriginal"))) return;
      setBusy(clearBtn, true);
      try {
        await api("POST", "/api/walls/clear", {});
        toast(msg, t("walls.restored"));
        flash(t("walls.flashRestored"));
        await ctx.refresh();
      } catch (e) {
        toast(msg, e.message, true);
      } finally {
        setBusy(clearBtn, false);
      }
    },
  });

  const root = el("section", { class: "sheet", id: "tab-walls", hidden: true },
    el("header", { class: "sheet-head" },
      el("h2", { text: t("walls.title") }),
      el("p", { text: t("walls.subtitle") }),
    ),
    drop,
    el("div", { class: "btn-row" }, uploadBtn, clearBtn),
    grid,
    msg,
  );

  return {
    root,
    render(list) {
      grid.replaceChildren();
      if (!list?.length) {
        grid.append(el("p", { class: "empty-note", text: t("walls.empty") }));
        return;
      }
      for (const name of list) {
        const del = el("button", {
          type: "button",
          class: "btn danger",
          text: t("walls.remove"),
          onClick: async () => {
            try {
              await api("DELETE", `/api/walls?name=${encodeURIComponent(name)}`);
              flash(t("walls.flashRemoved"));
              await ctx.refresh();
            } catch (e) {
              toast(msg, e.message, true);
            }
          },
        });
        grid.append(
          el("div", { class: "wall-card" },
            el("img", { alt: "", src: `/api/walls/${encodeURIComponent(name)}` }),
            el("div", { class: "meta" }, el("span", { text: name }), del),
          ),
        );
      }
    },
  };
}
