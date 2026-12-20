import { beforeEach, describe, expect, it, vi } from "vitest";
import { flush } from "./helpers.js";

const mocks = vi.hoisted(() => ({
  api: vi.fn(),
  getPin: vi.fn(),
  clearPin: vi.fn(),
  mountLogin: vi.fn(),
  mountShell: vi.fn(),
}));

vi.mock("../src/api.js", () => ({ api: mocks.api, getPin: mocks.getPin, clearPin: mocks.clearPin }));
vi.mock("../src/views/login.js", () => ({ mountLogin: mocks.mountLogin }));
vi.mock("../src/views/shell.js", () => ({ mountShell: mocks.mountShell }));

async function boot() {
  vi.resetModules();
  await import("../src/main.js");
  await flush();
}

beforeEach(() => {
  Object.values(mocks).forEach((m) => m.mockReset());
  document.body.innerHTML = '<div id="root"></div>';
});

describe("main", () => {
  it("opens the shell directly when the stored PIN still works", async () => {
    mocks.getPin.mockReturnValue("1234");
    mocks.api.mockResolvedValue({});
    await boot();
    expect(mocks.mountShell).toHaveBeenCalledWith(document.getElementById("root"));
    expect(mocks.mountLogin).not.toHaveBeenCalled();
  });

  it("falls back to the login when the stored PIN is refused", async () => {
    mocks.getPin.mockReturnValue("1234");
    mocks.api.mockRejectedValue(new Error("401"));
    await boot();
    expect(mocks.clearPin).toHaveBeenCalled();
    expect(mocks.mountLogin).toHaveBeenCalled();
  });

  it("shows the login without a PIN, then the shell once it succeeds", async () => {
    mocks.getPin.mockReturnValue("");
    await boot();
    expect(mocks.api).not.toHaveBeenCalled();
    const opts = mocks.mountLogin.mock.calls[0][1];
    opts.onSuccess();
    expect(mocks.mountShell).toHaveBeenCalledWith(document.getElementById("root"));
  });
});
