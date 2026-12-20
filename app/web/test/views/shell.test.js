import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({
  api: vi.fn(),
  setPin: vi.fn(),
  clearPin: vi.fn(),
  uploadWithProgress: vi.fn(),
}));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api, clearPin } from "../../src/api.js";
import { mountShell } from "../../src/views/shell.js";

let root;
let reload;

const STATUS = {
  url: "http://tv:8080",
  version: "2.7 (18)",
  title_mode: "device",
  layout: 4,
  interval: 60,
  walls: [],
  snapshots: [],
  mqtt: { enabled: false },
};

function route(extra = {}) {
  api.mockImplementation(async (method, path) => {
    if (path === "/api/status") return { ...STATUS, ...extra };
    if (path === "/api/apps") return { apps: [] };
    if (path === "/api/text") return { enabled: false };
    return {};
  });
}

beforeEach(() => {
  vi.useFakeTimers();
  window.scrollTo = vi.fn();
  api.mockReset();
  clearPin.mockReset();
  reload = vi.fn();
  root = document.createElement("div");
  document.body.append(root);
});

afterEach(() => {
  vi.useRealTimers();
  root.remove();
});

describe("shell", () => {
  it("renders the six tabs and fills the panels from the status", async () => {
    route();
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    expect(root.querySelectorAll(".nav-item").length).toBe(6);
    expect(root.querySelector("#urlHint").textContent).toBe("http://tv:8080 · v2.7 (18)");
    expect(root.querySelector("#appVersion").textContent).toBe("2.7 (18)");
  });

  it("copes with a status without url, version, walls or mqtt", async () => {
    api.mockImplementation(async (method, path) => (path === "/api/apps" ? { apps: [] } : {}));
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    expect(root.querySelector("#urlHint").textContent).toBe("");
  });

  it("ignores a failing first refresh", async () => {
    api.mockRejectedValue(new Error("401"));
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    expect(root.querySelector("#app")).not.toBeNull();
  });

  it("switches tabs, loading the apps and the remote when they open", async () => {
    route();
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    api.mockClear();
    root.querySelector("[data-tab='apps']").click();
    expect(root.querySelector("#tab-apps").hidden).toBe(false);
    expect(root.querySelector("#tab-home").hidden).toBe(true);
    expect(root.querySelector("[data-tab='apps']").classList.contains("active")).toBe(true);
    expect(api).toHaveBeenCalledWith("GET", "/api/apps");
    root.querySelector("[data-tab='remote']").click();
    expect(api).toHaveBeenCalledWith("GET", "/api/text");
    root.querySelector("[data-tab='walls']").click();
    expect(window.scrollTo).toHaveBeenCalled();
  });

  it("shows the MQTT badge for the connected and the connecting states", async () => {
    route({ mqtt: { enabled: true, connected: true } });
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    const badge = root.querySelector("#mqttBadge");
    expect(badge.hidden).toBe(false);
    expect(badge.textContent).toBe("MQTT OK");
    expect(badge.className).toBe("chip on");
    route({ mqtt: { enabled: true, connected: false } });
    await vi.advanceTimersByTimeAsync(8000);
    expect(badge.textContent).toBe("MQTT…");
    expect(badge.className).toBe("chip off");
    route({ mqtt: { enabled: false } });
    await vi.advanceTimersByTimeAsync(8000);
    expect(badge.hidden).toBe(true);
  });

  it("polls only while the page is visible and MQTT matters", async () => {
    route();
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    api.mockClear();
    await vi.advanceTimersByTimeAsync(8000);                     // Home tab, badge hidden: no call
    expect(api).not.toHaveBeenCalled();
    root.querySelector("[data-tab='mqtt']").click();
    route({ url: "", version: "" });                              // status without address or version
    await vi.advanceTimersByTimeAsync(8000);
    expect(api).toHaveBeenCalledWith("GET", "/api/status");
    expect(root.querySelector("#urlHint").textContent).toBe("");
    api.mockClear();
    Object.defineProperty(document, "hidden", { value: true, configurable: true });
    await vi.advanceTimersByTimeAsync(8000);
    expect(api).not.toHaveBeenCalled();
    Object.defineProperty(document, "hidden", { value: false, configurable: true });
    api.mockRejectedValue(new Error("offline"));
    await vi.advanceTimersByTimeAsync(8000);                     // a failing poll is ignored
    expect(api).toHaveBeenCalled();
  });

  it("does not stack poll requests while one is still pending", async () => {
    route();
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    root.querySelector("[data-tab='mqtt']").click();
    api.mockClear();
    let finish;
    api.mockImplementation(() => new Promise((resolve) => { finish = resolve; }));
    await vi.advanceTimersByTimeAsync(8000);
    await vi.advanceTimersByTimeAsync(8000);
    expect(api).toHaveBeenCalledTimes(1);
    finish({ ...STATUS });
    await vi.advanceTimersByTimeAsync(8000);
    expect(api).toHaveBeenCalledTimes(2);
  });

  it("logs out: forgets the PIN, tells the TV, reloads (even if the call fails)", async () => {
    route();
    mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    root.querySelector("#logout").click();
    await vi.advanceTimersByTimeAsync(0);
    expect(clearPin).toHaveBeenCalled();
    expect(api).toHaveBeenCalledWith("POST", "/api/logout", {});
    expect(reload).toHaveBeenCalledTimes(1);
    api.mockRejectedValue(new Error("x"));
    root.querySelector("#logout").click();
    await vi.advanceTimersByTimeAsync(0);
    expect(reload).toHaveBeenCalledTimes(2);
  });

  it("reloads the page by default (jsdom cannot navigate, it only reports it)", async () => {
    route();
    const errors = vi.spyOn(console, "error").mockImplementation(() => {});
    mountShell(root);
    await vi.advanceTimersByTimeAsync(0);
    root.querySelector("#logout").click();
    await vi.advanceTimersByTimeAsync(0);
    expect(clearPin).toHaveBeenCalled();
    errors.mockRestore();
  });

  it("stops polling and empties the root on destroy", async () => {
    route();
    const view = mountShell(root, { reload });
    await vi.advanceTimersByTimeAsync(0);
    view.destroy();
    expect(root.children.length).toBe(0);
    api.mockClear();
    await vi.advanceTimersByTimeAsync(16000);
    expect(api).not.toHaveBeenCalled();
  });
});
