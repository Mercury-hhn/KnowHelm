import { describe, expect, it } from "vitest";
import captureScript from "../../scripts/capture-fullpage-all-pages.cjs";

describe("capture-fullpage-all-pages mock data", () => {
  it("returns a course detail payload with section resources for /courses/1", () => {
    const payload = captureScript.mockApiData("/courses/1");

    expect(payload.course).toMatchObject({ id: 1, title: "机器学习导论" });
    expect(payload.sections).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          id: 1,
          resources: expect.arrayContaining([
            expect.objectContaining({ id: 11, title: "指标与混淆矩阵" }),
          ]),
        }),
      ]),
    );
    expect(payload.unassignedResources).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ id: 31, title: "课程导学" }),
      ]),
    );
  });

  it("returns a non-empty mastery summary payload for /api/learn/mastery/course/1", () => {
    const payload = captureScript.mockApiData("/api/learn/mastery/course/1");

    expect(payload).toMatchObject({
      masteryPercent: 68,
      masteredCount: 3,
      totalCount: 5,
      pendingCount: 2,
      weakCount: 1,
      level: "进阶中",
      summaryText: expect.stringContaining("掌握度摘要"),
    });
  });

  it("returns the backend client-view path shape for /learning-paths/course/1", () => {
    const payload = captureScript.mockApiData("/learning-paths/course/1");

    expect(payload).toMatchObject({
      pathType: "AI_RECOMMENDED",
      status: "ACTIVE",
      progressPercent: 68,
      totalCount: 3,
    });
    expect(payload.path).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          id: 1,
          order: 1,
          name: "指标基础",
          type: "SECTION",
          status: "COMPLETED",
          prerequisites: [],
        }),
      ]),
    );
    expect(payload.nodes).toBeUndefined();
  });
});
