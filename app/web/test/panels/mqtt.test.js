import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { mqttPanel } from "../../src/panels/mqtt.js";

let ctx;
let panel;
const $ = (sel) => panel.root.querySelector(sel);
const buttons = () => [...panel.root.querySelectorAll("button")];
const byText = (t) => buttons().find((b) => b.textContent === t);

beforeEach(() => {
  vi.useFakeTimers();
  api.mockReset();
  flash.mockReset();
  ctx = { refresh: vi.fn(async () => ({})) };
  panel = mqttPanel(ctx);
});

describe("mqtt panel", () => {
  it("fills the form and the status from the status payload", () => {
    panel.fill({ mqtt: { enabled: true, connected: true, host: "10.0.0.2", port: 1884, user: "u", has_pass: true, discovery: false, prefix: "ha" } });
    expect($("#mqttEnabled").checked).toBe(true);
    expect($("#mqttHost").value).toBe("10.0.0.2");
    expect($("#mqttPort").value).toBe("1884");
    expect($("#mqttUser").value).toBe("u");
    expect($("#mqttPass").placeholder).toContain("unchanged");
    expect($("#mqttDiscovery").checked).toBe(false);
    expect($("#mqttPrefix").value).toBe("ha");
    expect($("#mqttStatus").textContent).toBe("Connected");
    expect($("#mqttStatus").className).toBe("chip on");
  });

  it("uses defaults for a missing mqtt section", () => {
    panel.fill({});
    expect($("#mqttHost").value).toBe("");
    expect($("#mqttPort").value).toBe("1883");
    expect($("#mqttPass").placeholder).toBe("optional");
    expect($("#mqttDiscovery").checked).toBe(true);
    expect($("#mqttPrefix").value).toBe("homeassistant");
    expect($("#mqttStatus").textContent).toBe("Disabled");
    expect($("#mqttStatus").className).toBe("chip");
  });

  it("reports offline states with or without an error", () => {
    panel.fillStatus({ mqtt: { enabled: true, connected: false, error: "refused" } });
    expect($("#mqttStatus").textContent).toBe("refused");
    expect($("#mqttHint").textContent).toContain("Last error: refused");
    panel.fillStatus({ mqtt: { enabled: true, connected: false } });
    expect($("#mqttStatus").textContent).toBe("Offline");
    expect($("#mqttStatus").className).toBe("chip off");
    expect($("#mqttHint").textContent).not.toContain("Last error");
    panel.fillStatus({});
    expect($("#mqttStatus").textContent).toBe("Disabled");
  });

  it("saves the settings, keeping the password when the field is empty", async () => {
    api.mockResolvedValue({});
    $("#mqttEnabled").checked = true;
    $("#mqttHost").value = "broker";
    $("#mqttPort").value = "1883";
    $("#mqttUser").value = "me";
    $("#mqttPrefix").value = "";
    byText("Save").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/mqtt", {
      enabled: "true", host: "broker", port: "1883", user: "me", discovery: "true", prefix: "homeassistant", keep_pass: "true",
    });
    expect(flash).toHaveBeenCalledWith("MQTT saved");
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("sends a new password and a disabled flag when asked", async () => {
    api.mockResolvedValue({});
    $("#mqttEnabled").checked = false;
    $("#mqttDiscovery").checked = false;
    $("#mqttPass").value = "secret";
    byText("Save").click();
    await flush();
    const body = api.mock.calls[0][2];
    expect(body.pass).toBe("secret");
    expect(body.enabled).toBe("false");
    expect(body.discovery).toBe("false");
    expect(body.keep_pass).toBeUndefined();
  });

  it("shows the error when saving fails", async () => {
    api.mockRejectedValue(new Error("refused"));
    byText("Save").click();
    await flush();
    expect($(".toast").textContent).toBe("refused");
    expect(byText("Save").disabled).toBe(false);
  });

  it("asks for a reconnection and refreshes later", async () => {
    api.mockResolvedValue({});
    byText("Reconnect").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/mqtt/restart", {});
    expect(ctx.refresh).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1300);
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("ignores a failing refresh after a reconnection", async () => {
    api.mockResolvedValue({});
    ctx.refresh.mockRejectedValue(new Error("offline"));
    byText("Reconnect").click();
    await flush();
    await vi.advanceTimersByTimeAsync(1300);
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("shows the error when the reconnection fails", async () => {
    api.mockRejectedValue(new Error("non"));
    byText("Reconnect").click();
    await flush();
    expect($(".toast").textContent).toBe("non");
  });
});
