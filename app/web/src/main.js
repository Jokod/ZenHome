import "@fortawesome/fontawesome-free/css/fontawesome.min.css";
import "@fortawesome/fontawesome-free/css/solid.min.css";
import "./styles/main.css";
import { api, getPin, clearPin } from "./api.js";
import { mountLogin } from "./views/login.js";
import { mountShell } from "./views/shell.js";

const root = document.getElementById("root");

async function boot() {
  const pin = getPin();
  if (pin) {
    try {
      await api("GET", "/api/status");
      mountShell(root);
      return;
    } catch {
      clearPin();
    }
  }
  mountLogin(root, {
    onSuccess: () => mountShell(root),
  });
}

boot();
