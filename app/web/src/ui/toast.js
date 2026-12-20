import { el } from "./dom.js";

let host;

function ensureHost() {
  if (host) return host;
  host = el("div", { class: "toast-host", "aria-live": "polite" });
  document.body.append(host);
  return host;
}

export function flash(message, { err = false, ms = 2800 } = {}) {
  if (!message) return;
  const node = el("div", { class: `toast-float ${err ? "err" : "ok"}`, text: message });
  ensureHost().append(node);
  requestAnimationFrame(() => node.classList.add("show"));
  setTimeout(() => {
    node.classList.remove("show");
    setTimeout(() => node.remove(), 280);
  }, ms);
}
