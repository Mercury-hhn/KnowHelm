import { test, expect } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
test.use({ serviceWorkers: "block" });

for (const width of [390, 768, 1440]) {
  test(`pending quiz and server countdown at ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 900 });
    await seedSession(page, { id: 3, role: "STUDENT" });
    let pending = false;
    let graded = false;
    const feedback =
      '推导方向正确。\n请补充边界条件。<img src=x onerror="window.quizFeedbackExecuted=true">';
    await page.route("**/api/**", async (route) => {
      const url = new URL(route.request().url()).pathname;
      if (url === "/api/auth/profile")
        return fulfillApi(route, { id: 3, role: "STUDENT", nickname: "学生" });
      if (url === "/api/quizzes/10")
        return fulfillApi(route, {
          quiz: { id: 10, title: "课程测验 · 状态恢复", durationMinutes: 60 },
          questions: [
            {
              id: 1,
              type: "SINGLE",
              content: "请选择合适的答案",
              options: '["第一项","第二项"]',
            },
          ],
        });
      if (url.endsWith("/start") || url.endsWith("/attempt"))
        return fulfillApi(
          route,
          graded
            ? { status: "SUBMITTED", score: 9, remainingSeconds: 0, feedback }
            : pending
              ? {
                  status: "PENDING_REVIEW",
                  score: 4,
                  remainingSeconds: 0,
                  feedback: "旧反馈不得显示",
                }
              : { status: "IN_PROGRESS", remainingSeconds: 65 },
        );
      return fulfillApi(route, []);
    });
    await page.goto("/quiz/10/attempt");
    await expect(page.locator(".timer")).toContainText(/01:0[0-5]/);
    pending = true;
    await page.reload();
    await expect(
      page.getByRole("heading", { name: "已提交，等待教师批阅" }),
    ).toBeVisible();
    await expect(page.locator(".result-score strong")).toHaveText("待批改");
    await expect(page.locator(".question-panel")).toHaveCount(0);
    await expect(page.locator(".result-feedback")).toHaveCount(0);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.screenshot({
      path: testInfo.outputPath(`quiz-pending-${width}.png`),
      animations: "disabled",
      fullPage: true,
    });
    graded = true;
    await page.reload();
    await expect(page.locator(".result-score strong")).toHaveText("9");
    await expect(
      page.getByRole("heading", { name: "教师批阅反馈" }),
    ).toBeVisible();
    await expect(page.locator(".result-feedback p")).toHaveText(feedback);
    await expect(page.locator(".result-feedback img")).toHaveCount(0);
    expect(
      await page.evaluate(() => window.quizFeedbackExecuted),
    ).toBeUndefined();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.screenshot({
      path: testInfo.outputPath(`quiz-feedback-${width}.png`),
      animations: "disabled",
      fullPage: true,
    });
  });
}

test("提交响应丢失后只读回读结果，不重启或重复提交", async ({ page }) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  let submitted = false,
    writes = 0,
    starts = 0;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/quizzes/10")
      return fulfillApi(route, {
        quiz: { id: 10, title: "只读恢复测验", durationMinutes: 60 },
        questions: [
          { id: 1, type: "SINGLE", content: "选择", options: '["甲","乙"]' },
        ],
      });
    if (path.endsWith("/attempt"))
      return fulfillApi(
        route,
        submitted
          ? { status: "SUBMITTED", score: 8, remainingSeconds: 0 }
          : null,
      );
    if (path.endsWith("/start")) {
      starts++;
      return fulfillApi(route, { status: "IN_PROGRESS", remainingSeconds: 60 });
    }
    if (path.endsWith("/submit")) {
      writes++;
      submitted = true;
      return route.fulfill({
        status: 502,
        contentType: "application/json",
        body: '{"code":502,"msg":"lost response"}',
      });
    }
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  await page.goto("/quiz/10/attempt");
  await page.getByRole("radio").first().click();
  await page.locator(".submit-btn").click();
  await page
    .locator(".el-message-box")
    .getByRole("button", { name: "提交", exact: true })
    .click();
  await expect(page.locator(".result-score strong")).toHaveText("8");
  expect(writes).toBe(1);
  expect(starts).toBe(1);
});
