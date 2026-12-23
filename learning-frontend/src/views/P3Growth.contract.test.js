import { describe, expect, it } from "vitest";
import { resolve } from "node:path";
import { readSfcBundle } from "../test/readSfcBundle";

const read = (name) =>
  readSfcBundle(resolve(process.cwd(), `src/views/${name}`));

describe("P3-06 growth page contracts", () => {
  it("keeps calendar account isolation and stale month guards", () => {
    const source = read("LearningCalendar.vue");
    expect(source).toContain("auth.accountRevision");
    expect(source).toContain("requestVersion !== monthRequestVersion");
    expect(source).toContain("requestMonthKey !== getMonthKey()");
  });

  it("does not turn missing path progress into a reported zero", () => {
    const source = read("LearningPath.vue");
    expect(source).toContain("progressUnknown");
    expect(source).toContain("rawValue === null || rawValue === undefined");
  });

  it("keeps analytics course progress unknown without borrowing learning-path completion", () => {
    const source = read("Analytics.vue");
    expect(source).toContain("progress: validProgress(item.progress)");
    expect(source).not.toContain("pathMap.get(courseId)");
    expect(source).toContain("return value === null ? unknown() : `${value}%`");
    expect(source).toContain("formatCourseProgress");
    expect(source).toContain("progressUnknown");
  });
});
