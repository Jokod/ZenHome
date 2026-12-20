export function $(sel, root = document) {
  return root.querySelector(sel);
}

export function $$(sel, root = document) {
  return [...root.querySelectorAll(sel)];
}

export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (v == null || v === false) continue;
    if (k === "class") node.className = v;
    else if (k === "text") node.textContent = v;
    else if (k === "dataset") Object.assign(node.dataset, v);
    else if (k.startsWith("on") && typeof v === "function") {
      node.addEventListener(k.slice(2).toLowerCase(), v);
    } else if (k === "hidden") node.hidden = !!v;
    else node.setAttribute(k, v === true ? "" : String(v));
  }
  for (const c of children.flat()) {
    if (c == null || c === false) continue;
    node.append(c.nodeType ? c : document.createTextNode(String(c)));
  }
  return node;
}

export function field(label, control) {
  return el("label", { class: "field" }, el("span", { text: label }), control);
}

/** Drag-and-drop highlighting for `zone`; calls `onFiles` with the dropped files, if any. */
export function bindDropzone(zone, onFiles) {
  for (const ev of ["dragenter", "dragover"]) {
    zone.addEventListener(ev, (e) => {
      e.preventDefault();
      zone.classList.add("over");
    });
  }
  for (const ev of ["dragleave", "drop"]) {
    zone.addEventListener(ev, (e) => {
      e.preventDefault();
      zone.classList.remove("over");
    });
  }
  zone.addEventListener("drop", (e) => {
    const files = e.dataTransfer?.files;
    if (files?.length) onFiles(files);
  });
}

export function toast(target, msg, isErr = false) {
  if (!target) return;
  target.hidden = !msg;
  target.textContent = msg || "";
  target.className = "toast " + (isErr ? "err" : "ok");
}

export function setBusy(btn, busy) {
  if (!btn) return;
  btn.disabled = !!busy;
  btn.classList.toggle("is-busy", !!busy);
}

/** Font Awesome icon: icon("house") → <i class="fa-solid fa-house"> */
export function icon(name, extra = "") {
  const cls = `fa-solid fa-${name}${extra ? ` ${extra}` : ""}`;
  return el("i", { class: cls, "aria-hidden": "true" });
}
