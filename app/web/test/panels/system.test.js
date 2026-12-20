import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn(), setPin: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api, setPin } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { systemPanel } from "../../src/panels/system.js";

let ctx;
let panel;
const $ = (sel) => panel.root.querySelector(sel);
const $$ = (sel) => [...panel.root.querySelectorAll(sel)];
const btn = (text) => $$("button").find((b) => b.textContent.includes(text));

const SNAPS = [
  { id: "factory", label: "", locked: true, at: 0 },
  { id: "s1", label: "Avant", locked: false, at: 1700000000000 },
  { id: "s2", locked: false, at: "x" },
];

beforeEach(() => {
  api.mockReset();
  setPin.mockReset();
  flash.mockReset();
  vi.stubGlobal("confirm", vi.fn(() => true));
  ctx = { refresh: vi.fn(async () => ({})) };
  panel = systemPanel(ctx);
});

describe("system panel", () => {
  it("shows the version, the address and the snapshots", () => {
    panel.fill({ version: "2.7 (18)", url: "http://tv:8080", snapshots: SNAPS });
    expect($("#appVersion").textContent).toBe("2.7 (18)");
    expect($("#sysUrl").textContent).toBe("http://tv:8080");
    expect($$(".snap-item").length).toBe(3);
    expect($$(".snap-lock").length).toBe(1);
    expect($$(".snap-date")[0].textContent).toBe("—");
    expect($$(".snap-date")[1].textContent).toMatch(/2023/);
    expect($$(".snap-meta strong")[0].textContent).toBe("factory");
    expect($$(".snap-meta strong")[2].textContent).toBe("s2");
  });

  it("uses placeholders when the status has nothing", () => {
    panel.fill({});
    expect($("#appVersion").textContent).toBe("—");
    expect($("#sysUrl").textContent).toBe("");
    expect($(".empty-note")).not.toBeNull();
  });

  it("saves a snapshot with or without a name", async () => {
    api.mockResolvedValue({ snapshots: [SNAPS[1]] });
    const label = $("input");
    label.value = "  Mon point ";
    btn("Save").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/snapshot", { label: "Mon point" });
    expect(label.value).toBe("");
    expect(flash).toHaveBeenCalledWith("Snapshot saved");
    expect($$(".snap-item").length).toBe(1);
    api.mockClear();
    btn("Save").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/snapshot", {});
  });

  it("shows the error when saving fails", async () => {
    api.mockRejectedValue(new Error("plein"));
    btn("Save").click();
    await flush();
    expect($(".toast").textContent).toBe("plein");
  });

  it("restores a snapshot after a confirmation", async () => {
    api.mockResolvedValue({});
    panel.fill({ snapshots: SNAPS });
    $$(".snap-actions .btn.primary")[1].click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/restore", { which: "s1" });
    expect(flash).toHaveBeenCalledWith("Restored");
    api.mockClear();
    confirm.mockReturnValue(false);
    $$(".snap-actions .btn.primary")[0].click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when a restore fails", async () => {
    api.mockRejectedValue(new Error("absent"));
    panel.fill({ snapshots: SNAPS });
    $$(".snap-actions .btn.primary")[2].click();
    await flush();
    expect($(".toast").textContent).toBe("absent");
  });

  it("deletes an unlocked snapshot after a confirmation", async () => {
    api.mockResolvedValue({ snapshots: [] });
    panel.fill({ snapshots: SNAPS });
    $$(".danger-text")[0].click();
    await flush();
    expect(api).toHaveBeenCalledWith("DELETE", "/api/snapshot?which=s1");
    expect(flash).toHaveBeenCalledWith("Deleted");
    expect($(".empty-note")).not.toBeNull();
    panel.fill({ snapshots: SNAPS });
    api.mockClear();
    confirm.mockReturnValue(false);
    $$(".danger-text")[0].click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when a deletion fails", async () => {
    api.mockRejectedValue(new Error("locked"));
    panel.fill({ snapshots: SNAPS });
    $$(".danger-text")[1].click();
    await flush();
    expect($(".toast").textContent).toBe("locked");
  });

  it("resets the settings and the photos after a confirmation", async () => {
    api.mockResolvedValue({});
    btn("Reset").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/restore", { which: "defaults", clear_walls: "true" });
    expect(flash).toHaveBeenCalledWith("Reset");
    api.mockClear();
    confirm.mockReturnValue(false);
    btn("Reset").click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when the reset fails", async () => {
    api.mockRejectedValue(new Error("non"));
    btn("Reset").click();
    await flush();
    expect($(".toast").textContent).toBe("non");
    expect(btn("Reset").disabled).toBe(false);
  });

  it("generates a new PIN and keeps it for the session", async () => {
    api.mockResolvedValue({ pin: "4321" });
    btn("New PIN").click();
    await flush();
    expect(setPin).toHaveBeenCalledWith("4321");
    expect($(".toast").textContent).toContain("4321");
    expect(flash).toHaveBeenCalledWith("PIN regenerated");
  });
});
