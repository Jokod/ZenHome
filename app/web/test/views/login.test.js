import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "../helpers.js";

vi.mock("../../src/api.js", () => ({ api: vi.fn(), setPin: vi.fn() }));

import { api, setPin } from "../../src/api.js";
import { mountLogin } from "../../src/views/login.js";

let root;
let onSuccess;

function digit(d) {
  root.querySelector(`[data-digit="${d}"]`).click();
}

beforeEach(() => {
  vi.useFakeTimers();
  api.mockReset();
  setPin.mockReset();
  onSuccess = vi.fn();
  root = document.createElement("div");
  document.body.append(root);
});

afterEach(() => {
  vi.useRealTimers();
  root.remove();
});

describe("login", () => {
  it("shows the form and focuses the PIN field", () => {
    const view = mountLogin(root, { onSuccess });
    expect(root.querySelector("#login")).not.toBeNull();
    expect(document.activeElement.id).toBe("pin");
    view.destroy();
    expect(root.children.length).toBe(0);
  });

  it("fills the dots as digits are typed and lets you erase them", () => {
    mountLogin(root, { onSuccess });
    const dots = [...root.querySelectorAll(".pin-dots span")];
    digit("1");
    digit("2");
    expect(dots.map((d) => d.classList.contains("on"))).toEqual([true, true, false, false]);
    root.querySelector("[data-digit='clear']").click();
    expect(root.querySelector("#pin").value).toBe("1");
    const pin = root.querySelector("#pin");
    pin.value = "123";
    pin.dispatchEvent(new Event("input"));
    expect(dots.filter((d) => d.classList.contains("on")).length).toBe(3);
  });

  it("refuses a short PIN", async () => {
    mountLogin(root, { onSuccess });
    digit("1");
    root.querySelector("form").dispatchEvent(new Event("submit", { cancelable: true }));
    await flush();
    expect(root.querySelector(".toast").textContent).toBe("Enter a 4-digit PIN");
    expect(api).not.toHaveBeenCalled();
  });

  it("submits automatically on the fourth digit and ignores a fifth", async () => {
    api.mockResolvedValue({});
    mountLogin(root, { onSuccess });
    for (const d of ["1", "2", "3", "4"]) digit(d);
    await flush();
    expect(setPin).toHaveBeenCalledWith("1234");
    expect(api).toHaveBeenCalledWith("GET", "/api/status");
    expect(onSuccess).toHaveBeenCalled();
    digit("5");
    expect(root.querySelector("#pin").value).toBe("1234");
  });

  it("submits from the Enter button", async () => {
    api.mockResolvedValue({});
    mountLogin(root, { onSuccess });
    const pin = root.querySelector("#pin");
    pin.value = "4321";
    root.querySelector(".login-submit").click();
    await flush();
    expect(onSuccess).toHaveBeenCalled();
  });

  it("clears the field and shakes on a wrong PIN, with a default message", async () => {
    api.mockRejectedValueOnce(new Error("Wrong PIN !")).mockRejectedValueOnce(new Error(""));
    mountLogin(root, { onSuccess });
    for (const d of ["1", "2", "3", "4"]) digit(d);
    await flush();
    expect(root.querySelector(".toast").textContent).toBe("Wrong PIN !");
    expect(root.querySelector("#pin").value).toBe("");
    expect(root.querySelector("#login").classList.contains("shake")).toBe(true);
    vi.advanceTimersByTime(500);
    expect(root.querySelector("#login").classList.contains("shake")).toBe(false);
    for (const d of ["1", "2", "3", "4"]) digit(d);
    await flush();
    expect(root.querySelector(".toast").textContent).toBe("Incorrect PIN");
    expect(onSuccess).not.toHaveBeenCalled();
    expect(setPin).toHaveBeenLastCalledWith("");
  });
});
