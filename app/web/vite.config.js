import { defineConfig } from "vite";
import { resolve } from "node:path";

const outDir = resolve(__dirname, "../src/main/assets/web");
const tv = process.env.ZEN_TV || "http://127.0.0.1:8080";

export default defineConfig({
  root: ".",
  base: "./",
  build: {
    outDir,
    emptyOutDir: true,
    assetsDir: "assets",
    cssCodeSplit: false,
    rollupOptions: {
      output: {
        // stable file names: the same file across versions and a readable git diff (the cache is revalidated, see StaticAssets)
        entryFileNames: "assets/[name].js",
        chunkFileNames: "assets/[name].js",
        assetFileNames: "assets/[name][extname]",
      },
    },
  },
  server: {
    host: true,
    port: 5173,
    proxy: {
      "/api": { target: tv, changeOrigin: true },
    },
  },
});
