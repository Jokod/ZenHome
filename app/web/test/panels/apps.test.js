import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { file, flush, setFiles } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn(), uploadWithProgress: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api, uploadWithProgress } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { appsPanel } from "../../src/panels/apps.js";

let panel;
const $ = (sel) => panel.root.querySelector(sel);
const $$ = (sel) => [...panel.root.querySelectorAll(sel)];
const btn = (text) => $$("button").find((b) => b.textContent.includes(text));

const APPS = [
  { pkg: "com.netflix.ninja", label: "Netflix", ver: "9.1", play: true, protected: false },
  { pkg: "com.android.settings", label: "Settings", protected: true },
];

async function loaded() {
  api.mockResolvedValue({ apps: APPS });
  panel.load();
  await flush();
}

beforeEach(() => {
  vi.useFakeTimers();
  api.mockReset();
  uploadWithProgress.mockReset();
  flash.mockReset();
  vi.stubGlobal("confirm", vi.fn(() => true));
  panel = appsPanel();
});

afterEach(() => {
  vi.useRealTimers();
});

describe("apps panel", () => {
  it("lists the installed apps, with protected ones not removable", async () => {
    await loaded();
    expect($$(".app-row").length).toBe(2);
    expect($$(".del-btn").length).toBe(1);
    expect($$(".pkg")[0].textContent).toBe("com.netflix.ninja · v9.1");
    expect($$(".pkg")[1].textContent).toBe("com.android.settings");
    expect($$(".store-btn")[0].title).toContain("Check for updates");
    expect($$(".store-btn")[1].title).toBe("Open in the Play Store");
    expect($("#appList").children.length).toBe(2);
  });

  it("keeps the list empty when loading fails or returns nothing", async () => {
    api.mockRejectedValue(new Error("x"));
    panel.load();
    await flush();
    expect($$(".app-row").length).toBe(0);
    api.mockResolvedValue({});
    panel.load();
    await flush();
    expect($$(".app-row").length).toBe(0);
  });

  it("filters by label or package", async () => {
    await loaded();
    const filter = $("#appFilter");
    filter.value = "NETFLIX";
    filter.dispatchEvent(new Event("input"));
    expect($$(".app-row").length).toBe(1);
    filter.value = "zzz";
    filter.dispatchEvent(new Event("input"));
    expect($$(".app-row").length).toBe(0);
  });

  it("refreshes from the reload button", async () => {
    await loaded();
    api.mockClear();
    $(".search-bar .icon-btn").click();
    await flush();
    expect(api).toHaveBeenCalledWith("GET", "/api/apps");
  });

  it("launches an app on the TV", async () => {
    await loaded();
    $$(".app-item")[0].click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/launch", { pkg: "com.netflix.ninja" });
    expect(flash).toHaveBeenCalledWith("Opening · Netflix");
    vi.advanceTimersByTime(300);
    expect($$(".app-item")[0].classList.contains("pulse")).toBe(false);
  });

  it("shows the error when a launch fails", async () => {
    await loaded();
    api.mockRejectedValue(new Error("introuvable"));
    $$(".app-item")[0].click();
    await flush();
    expect($(".toast").textContent).toBe("introuvable");
  });

  it("opens the Play Store page of an app or the store itself", async () => {
    await loaded();
    api.mockResolvedValue({});
    $$(".store-btn")[0].click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/store", { pkg: "com.netflix.ninja" });
    expect(flash).toHaveBeenCalledWith("Play Store · Netflix");
    btn("Updates").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/store", {});
    expect(flash).toHaveBeenCalledWith("Play Store opened on the TV");
  });

  it("shows the error when the store cannot be opened", async () => {
    await loaded();
    api.mockRejectedValue(new Error("absent"));
    $$(".store-btn")[0].click();
    await flush();
    expect($(".toast").textContent).toBe("absent");
  });

  it("uninstalls an app after a confirmation and reloads the list later", async () => {
    await loaded();
    api.mockResolvedValue({ apps: APPS });
    $(".del-btn").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/uninstall", { pkg: "com.netflix.ninja" });
    expect(flash).toHaveBeenCalledWith("Uninstalling · Netflix");
    api.mockClear();
    vi.advanceTimersByTime(8100);
    expect(api).toHaveBeenCalledWith("GET", "/api/apps");
    confirm.mockReturnValue(false);
    api.mockClear();
    $(".del-btn").click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when an uninstall fails", async () => {
    await loaded();
    api.mockRejectedValue(new Error("protected"));
    $(".del-btn").click();
    await flush();
    expect($(".toast").textContent).toBe("protected");
  });

  describe("sending a package", () => {
    const send = async (f) => {
      setFiles($("#apkFile"), [f]);
      $("#apkFile").dispatchEvent(new Event("change"));
      await flush();
    };

    it("uploads an apk with progress and reloads the list", async () => {
      uploadWithProgress.mockImplementation(async (path, f, onProgress) => {
        onProgress(40);
        expect($(".drop-progress").textContent).toBe("40%");
        return { message: "OK TV" };
      });
      api.mockResolvedValue({ apps: [] });
      await send(file("app one.apk"));
      expect(uploadWithProgress.mock.calls[0][0]).toBe("/api/apk?name=app%20one.apk");
      expect($(".toast").textContent).toBe("OK TV");
      expect($(".drop-progress").hidden).toBe(true);
      expect(flash).toHaveBeenCalledWith("Package sent · confirm on the TV");
      api.mockClear();
      vi.advanceTimersByTime(2600);
      expect(api).toHaveBeenCalledWith("GET", "/api/apps");
    });

    it("uses a default message when the TV sends none", async () => {
      uploadWithProgress.mockResolvedValue({});
      await send(file("a.APKM"));
      expect($(".toast").textContent).toBe("Sent — confirm on the TV.");
    });

    it("gives unnamed files a default name", async () => {
      uploadWithProgress.mockResolvedValue({});
      await send(file(""));
      expect(uploadWithProgress.mock.calls[0][0]).toBe("/api/apk?name=app.apk");
    });

    it("refuses other file types", async () => {
      await send(file("photo.jpg"));
      expect($(".toast").textContent).toBe("Choose an .apk or .apkm file");
      expect(uploadWithProgress).not.toHaveBeenCalled();
    });

    it("refuses files over 300 MB", async () => {
      await send({ name: "big.apk", size: 301 * 1024 * 1024 });
      expect($(".toast").textContent).toContain("too large");
    });

    it("does nothing when the user declines the confirmation", async () => {
      confirm.mockReturnValue(false);
      await send(file("a.apk"));
      expect(uploadWithProgress).not.toHaveBeenCalled();
    });

    it("shows the error when the upload fails", async () => {
      uploadWithProgress.mockRejectedValue(new Error("network"));
      await send(file("a.apk"));
      expect($(".toast").textContent).toBe("network");
      expect($(".drop-progress").hidden).toBe(true);
    });

    it("ignores an empty selection and the Send button without a file", async () => {
      setFiles($("#apkFile"), []);
      $("#apkFile").dispatchEvent(new Event("change"));
      btn("Send").click();
      await flush();
      expect(uploadWithProgress).not.toHaveBeenCalled();
    });

    it("sends the selected file from the Send button", async () => {
      uploadWithProgress.mockResolvedValue({});
      setFiles($("#apkFile"), [file("b.apk")]);
      btn("Send").click();
      await flush();
      expect(uploadWithProgress).toHaveBeenCalled();
    });

    it("accepts a dropped file and highlights the zone while dragging", async () => {
      uploadWithProgress.mockResolvedValue({});
      const drop = $("#apkDrop");
      drop.dispatchEvent(new Event("dragover", { cancelable: true }));
      expect(drop.classList.contains("over")).toBe(true);
      drop.dispatchEvent(new Event("dragleave", { cancelable: true }));
      expect(drop.classList.contains("over")).toBe(false);
      const ev = new Event("drop", { cancelable: true });
      ev.dataTransfer = { files: [file("c.apk")] };
      drop.dispatchEvent(ev);
      await flush();
      expect(uploadWithProgress).toHaveBeenCalledTimes(1);
      const none = new Event("drop", { cancelable: true });
      none.dataTransfer = { files: [] };
      drop.dispatchEvent(none);
      drop.dispatchEvent(new Event("drop", { cancelable: true }));
      await flush();
      expect(uploadWithProgress).toHaveBeenCalledTimes(1);
    });
  });
});
