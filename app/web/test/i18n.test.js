import { afterEach, describe, expect, it, vi } from "vitest";

async function load(language) {
  vi.resetModules();
  vi.spyOn(navigator, "language", "get").mockReturnValue(language);
  return import("../src/i18n.js");
}

afterEach(() => {
  vi.restoreAllMocks();
  document.documentElement.removeAttribute("lang");
});

describe("language detection", () => {
  it("defaults to English", async () => {
    const { t, locale } = await load("en-US");
    expect(t("login.enter")).toBe("Enter");
    expect(locale).toBe("en-US");
    expect(document.documentElement.lang).toBe("en");
  });

  it("falls back to English for any other language", async () => {
    const { t } = await load("de-DE");
    expect(t("login.enter")).toBe("Enter");
    expect(document.documentElement.lang).toBe("en");
  });

  it("falls back to English when the browser reports no language", async () => {
    const { t } = await load("");
    expect(t("login.enter")).toBe("Enter");
  });

  it("switches to French for any fr locale", async () => {
    for (const language of ["fr", "fr-FR", "FR-ca"]) {
      const { t, locale } = await load(language);
      expect(t("login.enter")).toBe("Entrer");
      expect(locale).toBe("fr-FR");
      expect(document.documentElement.lang).toBe("fr");
    }
  });
});

describe("t", () => {
  it("fills every placeholder, repeated or not", async () => {
    const { t } = await load("en-US");
    expect(t("home.hintSlots", { count: 2, max: 4 })).toBe("2 / 4 slots");
    expect(t("apps.confirmInstall", { name: "a.apk" })).toContain("“a.apk”");
  });

  it("returns the key itself when it is unknown", async () => {
    const { t } = await load("en-US");
    expect(t("no.such.key")).toBe("no.such.key");
  });

  it("formats French messages", async () => {
    const { t } = await load("fr-FR");
    expect(t("home.hintSlots", { count: 1, max: 6 })).toBe("1 / 6 emplacements");
    expect(t("api.network")).toBe("Réseau indisponible");
  });
});

describe("dictionaries", () => {
  it("define exactly the same keys in English and French", async () => {
    const { dictionaries } = await load("en-US");
    expect(Object.keys(dictionaries.fr).sort()).toEqual(Object.keys(dictionaries.en).sort());
  });

  it("use the same placeholders in both languages", async () => {
    const { dictionaries } = await load("en-US");
    const names = (text) => [...text.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort();
    for (const key of Object.keys(dictionaries.en)) {
      expect(names(dictionaries.fr[key]), key).toEqual(names(dictionaries.en[key]));
    }
  });
});
