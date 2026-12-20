import { beforeEach, describe, expect, it, vi } from "vitest";
import { $, $$, bindDropzone, el, field, icon, setBusy, toast } from "../src/ui/dom.js";

beforeEach(() => {
  document.body.innerHTML = "";
});

describe("selectors", () => {
  it("finds one or many nodes, in document or in a root", () => {
    document.body.innerHTML = '<div id="a"><p class="x"></p><p class="x"></p></div><p class="x"></p>';
    expect($$(".x")).toHaveLength(3);
    expect($$(".x", $("#a"))).toHaveLength(2);
    expect($("#a").id).toBe("a");
  });
});

describe("el", () => {
  it("builds a node with every kind of property", () => {
    const onclick = vi.fn();
    const node = el(
      "button",
      {
        class: "btn",
        text: "Go",
        dataset: { id: "7" },
        onClick: onclick,
        hidden: true,
        required: true,
        title: "t",
        skipped: null,
        off: false,
      },
      "plain",
      7,
      null,
      false,
      [el("span"), "nested"],
    );
    expect(node.className).toBe("btn");
    expect(node.dataset.id).toBe("7");
    expect(node.hidden).toBe(true);
    expect(node.getAttribute("required")).toBe("");
    expect(node.getAttribute("title")).toBe("t");
    expect(node.hasAttribute("skipped")).toBe(false);
    expect(node.hasAttribute("off")).toBe(false);
    expect(node.textContent).toBe("Goplain7nested");
    node.click();
    expect(onclick).toHaveBeenCalledTimes(1);
  });

  it("treats a non-function on* value as a plain attribute", () => {
    const node = el("div", { onfoo: "bar" });
    expect(node.getAttribute("onfoo")).toBe("bar");
  });
});

describe("field", () => {
  it("wraps a control in a labelled row", () => {
    const input = el("input");
    const node = field("Name", input);
    expect(node.className).toBe("field");
    expect(node.textContent).toBe("Name");
    expect(node.querySelector("input")).toBe(input);
  });
});

describe("bindDropzone", () => {
  it("highlights while dragging and hands over dropped files only when there are some", () => {
    const zone = el("div");
    const onFiles = vi.fn();
    bindDropzone(zone, onFiles);
    zone.dispatchEvent(new Event("dragover", { cancelable: true }));
    expect(zone.classList.contains("over")).toBe(true);
    const drop = (files) => {
      const ev = new Event("drop", { cancelable: true });
      ev.dataTransfer = files && { files };
      zone.dispatchEvent(ev);
    };
    drop([]);
    drop(undefined);
    expect(onFiles).not.toHaveBeenCalled();
    expect(zone.classList.contains("over")).toBe(false);
    drop(["a.jpg"]);
    expect(onFiles).toHaveBeenCalledWith(["a.jpg"]);
  });
});

describe("toast", () => {
  it("ignores a missing target", () => {
    expect(() => toast(null, "x")).not.toThrow();
  });

  it("shows ok and error messages and hides on empty", () => {
    const t = el("div");
    toast(t, "hello");
    expect(t.hidden).toBe(false);
    expect(t.className).toBe("toast ok");
    toast(t, "bad", true);
    expect(t.className).toBe("toast err");
    toast(t, "");
    expect(t.hidden).toBe(true);
    expect(t.textContent).toBe("");
  });
});

describe("setBusy", () => {
  it("ignores a missing button and toggles state", () => {
    expect(() => setBusy(null, true)).not.toThrow();
    const b = el("button");
    setBusy(b, true);
    expect(b.disabled).toBe(true);
    expect(b.classList.contains("is-busy")).toBe(true);
    setBusy(b, false);
    expect(b.disabled).toBe(false);
    expect(b.classList.contains("is-busy")).toBe(false);
  });
});

describe("icon", () => {
  it("adds the extra class only when given", () => {
    expect(icon("house").className).toBe("fa-solid fa-house");
    expect(icon("house", "big").className).toBe("fa-solid fa-house big");
    expect(icon("house").getAttribute("aria-hidden")).toBe("true");
  });
});
