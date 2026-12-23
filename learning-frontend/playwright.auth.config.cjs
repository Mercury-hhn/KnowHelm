const { defineConfig } = require("@playwright/test");
module.exports = defineConfig({
  testDir: "./tests/e2e",
  testMatch: "p2-auth.spec.js",
  workers: 1,
  use: { baseURL: "http://127.0.0.1:4187", screenshot: "only-on-failure" },
  outputDir: "../.local/teaching-core/p2-auth-browser",
  webServer: {
    command: "npx vite --host 127.0.0.1 --port 4187 --strictPort",
    url: "http://127.0.0.1:4187",
    reuseExistingServer: false,
    timeout: 30000,
  },
});
