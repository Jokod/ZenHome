import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

let mod;

async function load() {
  vi.resetModules();
  mod = await import("../src/api.js");
}

beforeEach(async () => {
  sessionStorage.clear();
  await load();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function stubFetch(status, payload, { badJson = false } = {}) {
  const fn = vi.fn(async () => ({
    ok: status >= 200 && status < 300,
    status,
    json: async () => {
      if (badJson) throw new Error("not json");
      return payload;
    },
  }));
  vi.stubGlobal("fetch", fn);
  return fn;
}

describe("pin", () => {
  it("is read from the session at load time", async () => {
    sessionStorage.setItem("zen_pin", "4321");
    await load();
    expect(mod.getPin()).toBe("4321");
  });

  it("is trimmed, stored, cleared on empty values and on clearPin", () => {
    mod.setPin(" 1234 ");
    expect(mod.getPin()).toBe("1234");
    expect(sessionStorage.getItem("zen_pin")).toBe("1234");
    mod.setPin("");
    expect(mod.getPin()).toBe("");
    expect(sessionStorage.getItem("zen_pin")).toBeNull();
    mod.setPin(undefined);
    expect(mod.getPin()).toBe("");
    mod.setPin("9999");
    mod.clearPin();
    expect(mod.getPin()).toBe("");
    expect(sessionStorage.getItem("zen_pin")).toBeNull();
  });
});

describe("api", () => {
  it("sends the pin and no body on a plain GET", async () => {
    mod.setPin("1111");
    const f = stubFetch(200, { ok: true });
    await expect(mod.api("GET", "/api/status")).resolves.toEqual({ ok: true });
    const [path, opts] = f.mock.calls[0];
    expect(path).toBe("/api/status");
    expect(opts.headers["X-Zen-Pin"]).toBe("1111");
    expect(opts.body).toBeUndefined();
    expect(opts.credentials).toBe("same-origin");
  });

  it("serialises objects and passes strings through", async () => {
    const f = stubFetch(200, {});
    await mod.api("POST", "/a", { x: 1 });
    expect(f.mock.calls[0][1].body).toBe('{"x":1}');
    expect(f.mock.calls[0][1].headers["Content-Type"]).toBe("application/json");
    await mod.api("POST", "/a", "raw-text");
    expect(f.mock.calls[1][1].body).toBe("raw-text");
  });

  it("sends a raw body as octet-stream", async () => {
    const f = stubFetch(200, {});
    await mod.api("POST", "/b", "bytes", true);
    expect(f.mock.calls[0][1].body).toBe("bytes");
    expect(f.mock.calls[0][1].headers["Content-Type"]).toBe("application/octet-stream");
  });

  it("throws the server error, or the HTTP status when there is none", async () => {
    stubFetch(403, { error: "PIN invalide" });
    await expect(mod.api("GET", "/x")).rejects.toThrow("PIN invalide");
    stubFetch(500, {});
    await expect(mod.api("GET", "/x")).rejects.toThrow("HTTP 500");
    stubFetch(502, null);
    await expect(mod.api("GET", "/x")).rejects.toThrow("HTTP 502");
  });

  it("tolerates a response that is not JSON", async () => {
    stubFetch(200, null, { badJson: true });
    await expect(mod.api("GET", "/x")).resolves.toEqual({});
    stubFetch(500, null, { badJson: true });
    await expect(mod.api("GET", "/x")).rejects.toThrow("HTTP 500");
  });
});

class FakeXhr {
  static last;
  constructor() {
    this.headers = {};
    this.upload = {};
    FakeXhr.last = this;
  }
  open(method, path) {
    this.method = method;
    this.path = path;
  }
  setRequestHeader(k, v) {
    this.headers[k] = v;
  }
  send(body) {
    this.body = body;
  }
}

describe("uploadWithProgress", () => {
  beforeEach(() => vi.stubGlobal("XMLHttpRequest", FakeXhr));

  it("posts the file with the pin and reports capped progress", async () => {
    mod.setPin("2222");
    const seen = [];
    const p = mod.uploadWithProgress("/api/apk", "FILE", (n) => seen.push(n));
    const x = FakeXhr.last;
    expect(x.method).toBe("POST");
    expect(x.headers["X-Zen-Pin"]).toBe("2222");
    expect(x.headers["Content-Type"]).toBe("application/octet-stream");
    expect(x.withCredentials).toBe(true);
    expect(x.timeout).toBe(600000);
    expect(x.body).toBe("FILE");
    x.upload.onprogress({ lengthComputable: false, loaded: 1, total: 2 });
    x.upload.onprogress({ lengthComputable: true, loaded: 50, total: 100 });
    x.upload.onprogress({ lengthComputable: true, loaded: 300, total: 100 });
    expect(seen).toEqual([50, 100]);
    x.status = 200;
    x.responseText = '{"ok":true}';
    x.onload();
    await expect(p).resolves.toEqual({ ok: true });
  });

  it("works without a progress callback", async () => {
    const p = mod.uploadWithProgress("/api/apk", "F");
    const x = FakeXhr.last;
    x.upload.onprogress({ lengthComputable: true, loaded: 1, total: 2 });
    x.status = 204;
    x.responseText = "";
    x.onload();
    await expect(p).resolves.toEqual({});
  });

  it("rejects with the server error, the status, or on bad JSON", async () => {
    let p = mod.uploadWithProgress("/a", "F");
    FakeXhr.last.status = 400;
    FakeXhr.last.responseText = '{"error":"trop gros"}';
    FakeXhr.last.onload();
    await expect(p).rejects.toThrow("trop gros");

    p = mod.uploadWithProgress("/a", "F");
    FakeXhr.last.status = 500;
    FakeXhr.last.responseText = "{}";
    FakeXhr.last.onload();
    await expect(p).rejects.toThrow("HTTP 500");

    p = mod.uploadWithProgress("/a", "F");
    FakeXhr.last.status = 502;
    FakeXhr.last.responseText = "<html>";
    FakeXhr.last.onload();
    await expect(p).rejects.toThrow("HTTP 502");
  });

  it("rejects on network error and timeout", async () => {
    let p = mod.uploadWithProgress("/a", "F");
    FakeXhr.last.onerror();
    await expect(p).rejects.toThrow("Network unavailable");
    p = mod.uploadWithProgress("/a", "F");
    FakeXhr.last.ontimeout();
    await expect(p).rejects.toThrow("Request timed out");
  });
});
