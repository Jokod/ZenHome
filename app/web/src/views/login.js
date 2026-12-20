import { api, setPin } from "../api.js";
import { el, toast, setBusy } from "../ui/dom.js";
import { t } from "../i18n.js";

export function mountLogin(root, { onSuccess }) {
  const err = el("p", { class: "toast err", hidden: true });
  const pinInput = el("input", {
    id: "pin",
    type: "password",
    inputmode: "numeric",
    pattern: "[0-9]*",
    maxlength: "4",
    placeholder: "••••",
    autocomplete: "one-time-code",
    autofocus: true,
  });
  const dots = el("div", { class: "pin-dots", "aria-hidden": "true" },
    ...[0, 1, 2, 3].map(() => el("span")),
  );

  function syncDots() {
    const len = pinInput.value.length;
    [...dots.children].forEach((d, i) => d.classList.toggle("on", i < len));
  }
  pinInput.addEventListener("input", syncDots);

  async function submit(e) {
    e?.preventDefault();
    const value = pinInput.value.trim();
    if (value.length < 4) {
      toast(err, t("login.pinShort"), true);
      return;
    }
    setBusy(goBtn, true);
    setPin(value);
    try {
      await api("GET", "/api/status");
      toast(err, "");
      onSuccess();
    } catch (ex) {
      setPin("");
      pinInput.value = "";
      syncDots();
      toast(err, ex.message || t("login.pinWrong"), true);
      login.classList.add("shake");
      setTimeout(() => login.classList.remove("shake"), 420);
    } finally {
      setBusy(goBtn, false);
    }
  }

  const pad = el("div", { class: "pin-pad", id: "pinPad" });
  for (const d of ["1", "2", "3", "4", "5", "6", "7", "8", "9", "clear", "0", "go"]) {
    const label = d === "clear" ? "⌫" : d === "go" ? "OK" : d;
    const b = el("button", {
      type: d === "go" ? "submit" : "button",
      class: d === "clear" ? "muted" : d === "go" ? "go" : "",
      text: label,
      dataset: d === "go" ? undefined : { digit: d },
      onClick: d === "go" ? undefined : () => {
        if (d === "clear") {
          pinInput.value = pinInput.value.slice(0, -1);
        } else if (pinInput.value.length < 4) {
          pinInput.value += d;
          if (pinInput.value.length === 4) submit();
        }
        syncDots();
      },
    });
    pad.append(b);
  }

  const goBtn = el("button", { type: "submit", class: "btn primary login-submit", text: t("login.enter") });

  const form = el("form", { id: "loginForm", class: "login-form", onSubmit: submit },
    el("label", { class: "sr-only", for: "pin", text: "PIN" }),
    dots,
    pinInput,
    pad,
    goBtn,
    err,
  );

  const login = el("div", { id: "login", class: "view login-view" },
    el("div", { class: "login-hero" },
      el("p", { class: "eyebrow", text: t("login.eyebrow") }),
      el("h1", { class: "display" }, "Zen", el("br"), "Home"),
      el("p", { class: "login-sub", text: t("login.hint") }),
    ),
    form,
  );

  root.replaceChildren(login);
  pinInput.focus();
  return { destroy() { root.replaceChildren(); } };
}
