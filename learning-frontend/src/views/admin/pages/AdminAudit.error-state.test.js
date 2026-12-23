import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(process.cwd(), "src/views/admin/pages/AdminAudit.vue"),
  "utf8",
);

describe("AdminAudit error-state contract", () => {
  it("surfaces partial failures and offers recovery", () => {
    expect(source).toContain("hasLoadError");
    expect(source).toContain("admin.audit.messages.loadFailed");
    expect(source).toContain("retryFailedLoads");
  });

  it("keeps resource-specific retry actions visible", () => {
    expect(source).toContain("logsLoadError");
    expect(source).toContain("podcastsLoadError");
    expect(source).toContain("documentsLoadError");
    expect(source).toContain("admin.audit.actions.retry");
  });
});
