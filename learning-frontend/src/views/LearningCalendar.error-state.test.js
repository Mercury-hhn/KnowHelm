import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { readSfcBundle } from "../test/readSfcBundle";

const source = readSfcBundle(
  resolve(process.cwd(), "src/views/LearningCalendar.vue"),
);
const zhCN = JSON.parse(
  readFileSync(resolve(process.cwd(), "src/locales/zh-CN.json"), "utf8"),
);
const enUS = JSON.parse(
  readFileSync(resolve(process.cwd(), "src/locales/en-US.json"), "utf8"),
);

describe("LearningCalendar error-state contract", () => {
  it("keeps month-load failures visible and recoverable", () => {
    expect(source).toContain("monthLoadError");
    expect(source).toContain("calendarPage.messages.loadFailed");
    expect(source).toContain("common.retry");
    expect(source).toContain("loadingMonth");
    expect(source).toContain("common.loading");
    expect(source).not.toContain(
      "events.value = [];\n        studyData.value = {};\n        console.warn('[Calendar] month fallback rendered'",
    );
  });

  it("keeps loading and recovery copy backed by both production locales", () => {
    for (const messages of [zhCN, enUS]) {
      expect(messages.common.loading).toBeTruthy();
      expect(messages.common.error).toBeTruthy();
      expect(messages.common.retry).toBeTruthy();
      expect(messages.calendarPage.messages.loadFailed).toBeTruthy();
    }
  });
});
