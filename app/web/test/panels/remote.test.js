import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { remotePanel } from "../../src/panels/remote.js";

let panel;
const $ = (sel) => panel.root.querySelector(sel);
const key = (k) => panel.root.querySelector(`[data-key="${k}"]`);
const btn = (text) => [...panel.root.querySelectorAll("button")].find((b) => b.textContent.includes(text));

beforeEach(() => {
  vi.useFakeTimers();
  api.mockReset();
  flash.mockReset();
  panel = remotePanel();
});

afterEach(() => {
  vi.useRealTimers();
  delete navigator.vibrate;
});

describe("remote keys", () => {
  it("sends a key press and clears any previous error", async () => {
    api.mockResolvedValue({});
    key("home").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/key", { key: "home" });
    expect(key("home").classList.contains("pulse")).toBe(true);
    vi.advanceTimersByTime(200);
    expect(key("home").classList.contains("pulse")).toBe(false);
  });

  it("vibrates the phone when it can, longer for power", async () => {
    navigator.vibrate = vi.fn();
    api.mockResolvedValue({});
    key("power").click();
    key("ok").click();
    await flush();
    expect(navigator.vibrate).toHaveBeenNthCalledWith(1, 30);
    expect(navigator.vibrate).toHaveBeenNthCalledWith(2, 12);
  });

  it("shows the error when a key fails", async () => {
    api.mockRejectedValue(new Error("refused"));
    key("up").click();
    await flush();
    expect($(".sheet > .toast").textContent).toBe("refused");
  });

  it("opens the HDMI inputs and the settings, or shows the error", async () => {
    api.mockResolvedValue({});
    btn("HDMI").click();
    btn("Settings").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/inputs", {});
    expect(api).toHaveBeenCalledWith("POST", "/api/settings", {});
    vi.advanceTimersByTime(200);
    api.mockRejectedValue(new Error("no input"));
    btn("HDMI").click();
    await flush();
    expect($(".sheet > .toast").textContent).toBe("no input");
  });
});

describe("remote keyboard", () => {
  const textarea = () => $("#kbdText");
  const status = () => $(".kbd-status");

  it("explains when the keyboard service is off", async () => {
    api.mockResolvedValue({ enabled: false });
    panel.load();
    await flush();
    expect(status().textContent).toContain("Keyboard disabled");
  });

  it("explains when no field is active", async () => {
    api.mockResolvedValue({ enabled: true, field: false });
    panel.load();
    await flush();
    expect(status().textContent).toContain("No active text field");
  });

  it("tells a normal field from a password field", async () => {
    api.mockResolvedValue({ enabled: true, field: true, password: false });
    panel.load();
    await flush();
    expect(status().textContent).toBe("Text field active.");
    expect(status().classList.contains("on")).toBe(true);
    api.mockResolvedValue({ enabled: true, field: true, password: true });
    panel.load();
    await flush();
    expect(status().textContent).toBe("Password field active.");
  });

  it("shows the error when the state cannot be read", async () => {
    api.mockRejectedValue(new Error("hors ligne"));
    panel.load();
    await flush();
    expect(status().textContent).toBe("hors ligne");
  });

  it("replaces or appends the text and confirms", async () => {
    api.mockResolvedValue({});
    textarea().value = "bonjour";
    btn("Replace").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/text", { text: "bonjour", append: false, enter: false });
    expect(textarea().value).toBe("bonjour");
    expect(flash).toHaveBeenCalledWith("Text sent to the TV");
    btn("Append").click();
    await flush();
    expect(api).toHaveBeenLastCalledWith("POST", "/api/text", { text: "bonjour", append: true, enter: false });
    expect(textarea().value).toBe("");
  });

  it("sends with Enter and reports when Enter is impossible", async () => {
    api.mockResolvedValue({ enter: true });
    textarea().value = "x";
    btn("Send + Enter").click();
    await flush();
    expect(api).toHaveBeenLastCalledWith("POST", "/api/text", { text: "x", append: false, enter: true });
    expect(flash).toHaveBeenCalled();
    flash.mockClear();
    api.mockResolvedValue({ enter: false });
    btn("Send + Enter").click();
    await flush();
    expect($("kbd-card, .kbd-card .toast").textContent).toContain("Automatic Enter is not possible");
    expect(flash).not.toHaveBeenCalled();
  });

  it("shows the error and refreshes the state when sending fails", async () => {
    api.mockRejectedValue(new Error("aucun champ"));
    btn("Replace").click();
    await flush();
    expect($(".kbd-card .toast").textContent).toBe("aucun champ");
    expect(api).toHaveBeenCalledWith("GET", "/api/text");
  });

  it("reads the field content into the text area unless it is a password", async () => {
    api.mockResolvedValue({ enabled: true, field: true, password: false, text: "contenu" });
    btn("Read field").click();
    await flush();
    expect(textarea().value).toBe("contenu");
    api.mockResolvedValue({ enabled: true, field: true, password: false });
    btn("Read field").click();
    await flush();
    expect(textarea().value).toBe("");
    textarea().value = "garde";
    api.mockResolvedValue({ enabled: true, field: true, password: true, text: "secret" });
    btn("Read field").click();
    await flush();
    expect(textarea().value).toBe("garde");
    api.mockResolvedValue({ enabled: false });
    btn("Read field").click();
    await flush();
    expect(textarea().value).toBe("garde");
  });

  it("clears the field", async () => {
    api.mockResolvedValue({});
    textarea().value = "to erase";
    btn("Clear field").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/text", { text: "", append: false, enter: false });
  });

  it("opens the accessibility settings, or shows the error", async () => {
    api.mockResolvedValue({});
    btn("Open accessibility").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/a11y", {});
    api.mockRejectedValue(new Error("indisponible"));
    btn("Open accessibility").click();
    await flush();
    expect($(".kbd-card .toast").textContent).toBe("indisponible");
  });
});
