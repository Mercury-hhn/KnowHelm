import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

// Route fixtures own every request, including post-save GET readbacks.
test.use({ serviceWorkers: "block" });

test("教师可以手动评分并触发 AI 评分", async ({ page }) => {
  await seedSession(page, {
    id: 7,
    username: "teacher01",
    nickname: "教师乙",
    role: "TEACHER",
  });

  const assignment = {
    id: 1,
    title: "第一周作业",
    courseTitle: "数据结构",
    deadline: "2026-03-20T12:00:00",
    description: "根据 rubric 完成批改。",
  };

  const submissions = [
    {
      id: 11,
      userId: 1001,
      createdAt: "2026-03-11T09:00:00",
      score: null,
      content: "学生提交的答案文本。",
    },
  ];

  const audits = [];
  const writes = { manual: 0, ai: 0 };

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (
      pathname === "/api/assignments/teaching" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, [assignment]);
    }

    if (
      pathname === "/api/assignments/1/submissions" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, submissions);
    }

    if (
      pathname === "/api/assignments/1/audits" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, {
        records: audits,
        total: audits.length,
        page: 1,
        size: 20,
      });
    }

    if (
      pathname === "/api/submissions/11/score" &&
      request.method() === "PUT"
    ) {
      const body = request.postDataJSON();
      writes.manual++;
      submissions[0].score = body.score;
      submissions[0].aiComment = body.comment || "";
      audits.unshift({
        id: audits.length + 1,
        action: "MANUAL_SCORE",
        submissionId: 11,
        operatorName: "教师乙",
        beforeScore: null,
        afterScore: body.score,
        createdAt: "2026-03-11T10:00:00",
        message: "手动评分",
      });
      return fulfillApi(route, true);
    }

    if (pathname === "/api/ai/grade" && request.method() === "POST") {
      writes.ai++;
      submissions[0].score = 96;
      submissions[0].aiComment = "AI 合成反馈，已保存至提交";
      audits.unshift({
        id: audits.length + 1,
        action: "AI_GRADE",
        submissionId: 11,
        operatorName: "AI",
        beforeScore: 92,
        afterScore: 96,
        createdAt: "2026-03-11T10:10:00",
        message: "AI 自动评分",
      });
      return fulfillApi(route, {
        score: 96,
        comment: submissions[0].aiComment,
      });
    }

    return fulfillApi(route, {});
  });

  await page.goto("/teach/assignments/1");

  await expect(page.getByRole("heading", { name: "第一周作业" })).toBeVisible();
  await page.getByRole("button", { name: "评分", exact: true }).click();
  await page.getByRole("spinbutton", { name: "分数（0-100）" }).fill("92");
  const scoreDialog = page.getByRole("dialog", { name: "批改作业" });
  await scoreDialog.locator("textarea").fill("人工反馈，需在回读中保留");
  await scoreDialog.getByRole("button", { name: "提交评分" }).click();
  await expect(scoreDialog).toBeHidden();
  expect(submissions[0].aiComment).toBe("人工反馈，需在回读中保留");

  await expect(page.getByRole("cell", { name: "92" })).toBeVisible();
  await expect(page.getByText("MANUAL_SCORE")).toBeVisible();

  await page.getByRole("button", { name: "AI 评分" }).click();
  await expect(page.getByText("AI_GRADE")).toBeVisible();
  await expect(page.getByRole("cell", { name: "96" })).toBeVisible();
  await expect(page.getByRole("dialog")).toContainText(
    "AI 合成反馈，已保存至提交",
  );
  expect(writes).toEqual({ manual: 1, ai: 1 });
  expect(submissions[0].aiComment).toBe("AI 合成反馈，已保存至提交");
});
