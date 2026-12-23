import { describe, expect, it } from "vitest";
import fs from "node:fs";
import path from "node:path";

const repositoryRoot = path.resolve(process.cwd(), "..");
const ciPath = path.join(repositoryRoot, ".github", "workflows", "ci.yml");

describe("release workflow verification", () => {
  it("runs isolated browser checks before build and preserves failure evidence", () => {
    const ci = fs.readFileSync(ciPath, "utf8");

    expect(ci).toMatch(
      /Run i18n guard[\s\S]*Install Chromium[\s\S]*Run mocked responsive browser checks[\s\S]*Build frontend/,
    );
    expect(ci).toMatch(
      /npx playwright test[^\n]*admin-pages-responsive\.spec\.js[^\n]*--project=chromium/,
    );
    expect(ci).toMatch(
      /Preserve browser failure evidence\s+if: always\(\)[\s\S]*actions\/upload-artifact@/,
    );
    expect(ci).toContain("learning-frontend/test-results/");
  });

  it("keeps the real authenticated responsive audit as a separate required gate", () => {
    const manifest = JSON.parse(
      fs.readFileSync(
        path.join(repositoryRoot, "learning-frontend/package.json"),
        "utf8",
      ),
    );
    const conditions = fs.readFileSync(
      path.join(repositoryRoot, "docs/CI_VALIDATION.md"),
      "utf8",
    );
    expect(manifest.scripts["test:responsive"]).toContain("audit");
    expect(conditions).toContain("AUDIT_APP_BASE");
    expect(conditions).toContain("AUDIT_API_BASE");
    expect(conditions).toContain("route-audit-matrix.cjs");
    expect(conditions).toContain("本地和mock CI不替代该验收门");
  });
});
