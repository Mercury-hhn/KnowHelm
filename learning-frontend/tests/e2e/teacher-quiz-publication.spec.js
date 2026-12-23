import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

async function install(page, handleQuiz) {
  const profile = { id: 7, username: "quiz-publication-test", role: "TEACHER" };
  await seedSession(page, profile);
  await page.route("**/*", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path.startsWith("/api/quizzes/")) return handleQuiz(route, path);
    return fulfillApi(route, {});
  });
}

const detail = (id, status = "DRAFT") => ({
  quiz: { id, title: `发布验证测验 ${id}`, status, durationMinutes: 30 },
  questions: [],
});
const fail = (route) =>
  route.fulfill({
    status: 503,
    contentType: "application/json",
    body: JSON.stringify({ code: 503, msg: "服务暂时不可用" }),
  });
const navigate = (page, id) =>
  page.evaluate((id) => {
    window.history.pushState({}, "", `/teach/quiz/${id}`);
    window.dispatchEvent(new window.PopStateEvent("popstate"));
  }, id);

test("读取失败可重试，发布响应丢失后按服务端已发布状态恢复", async ({
  page,
}, testInfo) => {
  let detailReads = 0;
  let resultReads = 0;
  let writes = 0;
  let status = "DRAFT";
  await install(page, async (route, path) => {
    if (path === "/api/quizzes/10/publish") {
      writes += 1;
      status = "PUBLISHED";
      return fail(route);
    }
    if (path === "/api/quizzes/10/results") {
      resultReads += 1;
      return resultReads === 1 ? fail(route) : fulfillApi(route, []);
    }
    detailReads += 1;
    return detailReads === 1
      ? fail(route)
      : fulfillApi(route, detail(10, status));
  });
  await page.setViewportSize({ width: 390, height: 900 });
  await page.goto("/teach/quiz/10");
  await expect(
    page.locator(".teach-quiz-detail-page").getByRole("alert"),
  ).toContainText("服务暂时不可用");
  await expect(page.getByText("暂无题目", { exact: true })).toHaveCount(0);
  await page.getByRole("button", { name: "重试", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "发布验证测验 10" }),
  ).toBeVisible();
  await page.getByRole("button", { name: "发布测验", exact: true }).click();
  const confirm = page.getByRole("dialog");
  await expect(confirm).toContainText("发布后学生可作答");
  await confirm.locator(".el-message-box__btns .el-button--primary").click();
  await expect(
    page.getByRole("button", { name: "发布测验", exact: true }),
  ).toHaveCount(0);
  await expect(
    page.locator(".teach-quiz-detail-page").getByRole("alert"),
  ).toContainText("服务暂时不可用");
  await expect(page.getByText("提交记录待产生", { exact: true })).toHaveCount(
    0,
  );
  await page.getByRole("button", { name: "刷新", exact: true }).click();
  await expect(page.getByText("提交记录待产生", { exact: true })).toBeVisible();
  expect(writes).toBe(1);
  expect(detailReads).toBe(3);
  await expect(page.locator(".el-message")).toHaveCount(0);
  for (const width of [390, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.evaluate(() => {
      window.scrollTo(0, 0);
      const content = document.querySelector(".teacher-content");
      if (content) content.scrollTop = 0;
    });
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth + 1,
      ),
    ).toBe(true);
    await expect(page.locator("#nprogress")).toHaveCount(0);
    await page.screenshot({
      path: testInfo.outputPath(`publication-${width}.png`),
      fullPage: true,
    });
  }
});

test("旧发布确认和已发送发布响应都不能改写新测验", async ({ page }) => {
  const writes = [];
  let release;
  const pending = new Promise((resolve) => {
    release = resolve;
  });
  await install(page, async (route, path) => {
    if (path.endsWith("/publish")) {
      writes.push(path);
      await pending;
      return fulfillApi(route, {});
    }
    if (path.endsWith("/results")) return fulfillApi(route, []);
    return fulfillApi(route, detail(Number(path.split("/").at(-1))));
  });
  await page.goto("/teach/quiz/10");
  await page.getByRole("button", { name: "发布测验", exact: true }).click();
  await navigate(page, 11);
  await expect(
    page.getByRole("heading", { name: "发布验证测验 11" }),
  ).toBeVisible();
  await page
    .getByRole("dialog")
    .locator(".el-message-box__btns .el-button--primary")
    .click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(writes).toEqual([]);
  await page.getByRole("button", { name: "发布测验", exact: true }).click();
  await page
    .getByRole("dialog")
    .locator(".el-message-box__btns .el-button--primary")
    .click();
  await expect.poll(() => writes.length).toBe(1);
  await expect(
    page.getByRole("button", { name: "发布测验", exact: true }),
  ).toBeDisabled();
  await navigate(page, 12);
  await expect(
    page.getByRole("heading", { name: "发布验证测验 12" }),
  ).toBeVisible();
  const response = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === "/api/quizzes/11/publish",
  );
  release();
  await response;
  await expect(
    page.getByRole("button", { name: "发布测验", exact: true }),
  ).toBeEnabled();
  await expect(page.locator(".el-message--success")).toHaveCount(0);
  expect(writes).toEqual(["/api/quizzes/11/publish"]);
});
