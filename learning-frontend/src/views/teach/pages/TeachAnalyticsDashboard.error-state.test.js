import { describe, expect, it } from "vitest";
import { resolve } from "node:path";
import { readSfcBundle } from "../../../test/readSfcBundle";

const source = readSfcBundle(
  resolve(process.cwd(), "src/views/teach/pages/TeachAnalyticsDashboard.vue"),
);

describe("TeachAnalytics error-state contract", () => {
  it("does not present a total dashboard failure as zero-valued analytics", () => {
    expect(source).toContain("dashboardError");
    expect(source).toContain("teachAnalyticsDashboard.messages.loadFailed");
    expect(source).toContain('@click="loadDashboard"');
    expect(source).toContain("<template v-else>");
  });

  it("labels partial data instead of silently degrading", () => {
    expect(source).toContain("dashboardPartialFailure");
    expect(source).toContain(
      "teachAnalyticsDashboard.messages.partialLoadFailed",
    );
  });
});
