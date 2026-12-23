import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

describe("Playwright preview isolation contract", () => {
  it("uses a per-process port and temporary build output for concurrent runs", () => {
    const source = fs.readFileSync(
      path.resolve(process.cwd(), "playwright.config.js"),
      "utf8",
    );
    const serverSource = fs.readFileSync(
      path.resolve(process.cwd(), "scripts/playwright-web-server.cjs"),
      "utf8",
    );
    const teardownSource = fs.readFileSync(
      path.resolve(process.cwd(), "tests/e2e/global-teardown.cjs"),
      "utf8",
    );

    expect(source).toContain("process.env.PLAYWRIGHT_RUN_ID = previewRunId");
    expect(source).toContain("40000 + (previewRunNumber % 20000)");
    expect(source).toContain("xuexitong-playwright-${previewRunNumber}");
    expect(source).toContain("scripts/playwright-web-server.cjs");
    expect(source).toContain("--out-dir ${quotedPreviewOutDir}");
    expect(source).toContain("--pid-file ${quotedPreviewPidFile}");
    expect(source).toContain("--run-id ${quotedPreviewRunId}");
    expect(source).toContain("reuseExistingServer: false");
    expect(source).toContain(
      'globalTeardown: "./tests/e2e/global-teardown.cjs"',
    );
    expect(source).not.toContain("baseURL: 'http://127.0.0.1:4175'");
    expect(serverSource).toContain("runId,");
    expect(serverSource).toContain("startedAt: Date.now()");
    expect(serverSource).toContain("outDir: path.resolve(outDir)");
    expect(teardownSource).toContain("metadata.runId === expectedRunId");
    expect(teardownSource).toContain(
      "metadata.outDir === path.resolve(expectedOutDir)",
    );
    expect(teardownSource).toContain("refusing to kill");
  });
});
