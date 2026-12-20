import { api, uploadWithProgress } from "../api.js";
import { $, el, toast, setBusy, icon, bindDropzone } from "../ui/dom.js";
import { flash } from "../ui/toast.js";
import { t } from "../i18n.js";

export function appsPanel() {
  let apps = [];
  const list = el("div", { class: "app-list", id: "appList" });
  const msg = el("p", { class: "toast", hidden: true });
  const filter = el("input", {
    id: "appFilter",
    type: "search",
    placeholder: t("apps.search"),
    enterkeyhint: "search",
  });
  const reload = el("button", {
    type: "button",
    class: "icon-btn",
    "aria-label": t("apps.refresh"),
    onClick: () => load(),
  }, icon("rotate"));

  const fileInput = el("input", {
    id: "apkFile",
    type: "file",
    accept: ".apk,.apkm,application/vnd.android.package-archive,application/octet-stream",
  });
  const drop = el("div", { class: "dropzone", id: "apkDrop" },
    fileInput,
    el("strong", {}, icon("file-arrow-up"), ` ${t("apps.dropTitle")}`),
    el("span", { text: t("apps.dropHint") }),
    el("div", { class: "drop-progress", hidden: true }),
  );
  const progress = $(".drop-progress", drop);
  const uploadBtn = el("button", {
    type: "button",
    class: "btn primary",
    onClick: () => uploadApk(fileInput.files?.[0]),
  }, icon("upload"), ` ${t("apps.send")}`);

  filter.addEventListener("input", render);

  fileInput.addEventListener("change", () => {
    if (fileInput.files?.[0]) uploadApk(fileInput.files[0]);
  });

  bindDropzone(drop, (files) => uploadApk(files[0]));

  async function uploadApk(file) {
    if (!file) return;
    const name = file.name || "app.apk";
    if (!/\.apkm?$/i.test(name)) {
      toast(msg, t("apps.badFile"), true);
      return;
    }
    if (file.size > 300 * 1024 * 1024) {
      toast(msg, t("apps.tooBig"), true);
      return;
    }
    if (!confirm(t("apps.confirmInstall", { name }))) {
      fileInput.value = "";
      return;
    }
    progress.hidden = false;
    progress.style.setProperty("--p", "0%");
    progress.textContent = t("apps.progress", { pct: 0 });
    setBusy(uploadBtn, true);
    toast(msg, "");
    try {
      const j = await uploadWithProgress(
        `/api/apk?name=${encodeURIComponent(name)}`,
        file,
        (pct) => {
          progress.style.setProperty("--p", `${pct}%`);
          progress.textContent = t("apps.progress", { pct });
        },
      );
      toast(msg, j.message || t("apps.sent"));
      flash(t("apps.flashSent"));
      fileInput.value = "";
      setTimeout(load, 2500);
    } catch (e) {
      toast(msg, e.message, true);
    } finally {
      progress.hidden = true;
      setBusy(uploadBtn, false);
    }
  }

  async function load() {
    reload.classList.add("spin");
    try {
      const j = await api("GET", "/api/apps");
      apps = j.apps || [];
      render();
    } catch {
      // keep the previous list; the next load retries
    } finally {
      reload.classList.remove("spin");
    }
  }

  function render() {
    const q = (filter.value || "").toLowerCase();
    list.replaceChildren();
    apps
      .filter((a) => !q || `${a.label} ${a.pkg}`.toLowerCase().includes(q))
      .forEach((a) => {
        const b = el("button", {
          type: "button",
          class: "btn app-item",
          onClick: async () => {
            b.classList.add("pulse");
            try {
              await api("POST", "/api/launch", { pkg: a.pkg });
              flash(t("apps.opening", { label: a.label }));
            } catch (e) {
              toast(msg, e.message, true);
            } finally {
              setTimeout(() => b.classList.remove("pulse"), 200);
            }
          },
        },
          el("span", { text: a.label }),
          el("span", { class: "pkg", text: a.ver ? `${a.pkg} · v${a.ver}` : a.pkg }),
        );
        const store = el("button", {
          type: "button",
          class: "icon-btn store-btn",
          title: t(a.play ? "apps.storeCheck" : "apps.storeOpen"),
          "aria-label": t("apps.storeLabel", { label: a.label }),
          onClick: () => openStore(a.pkg, a.label),
        }, icon("store"));
        const row = el("div", { class: "app-row" }, b, store);
        if (!a.protected) {
          row.append(el("button", {
            type: "button",
            class: "icon-btn del-btn",
            title: t("apps.uninstall"),
            "aria-label": t("apps.uninstallLabel", { label: a.label }),
            onClick: () => uninstall(a.pkg, a.label),
          }, icon("trash")));
        }
        list.append(row);
      });
  }

  async function uninstall(pkg, label) {
    if (!confirm(t("apps.confirmUninstall", { label }))) return;
    try {
      await api("POST", "/api/uninstall", { pkg });
      toast(msg, t("apps.uninstallPending"));
      flash(t("apps.flashUninstall", { label }));
      setTimeout(load, 8000);
    } catch (e) {
      toast(msg, e.message, true);
    }
  }

  async function openStore(pkg, label) {
    try {
      await api("POST", "/api/store", pkg ? { pkg } : {});
      flash(pkg ? t("apps.flashStore", { label }) : t("apps.flashStoreOpened"));
    } catch (e) {
      toast(msg, e.message, true);
    }
  }

  const root = el("section", { class: "sheet", id: "tab-apps", hidden: true },
    el("header", { class: "sheet-head" },
      el("h2", { text: t("apps.title") }),
      el("p", { text: t("apps.subtitle") }),
    ),
    el("div", { class: "btn-row" },
      el("button", { type: "button", class: "btn", onClick: () => openStore() },
        icon("store"), ` ${t("apps.updates")}`),
    ),
    el("p", { class: "hint-box", text: t("apps.updatesHint") }),
    drop,
    el("div", { class: "btn-row" }, uploadBtn),
    msg,
    el("div", { class: "search-bar" }, filter, reload),
    list,
  );

  return { root, load, render };
}
