import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

for (const width of [390, 768, 1440]) {
  test(`AI评分冲突后刷新答案与成绩 ${width}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: 900 });
    await seedSession(page, { id: 7, role: "TEACHER" });
    let changed = false;
    let reads = 0;
    let writes = 0;
    await page.route("**/api/**", (route) => {
      const request = route.request();
      const path = new URL(request.url()).pathname;
      if (path === "/api/auth/profile")
        return fulfillApi(route, { id: 7, role: "TEACHER" });
      if (path === "/api/assignments/teaching")
        return fulfillApi(route, [
          {
            id: 1,
            title: "AI评分状态核对",
            courseId: 2,
            courseTitle: "程序设计",
          },
        ]);
      if (path === "/api/assignments/1/submissions") {
        reads++;
        return fulfillApi(route, [
          {
            id: 9,
            userId: 3,
            content: changed ? "学生重提后的新答案" : "评分前的旧答案",
            score: changed ? 95 : null,
            aiComment: changed ? "教师最新反馈" : null,
          },
        ]);
      }
      if (path === "/api/ai/grade") {
        expect(request.postDataJSON().submissionId).toBe(9);
        writes++;
        changed = true;
        return route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            code: 409,
            msg: "提交内容或评分已变化，请刷新后重新进行AI评分",
            data: null,
          }),
        });
      }
      if (path.endsWith("/audits")) return fulfillApi(route, { records: [] });
      return fulfillApi(route, []);
    });
    await page.goto("/teach/assignments/1");
    await page.getByRole("button", { name: "AI 评分", exact: true }).click();
    await expect(
      page.getByText("提交内容或评分已变化，请刷新后重新进行AI评分", {
        exact: true,
      }),
    ).toBeVisible();
    const toast = page.locator(".ep-message, .el-message").filter({
      hasText: "提交内容或评分已变化",
    });
    const toastBounds = await toast.boundingBox();
    const textBounds = await toast
      .locator(".ep-message__content, .el-message__content")
      .boundingBox();
    await testInfo.attach("toast-geometry", {
      contentType: "application/json",
      body: JSON.stringify(
        await toast.evaluate((el) => {
          const style = window.getComputedStyle(el);
          return {
            width: el.getBoundingClientRect().width,
            boxSizing: style.boxSizing,
            maxWidth: style.maxWidth,
            padding: style.padding,
            border: style.borderWidth,
          };
        }),
      ),
    });
    expect(toastBounds.x).toBeGreaterThanOrEqual(12);
    expect(toastBounds.x + toastBounds.width).toBeLessThanOrEqual(width - 12);
    expect(textBounds.width).toBeGreaterThanOrEqual(200);
    expect(textBounds.height).toBeLessThanOrEqual(80);
    await expect(page.locator(".answer-preview__text")).toHaveText(
      "学生重提后的新答案",
    );
    await expect(page.locator(".submission-table-shell")).toContainText("95");
    if (width < 1200) {
      await expect(page.locator(".submission-row__identity")).toContainText(
        "用户 3",
      );
      const answerBounds = await page.locator(".answer-preview").boundingBox();
      expect(answerBounds.x).toBeGreaterThanOrEqual(0);
      expect(answerBounds.x + answerBounds.width).toBeLessThanOrEqual(width);
      expect(
        await page
          .locator(".submission-table-shell")
          .evaluate((element) => element.scrollWidth <= element.clientWidth),
      ).toBeTruthy();
    }
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await expect(
      page.getByRole("button", { name: "AI 评分", exact: true }),
    ).toBeEnabled();
    expect(writes).toBe(1);
    expect(reads).toBe(2);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBeTruthy();
    await page.screenshot({
      path: testInfo.outputPath(`ai-grade-conflict-${width}.png`),
      animations: "disabled",
    });
  });
}

test("教师保存文字反馈，学生在原提交上查看并保留纯文本", async ({
  page,
}, testInfo) => {
  const assignment = {
    id: 1,
    title: "批改反馈闭环",
    courseId: 2,
    courseTitle: "程序设计",
    deadline: "2026-10-10T12:00:00",
  };
  const answer = "我的原始提交内容，重提时仍应保留。";
  const comment =
    "边界条件分析清楚。\n请补充空输入示例。<script>window.feedbackInjected=true</script>";
  let savedComment = "原有反馈";
  let savedScore = 60;
  let writes = 0;
  let student = false;
  let graded = true;
  await seedSession(page, { id: 7, role: "TEACHER" });
  const intercept = async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path === "/api/auth/profile")
      return fulfillApi(route, {
        id: student ? 3 : 7,
        role: student ? "STUDENT" : "TEACHER",
      });
    if (path === "/api/assignments/teaching")
      return fulfillApi(route, [assignment]);
    if (path === "/api/assignments/1/submissions")
      return fulfillApi(route, [
        {
          id: 9,
          userId: 3,
          content: answer,
          score: savedScore,
          aiComment: savedComment,
        },
      ]);
    if (path === "/api/submissions/9/score" && request.method() === "PUT") {
      const body = request.postDataJSON();
      expect(body).toEqual({ score: 88, comment });
      writes++;
      savedComment = body.comment;
      savedScore = body.score;
      return fulfillApi(route, null);
    }
    if (path.endsWith("/audits")) return fulfillApi(route, { records: [] });
    if (path === "/api/assignments/learning")
      return fulfillApi(route, [
        {
          ...assignment,
          submissionId: 9,
          submitted: true,
          graded,
          score: graded ? savedScore : null,
          aiComment: savedComment,
          content: answer,
          gradedAt: "2026-10-03T18:00:00",
        },
      ]);
    return fulfillApi(route, []);
  };
  await page.route("**/api/**", intercept);
  await page.goto("/teach/assignments/1");
  await page.getByRole("button", { name: "评分", exact: true }).click();
  const grading = page.getByRole("dialog", { name: "批改作业", exact: true });
  await expect(grading.locator("textarea")).toHaveValue("原有反馈");
  await grading.locator("textarea").fill(comment);
  await grading.getByRole("spinbutton").fill("88");
  await grading.getByRole("button", { name: "提交评分", exact: true }).click();
  await expect(grading).toBeHidden();
  expect(writes).toBe(1);

  student = true;
  const learner = await page.context().newPage();
  await seedSession(learner, { id: 3, role: "STUDENT" });
  await learner.route("**/api/**", intercept);
  for (const width of [390, 768, 1440]) {
    await learner.setViewportSize({ width, height: 900 });
    await learner.goto("/assignments?assignmentId=1");
    const openFeedback = learner.getByRole("button", {
      name: "查看提交与反馈",
      exact: true,
    });
    await openFeedback.focus();
    await openFeedback.press("Enter");
    const feedback = learner.getByRole("dialog", {
      name: "提交与批改反馈",
      exact: true,
    });
    await expect(feedback).toContainText(comment);
    await expect(feedback).toContainText(answer);
    await expect(feedback).toContainText("88");
    expect(
      await learner.evaluate(() => window.feedbackInjected),
    ).toBeUndefined();
    expect(
      await feedback.evaluate(
        (element) => element.getBoundingClientRect().width <= window.innerWidth,
      ),
    ).toBeTruthy();
    await expect(learner.locator("#nprogress")).toHaveCount(0);
    await expect
      .poll(() =>
        feedback.evaluate((element) => {
          for (let parent = element; parent; parent = parent.parentElement) {
            if (window.getComputedStyle(parent).opacity !== "1") return false;
          }
          return true;
        }),
      )
      .toBe(true);
    await learner.screenshot({
      path: testInfo.outputPath(`assignment-feedback-${width}.png`),
      animations: "disabled",
    });
    await feedback.getByRole("button", { name: "关闭", exact: true }).click();
    await expect(feedback).toBeHidden();
    await expect(
      learner.getByRole("button", { name: /打开提交流程|重新提交/ }),
    ).toHaveCount(0);
  }
  graded = false;
  await learner.goto("/assignments?assignmentId=1");
  await learner
    .getByRole("button", { name: "查看提交与反馈", exact: true })
    .click();
  const pending = learner.getByRole("dialog", {
    name: "提交与批改反馈",
    exact: true,
  });
  await expect(pending).toContainText("待批改，尚无最终评分与反馈");
  await expect(pending).not.toContainText(comment);
  await expect(pending.locator(".assignment-feedback__status")).toHaveText(
    "待批改，尚无最终评分与反馈",
  );
  await expect(pending.locator(".assignment-feedback__date")).toHaveCount(0);
  await pending.getByRole("button", { name: "关闭", exact: true }).click();
  await expect(pending).toBeHidden();
  await learner.getByRole("button", { name: "重新提交", exact: true }).click();
  await expect(learner.getByRole("dialog").locator("textarea")).toHaveValue(
    answer,
  );
  await learner
    .getByRole("dialog")
    .getByRole("button", { name: "取消", exact: true })
    .click();
  await expect(learner.getByRole("dialog")).toBeHidden();
});
