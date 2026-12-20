import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { homePanel } from "../../src/panels/home.js";

let ctx;
let panel;
const $ = (sel) => panel.root.querySelector(sel);
const $$ = (sel) => [...panel.root.querySelectorAll(sel)];
const CATALOG = [
  { pkg: "com.netflix.ninja", label: "Netflix" },
  { pkg: "com.arte", label: "Arte" },
  { pkg: "com.dazn", label: "DAZN" },
  { pkg: "com.kodi", label: "Kodi" },
  { pkg: "com.plex", label: "Plex" },
];

function change(node, value) {
  node.value = value;
  node.dispatchEvent(new Event("change"));
}

async function fill(status) {
  api.mockImplementation(async (m, path) => (path === "/api/apps" ? { apps: CATALOG } : {}));
  panel.fill(status);
  await flush();
}

const chips = () => $$(".dock-chip-label").map((n) => n.textContent);
const saveButton = () => $(".btn.primary.block");

beforeEach(() => {
  api.mockReset();
  flash.mockReset();
  ctx = { refresh: vi.fn(async () => ({})) };
  panel = homePanel(ctx);
});

describe("home panel", () => {
  it("fills the fields from the status, in automatic mode", async () => {
    await fill({ title_mode: "custom", title: "Kitchen", layout: 6, interval: 30, dock: "auto" });
    expect($("#titleMode").value).toBe("custom");
    expect($("#titleText").value).toBe("Kitchen");
    expect($("#layout").value).toBe("6");
    expect($("#interval").value).toBe("30");
    expect($("#dockMode").value).toBe("auto");
    expect($(".dock-editor").hidden).toBe(true);
    expect($(".dock-hint").textContent).toContain("picks apps");
  });

  it("uses defaults for an empty status", async () => {
    await fill({});
    expect($("#titleMode").value).toBe("device");
    expect($("#titleText").value).toBe("");
    expect($("#layout").value).toBe("4");
    expect($("#interval").value).toBe("60");
    expect($("#dockMode").value).toBe("auto");
  });

  it("treats dock_auto and an empty dock as automatic", async () => {
    await fill({ dock: "com.arte", dock_auto: true });
    expect($("#dockMode").value).toBe("auto");
    await fill({ dock: "com.arte", dock_auto: "true" });
    expect($("#dockMode").value).toBe("auto");
    await fill({ dock: " AUTO " });
    expect($("#dockMode").value).toBe("auto");
    await fill({ dock: "com.arte", dock_auto: false });
    expect($("#dockMode").value).toBe("custom");
  });

  it("shows a custom dock without duplicates, trimmed to the layout", async () => {
    await fill({ layout: 4, dock: "com.netflix.ninja, com.arte;com.netflix.ninja com.dazn,com.kodi,com.plex" });
    expect($("#dockMode").value).toBe("custom");
    expect($(".dock-editor").hidden).toBe(false);
    expect(chips()).toEqual(["Netflix", "Arte", "DAZN", "Kodi"]);
    expect($(".dock-hint").textContent).toBe("4 / 4 slots");
    expect($("#dockAdd").disabled).toBe(true);
  });

  it("falls back to the package name when the catalog cannot be read", async () => {
    api.mockRejectedValue(new Error("x"));
    panel.fill({ dock: "com.unknown" });
    await flush();
    expect(chips()).toEqual(["com.unknown"]);
    expect($("#dockAdd").disabled).toBe(true);
  });

  it("tolerates a catalog without the apps list", async () => {
    api.mockResolvedValue({});
    panel.fill({ dock: "com.arte" });
    await flush();
    expect(chips()).toEqual(["com.arte"]);
  });

  it("switches between automatic and custom dock", async () => {
    await fill({});
    change($("#dockMode"), "custom");
    expect($(".dock-editor").hidden).toBe(false);
    expect($(".empty-note").textContent).toContain("No apps");
    expect($(".dock-hint").textContent).toBe("0 / 4 slots");
    change($("#dockMode"), "auto");
    expect($(".dock-editor").hidden).toBe(true);
  });

  it("adds apps from the list, rejecting duplicates and overflow", async () => {
    await fill({ layout: 4, dock: "com.arte" });
    const add = $("#dockAdd");
    expect([...add.options].map((o) => o.value)).not.toContain("com.arte");
    change(add, "");
    change(add, "com.dazn");
    expect(chips()).toEqual(["Arte", "DAZN"]);
    // already in the dock: only possible by forcing the value
    add.append(Object.assign(document.createElement("option"), { value: "com.dazn", text: "dup" }));
    change(add, "com.dazn");
    expect(chips()).toEqual(["Arte", "DAZN"]);
    change(add, "com.kodi");
    change(add, "com.plex");
    expect(chips()).toEqual(["Arte", "DAZN", "Kodi", "Plex"]);
    add.append(Object.assign(document.createElement("option"), { value: "com.netflix.ninja", text: "n" }));
    change(add, "com.netflix.ninja");
    expect($(".toast").textContent).toBe("Maximum 4 apps for this layout.");
    expect(chips().length).toBe(4);
  });

  it("removes and reorders the chips", async () => {
    await fill({ layout: 4, dock: "com.netflix.ninja,com.arte,com.dazn" });
    const moves = () => $$(".dock-chip-actions");
    moves()[1].children[0].click();                              // move the second one up
    expect(chips()).toEqual(["Arte", "Netflix", "DAZN"]);
    moves()[0].children[1].click();                              // move the first one down
    expect(chips()).toEqual(["Netflix", "Arte", "DAZN"]);
    expect(moves()[0].children[0].hidden).toBe(true);
    expect(moves()[2].children[1].hidden).toBe(true);
    moves()[1].children[2].click();                              // remove the second one
    expect(chips()).toEqual(["Netflix", "DAZN"]);
    expect($(".dock-hint").textContent).toBe("2 / 4 slots");
  });

  it("trims the dock when the layout shrinks and counts 6 and 8 slots", async () => {
    await fill({ layout: 8, dock: "com.netflix.ninja,com.arte,com.dazn,com.kodi,com.plex" });
    expect(chips().length).toBe(5);
    expect($(".dock-hint").textContent).toBe("5 / 8 slots");
    change($("#layout"), "6");
    expect($(".dock-hint").textContent).toBe("5 / 6 slots");
    change($("#layout"), "4");
    expect(chips().length).toBe(4);
    $("#layout").append(Object.assign(document.createElement("option"), { value: "x", text: "x" }));
    change($("#layout"), "x");
    expect($(".dock-hint").textContent).toBe("4 / 4 slots");
  });

  it("saves the settings with an automatic dock", async () => {
    await fill({ title_mode: "custom", title: "Kitchen", layout: 6, interval: 45, dock: "auto" });
    saveButton().click();
    await flush();
    expect(api).toHaveBeenLastCalledWith("POST", "/api/config", {
      title_mode: "custom", title: "Kitchen", layout: "6", dock: "auto", interval: "45",
    });
    expect(flash).toHaveBeenCalledWith("Settings applied");
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("saves a custom dock, or auto when it is empty", async () => {
    await fill({ layout: 4, dock: "com.arte,com.dazn" });
    saveButton().click();
    await flush();
    expect(api.mock.calls.at(-1)[2].dock).toBe("com.arte,com.dazn");
    await fill({});
    change($("#dockMode"), "custom");
    saveButton().click();
    await flush();
    expect(api.mock.calls.at(-1)[2].dock).toBe("auto");
  });

  it("keeps the success message when the refresh after saving fails", async () => {
    await fill({});
    ctx.refresh.mockRejectedValue(new Error("offline"));
    saveButton().click();
    await flush();
    expect($(".toast").textContent).toBe("Saved — the TV applies the changes.");
    expect($(".toast").className).toBe("toast ok");
  });

  it("loads the app catalog only for a custom dock", async () => {
    await fill({ dock: "auto" });
    expect(api).not.toHaveBeenCalledWith("GET", "/api/apps");
    change($("#dockMode"), "custom");
    await flush();
    expect(api).toHaveBeenCalledWith("GET", "/api/apps");
    api.mockClear();
    change($("#dockMode"), "auto");
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when saving fails", async () => {
    await fill({});
    api.mockRejectedValue(new Error("refused"));
    saveButton().click();
    await flush();
    expect($(".toast").textContent).toBe("refused");
    expect(saveButton().disabled).toBe(false);
  });
});
