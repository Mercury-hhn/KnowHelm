const { defineConfig, devices } = require("@playwright/test");
const crypto = require("node:crypto");
const os = require("node:os");
const path = require("node:path");

const previewRunId =
  process.env.PLAYWRIGHT_RUN_ID ||
  `${process.pid}-${Date.now()}-${crypto.randomBytes(4).toString("hex")}`;
process.env.PLAYWRIGHT_RUN_ID = previewRunId;
const previewRunNumber = Array.from(previewRunId).reduce(
  (hash, character) => (hash * 31 + character.charCodeAt(0)) >>> 0,
  0,
);
const previewPort =
  Number(process.env.PLAYWRIGHT_PORT || 0) ||
  40000 + (previewRunNumber % 20000);
const previewOutDir =
  process.env.PLAYWRIGHT_OUT_DIR ||
  path.join(os.tmpdir(), `xuexitong-playwright-${previewRunNumber}`);
const quotedPreviewOutDir = `"${previewOutDir.replaceAll('"', '\\"')}"`;
const previewPidFile = path.join(previewOutDir, "server.pid");
const quotedPreviewPidFile = `"${previewPidFile.replaceAll('"', '\\"')}"`;
const quotedPreviewRunId = `"${previewRunId.replaceAll('"', '\\"')}"`;
const previewBaseUrl = `http://127.0.0.1:${previewPort}`;
process.env.PLAYWRIGHT_SERVER_PID_FILE = previewPidFile;
process.env.PLAYWRIGHT_RESOLVED_OUT_DIR = previewOutDir;

module.exports = defineConfig({
  testDir: "./tests/e2e",
  timeout: 30_000,
  expect: {
    timeout: 5_000,
  },
  fullyParallel: false,
  retries: 0,
  workers: 1,
  globalTeardown: "./tests/e2e/global-teardown.cjs",
  use: {
    baseURL: previewBaseUrl,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "retain-on-failure",
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
  webServer: {
    command: `node scripts/playwright-web-server.cjs --out-dir ${quotedPreviewOutDir} --port ${previewPort} --pid-file ${quotedPreviewPidFile} --run-id ${quotedPreviewRunId}`,
    url: previewBaseUrl,
    reuseExistingServer: false,
    timeout: 60_000,
  },
});
