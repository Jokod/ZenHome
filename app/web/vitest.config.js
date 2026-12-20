import { defineConfig } from "vitest/config";

// 100% gate (lines, branches, functions, statements) over all panel code.
const SCOPE = ["src/**/*.js"];

export default defineConfig({
  test: {
    environment: "jsdom",
    include: ["test/**/*.test.js"],
    coverage: {
      provider: "v8",
      include: SCOPE,
      reporter: ["text", "json-summary"],
      reportsDirectory: "../out/web-coverage",
      thresholds: { lines: 100, branches: 100, functions: 100, statements: 100 },
    },
  },
});
