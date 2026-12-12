import { defineConfig } from "vite";
export default defineConfig({
  build: { license: { fileName: "THIRD_PARTY_LICENSES.md" } },
  server: {
    host: "127.0.0.1",
    proxy: { "/operator": "http://127.0.0.1:8765" },
  },
});
