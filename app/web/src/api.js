import { t } from "./i18n.js";

/** HTTP client for the TV's embedded server; the PIN lives in sessionStorage. */

let pin = sessionStorage.getItem("zen_pin") || "";

export function getPin() {
  return pin;
}

export function setPin(value) {
  pin = (value || "").trim();
  if (pin) sessionStorage.setItem("zen_pin", pin);
  else sessionStorage.removeItem("zen_pin");
}

export function clearPin() {
  pin = "";
  sessionStorage.removeItem("zen_pin");
}

export async function api(method, path, body, raw = false) {
  const headers = { "X-Zen-Pin": pin };
  const opts = { method, headers, credentials: "same-origin" };

  if (raw) {
    opts.body = body;
    headers["Content-Type"] = "application/octet-stream";
  } else if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    opts.body = typeof body === "string" ? body : JSON.stringify(body);
  }

  const r = await fetch(path, opts);
  let j = {};
  try {
    j = await r.json();
  } catch {
    // empty or non-JSON body: only the status code matters
  }
  if (!r.ok) throw new Error((j && j.error) || `HTTP ${r.status}`);
  return j;
}

/** Binary upload with progress (APK). `file` is a File or Blob. */
export function uploadWithProgress(path, file, onProgress) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open("POST", path);
    xhr.withCredentials = true;
    xhr.setRequestHeader("X-Zen-Pin", pin);
    xhr.setRequestHeader("Content-Type", "application/octet-stream");
    xhr.upload.onprogress = (e) => {
      if (!e.lengthComputable || typeof onProgress !== "function") return;
      onProgress(Math.min(100, Math.round((e.loaded / e.total) * 100)));
    };
    xhr.onload = () => {
      let j = {};
      try {
        j = JSON.parse(xhr.responseText || "{}");
      } catch {
        // empty or non-JSON body: only the status code matters
      }
      if (xhr.status >= 200 && xhr.status < 300) resolve(j);
      else reject(new Error((j && j.error) || `HTTP ${xhr.status}`));
    };
    xhr.onerror = () => reject(new Error(t("api.network")));
    xhr.ontimeout = () => reject(new Error(t("api.timeout")));
    xhr.timeout = 600000;
    xhr.send(file);
  });
}
