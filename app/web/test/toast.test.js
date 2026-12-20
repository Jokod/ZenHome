import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

let flash;

beforeEach(async () => {
  vi.useFakeTimers();
  vi.stubGlobal("requestAnimationFrame", (cb) => cb());
  document.body.innerHTML = "";
  vi.resetModules();
  ({ flash } = await import("../src/ui/toast.js"));
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("flash", () => {
  it("ignores an empty message", () => {
    flash("");
    expect(document.querySelector(".toast-host")).toBeNull();
  });

  it("shows a message, then fades it out and removes it", () => {
    flash("saved");
    const node = document.querySelector(".toast-float");
    expect(node.textContent).toBe("saved");
    expect(node.classList.contains("ok")).toBe(true);
    expect(node.classList.contains("show")).toBe(true);
    vi.advanceTimersByTime(2800);
    expect(node.classList.contains("show")).toBe(false);
    vi.advanceTimersByTime(280);
    expect(document.querySelector(".toast-float")).toBeNull();
  });

  it("marks errors, honours the delay and reuses the host", () => {
    flash("one");
    flash("oops", { err: true, ms: 100 });
    expect(document.querySelectorAll(".toast-host")).toHaveLength(1);
    const nodes = document.querySelectorAll(".toast-float");
    expect(nodes[1].classList.contains("err")).toBe(true);
    vi.advanceTimersByTime(100);
    expect(nodes[1].classList.contains("show")).toBe(false);
    expect(nodes[0].classList.contains("show")).toBe(true);
  });
});
