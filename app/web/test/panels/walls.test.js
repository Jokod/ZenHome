import { beforeEach, describe, expect, it, vi } from "vitest";
import { file, flush, setFiles } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn() }));
vi.mock("../../src/ui/toast.js", () => ({ flash: vi.fn() }));

import { api } from "../../src/api.js";
import { flash } from "../../src/ui/toast.js";
import { wallsPanel } from "../../src/panels/walls.js";

let ctx;
let panel;
const $ = (sel) => panel.root.querySelector(sel);
const byText = (t) => [...panel.root.querySelectorAll("button")].find((b) => b.textContent === t);

beforeEach(() => {
  api.mockReset();
  flash.mockReset();
  vi.stubGlobal("confirm", vi.fn(() => true));
  ctx = { refresh: vi.fn(async () => ({})) };
  panel = wallsPanel(ctx);
});

describe("walls panel", () => {
  it("shows a note when there is no custom photo", () => {
    panel.render([]);
    expect($(".empty-note")).not.toBeNull();
    panel.render(undefined);
    expect($(".empty-note")).not.toBeNull();
  });

  it("lists the photos and removes one", async () => {
    api.mockResolvedValue({});
    panel.render(["a b.jpg", "c.png"]);
    expect(panel.root.querySelectorAll(".wall-card").length).toBe(2);
    expect($(".wall-card img").getAttribute("src")).toBe("/api/walls/a%20b.jpg");
    byText("Remove").click();
    await flush();
    expect(api).toHaveBeenCalledWith("DELETE", "/api/walls?name=a%20b.jpg");
    expect(flash).toHaveBeenCalledWith("Photo removed");
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("shows the error when a removal fails", async () => {
    api.mockRejectedValue(new Error("introuvable"));
    panel.render(["a.jpg"]);
    byText("Remove").click();
    await flush();
    expect($(".toast").textContent).toBe("introuvable");
  });

  it("uploads the chosen files one by one with progress", async () => {
    api.mockResolvedValue({});
    const input = $("#wallFiles");
    setFiles(input, [file("one.jpg"), file("two photo.png")]);
    input.dispatchEvent(new Event("change"));
    await flush(30);
    expect(api).toHaveBeenCalledTimes(2);
    expect(api.mock.calls[1][1]).toBe("/api/walls?name=two%20photo.png");
    expect(api.mock.calls[1][3]).toBe(true);
    expect(flash).toHaveBeenCalledWith("2 photo(s) imported");
    expect($(".drop-progress").hidden).toBe(true);
    expect(ctx.refresh).toHaveBeenCalled();
  });

  it("ignores an empty selection and the Import button without files", async () => {
    const input = $("#wallFiles");
    setFiles(input, []);
    input.dispatchEvent(new Event("change"));
    byText("Import").click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("ignores a second upload while one is running and keeps the button busy", async () => {
    let finish;
    api.mockImplementation(() => new Promise((resolve) => { finish = resolve; }));
    setFiles($("#wallFiles"), [file("x.jpg")]);
    byText("Import").click();
    await flush(10);
    expect(byText("Import").disabled).toBe(true);
    byText("Import").click();
    await flush(10);
    expect(api).toHaveBeenCalledTimes(1);
    finish({});
    await flush(30);
    expect(byText("Import").disabled).toBe(false);
  });

  it("uploads from the Import button", async () => {
    api.mockResolvedValue({});
    setFiles($("#wallFiles"), [file("x.jpg")]);
    byText("Import").click();
    await flush(30);
    expect(api).toHaveBeenCalledTimes(1);
  });

  it("shows the error when an upload fails", async () => {
    api.mockRejectedValue(new Error("too big"));
    setFiles($("#wallFiles"), [file("x.jpg")]);
    byText("Import").click();
    await flush(30);
    expect($(".toast").textContent).toBe("too big");
    expect($(".drop-progress").hidden).toBe(true);
  });

  it("highlights the drop zone while dragging and uploads dropped files", async () => {
    api.mockResolvedValue({});
    const drop = $("#drop");
    drop.dispatchEvent(new Event("dragenter", { cancelable: true }));
    expect(drop.classList.contains("over")).toBe(true);
    drop.dispatchEvent(new Event("dragleave", { cancelable: true }));
    expect(drop.classList.contains("over")).toBe(false);
    drop.dispatchEvent(new Event("dragover", { cancelable: true }));
    const ev = new Event("drop", { cancelable: true });
    ev.dataTransfer = { files: [file("d.jpg")] };
    drop.dispatchEvent(ev);
    await flush(30);
    expect(api).toHaveBeenCalledTimes(1);
    const empty = new Event("drop", { cancelable: true });
    empty.dataTransfer = { files: [] };
    drop.dispatchEvent(empty);
    drop.dispatchEvent(new Event("drop", { cancelable: true }));
    await flush();
    expect(api).toHaveBeenCalledTimes(1);
  });

  it("goes back to the original photos after a confirmation", async () => {
    api.mockResolvedValue({});
    byText("Original").click();
    await flush();
    expect(api).toHaveBeenCalledWith("POST", "/api/walls/clear", {});
    expect(flash).toHaveBeenCalledWith("Original wallpapers");
    confirm.mockReturnValue(false);
    api.mockClear();
    byText("Original").click();
    await flush();
    expect(api).not.toHaveBeenCalled();
  });

  it("shows the error when the reset fails", async () => {
    api.mockRejectedValue(new Error("failed"));
    byText("Original").click();
    await flush();
    expect($(".toast").textContent).toBe("failed");
    expect(byText("Original").disabled).toBe(false);
  });
});
