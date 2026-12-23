import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

test("迟到批阅5xx不在新测验弹错或刷新成绩", async ({ page }) => {
  const profile = { id: 7, role: "TEACHER" };
  await seedSession(page, profile);
  let release;
  const pending = new Promise((resolve) => {
    release = resolve;
  });
  let writes = 0;
  let resultsReads = 0;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/quizzes/attempts/20/grade") {
      writes += 1;
      await pending;
      return route.fulfill({
        status: 503,
        contentType: "application/json",
        body: JSON.stringify({ code: 503, msg: "旧批阅失败" }),
      });
    }
    if (path.endsWith("/results")) {
      resultsReads += 1;
      return fulfillApi(route, [
        {
          attemptId: 20,
          userId: 3,
          status: "PENDING_REVIEW",
          score: 4,
          answers: "{}",
        },
      ]);
    }
    if (/\/quizzes\/\d+$/.test(path))
      return fulfillApi(route, {
        quiz: {
          id: Number(path.split("/").at(-1)),
          title: `测验 ${path.split("/").at(-1)}`,
          status: "PUBLISHED",
          durationMinutes: 30,
        },
        questions: [{ id: 1, type: "SHORT", content: "解释树", score: 10 }],
      });
    return fulfillApi(route, []);
  });
  await page.goto("/teach/quiz/10");
  await page.getByRole("button", { name: "批阅", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "批阅", exact: true });
  await dialog.getByRole("textbox").fill("9");
  await dialog.locator(".el-message-box__btns .el-button--primary").click();
  await expect(dialog.locator(".el-message-box__input textarea")).toBeVisible();
  await expect(dialog).toHaveCount(1);
  await dialog.locator(".el-message-box__btns .el-button--primary").click();
  await expect.poll(() => writes).toBe(1);
  await page.evaluate(() => {
    window.history.pushState({}, "", "/teach/quiz/11");
    window.dispatchEvent(new window.PopStateEvent("popstate"));
  });
  await expect(
    page.getByRole("heading", { name: "测验 11", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("button", { name: "批阅", exact: true }),
  ).toBeEnabled();
  const readsBefore = resultsReads;
  const response = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === "/api/quizzes/attempts/20/grade",
  );
  release();
  await response;
  await page.evaluate(
    () =>
      new Promise((resolve) =>
        window.requestAnimationFrame(() =>
          window.requestAnimationFrame(resolve),
        ),
      ),
  );
  await expect(page.locator(".el-message--error")).toHaveCount(0);
  expect(resultsReads).toBe(readsBefore);
});

for (const width of [390, 1440]) {
  test(
    "teacher reviews actual answers, cancels safely, then grades at " +
      width +
      "px",
    async ({ page }, testInfo) => {
      await page.setViewportSize({ width, height: 900 });
      const profile = {
        id: 7,
        username: "quiz-review-fixture",
        nickname: "批阅测试教师",
        role: "TEACHER",
      };
      await seedSession(page, profile);
      const answers = {
        1: "A",
        2: "树的每个非根节点恰好有一个父节点，这是学生提交的原始解释。",
      };
      const row = {
        attemptId: 20,
        userId: 3,
        status: "PENDING_REVIEW",
        score: 4,
        answers: JSON.stringify(answers),
      };
      const gradeRequests = [];
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.route("**/*", async (route) => {
        const request = route.request();
        const path = new URL(request.url()).pathname;
        if (!path.startsWith("/api/")) return route.continue();
        if (path === "/api/auth/profile") return fulfillApi(route, profile);
        if (path === "/api/quizzes/10")
          return fulfillApi(route, {
            quiz: {
              id: 10,
              title: "批阅交互验证测验",
              status: "PUBLISHED",
              durationMinutes: 30,
            },
            questions: [
              {
                id: 1,
                type: "SINGLE",
                content: "选择正确选项",
                score: 4,
                options: JSON.stringify(["树", "图"]),
                answer: JSON.stringify("A"),
              },
              {
                id: 2,
                type: "SHORT",
                content: "解释树结构中父节点与子节点的关系",
                score: 6,
                answer: JSON.stringify("根节点之外各节点只有一个父节点"),
              },
            ],
          });
        if (path === "/api/quizzes/10/results") return fulfillApi(route, [row]);
        if (
          path === "/api/quizzes/attempts/20/grade" &&
          request.method() === "PUT"
        ) {
          const payload = request.postDataJSON();
          gradeRequests.push(payload);
          row.score = payload.score;
          row.status = "SUBMITTED";
          return fulfillApi(route, row);
        }
        return fulfillApi(route, {});
      });
      await page.goto("/teach/quiz/10");
      await expect(
        page.getByRole("heading", { name: "批阅交互验证测验" }),
      ).toBeVisible();
      await page.getByRole("button", { name: "批阅", exact: true }).click();
      const dialog = page.getByRole("dialog", { name: "批阅", exact: true });
      await expect(
        dialog.getByText("学生答案：" + answers[2], { exact: true }),
      ).toBeVisible();
      const box = (await dialog.locator(".el-message-box").count())
        ? dialog.locator(".el-message-box")
        : dialog;
      const bounds = await box.boundingBox();
      expect(bounds.x).toBeGreaterThanOrEqual(0);
      expect(bounds.x + bounds.width).toBeLessThanOrEqual(width + 1);
      await page.screenshot({
        path: testInfo.outputPath("grading-review.png"),
        fullPage: true,
      });
      const confirm = () =>
        dialog.locator(".el-message-box__btns .el-button--primary");
      await dialog.getByRole("textbox").fill("11");
      await confirm().click();
      await expect(
        dialog.getByText("请输入0至10之间的整数分数", { exact: true }),
      ).toBeVisible();
      await dialog.getByRole("textbox").fill("9");
      await confirm().click();
      await expect(
        dialog.locator(".el-message-box__input textarea"),
      ).toBeVisible();
      await expect(dialog).toHaveCount(1);
      await dialog.getByRole("button", { name: /取消|Cancel/ }).click();
      await expect(dialog).toHaveCount(0);
      expect(gradeRequests).toHaveLength(0);

      await page.getByRole("button", { name: "批阅", exact: true }).click();
      await dialog.getByRole("textbox").fill("9");
      await confirm().click();
      await expect(
        dialog.locator(".el-message-box__input textarea"),
      ).toBeVisible();
      await expect(dialog).toHaveCount(1);
      await dialog
        .locator(".el-message-box__input textarea")
        .fill(JSON.stringify({ 2: 4 }));
      await confirm().click();
      await expect(
        dialog.getByText("最终总分必须等于已有客观题得分与逐题简答得分之和", {
          exact: true,
        }),
      ).toBeVisible();
      await dialog
        .locator(".el-message-box__input textarea")
        .fill(JSON.stringify({ 2: 5 }));
      await dialog
        .getByLabel("批阅反馈（可选，最多1000字符）")
        .fill("推导方向正确，请补充边界条件。");
      await confirm().click();
      await expect(dialog).toHaveCount(0);
      await expect(
        page.getByRole("cell", { name: "已评分", exact: true }),
      ).toBeVisible();
      expect(gradeRequests).toEqual([
        {
          score: 9,
          questionScores: { 2: 5 },
          feedback: "推导方向正确，请补充边界条件。",
        },
      ]);
      expect(errors).toEqual([]);
    },
  );
}
