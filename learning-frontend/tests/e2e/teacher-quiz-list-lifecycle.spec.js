import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const profile = {
  id: 7,
  username: "teacher-quiz-list-lifecycle",
  role: "TEACHER",
};

const courses = [
  { id: 1, title: "Course 1" },
  { id: 2, title: "Course 2" },
];

const list = [
  {
    id: 10,
    title: "Stale detail quiz",
    status: "DRAFT",
    questionCount: 1,
    durationMinutes: 30,
  },
  {
    id: 11,
    title: "Current detail quiz",
    status: "DRAFT",
    questionCount: 1,
    durationMinutes: 30,
  },
];

const detail = (content) => ({
  questions: [
    {
      id: 101,
      type: "SINGLE",
      content,
      options: JSON.stringify(["A", "B"]),
      answer: JSON.stringify("A"),
      score: 10,
    },
  ],
});

const chooseCourse = async (page, name) => {
  await page.locator(".filter-select").click();
  await page.getByRole("option", { name }).click();
};

const settleFrames = (page) =>
  page.evaluate(
    () =>
      new Promise((resolve) =>
        window.requestAnimationFrame(() =>
          window.requestAnimationFrame(resolve),
        ),
      ),
  );

const captureResponsive = async (page, testInfo, prefix) => {
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.locator(".el-message")).toHaveCount(0);
  for (const width of [390, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.evaluate(() => window.scrollTo(0, 0));
    await settleFrames(page);
    await expect(page.locator(".filter-select")).toContainText("Course 1");
    expect(
      await page
        .locator(".filter-select")
        .evaluate((element) => element.getBoundingClientRect().width),
    ).toBeGreaterThan(200);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth + 1,
      ),
    ).toBe(true);
    await page.screenshot({
      path: testInfo.outputPath(`${prefix}-${width}.png`),
      fullPage: true,
    });
  }
};

test("late detail response cannot replace the current quiz or redirect question saves", async ({
  page,
}, testInfo) => {
  await seedSession(page, profile);
  const writes = [];
  let releaseStale;
  const stalePending = new Promise((resolve) => {
    releaseStale = resolve;
  });
  await page.route("**/*", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/courses/teaching") return fulfillApi(route, courses);
    if (path === "/api/quizzes/course/1") return fulfillApi(route, list);
    if (path === "/api/quizzes/10") {
      await stalePending;
      return fulfillApi(route, detail("Late stale question"));
    }
    if (path === "/api/quizzes/11")
      return fulfillApi(route, detail("Current question"));
    if (path === "/api/quizzes/11/questions") {
      writes.push({ path, body: request.postDataJSON() });
      return fulfillApi(route, {});
    }
    return fulfillApi(route, []);
  });

  await page.goto("/teach/quiz");
  await chooseCourse(page, "Course 1");
  await page
    .locator(".quiz-card")
    .filter({ hasText: "Stale detail quiz" })
    .getByRole("button", { name: "题目管理" })
    .click();
  await page.getByRole("button", { name: "取消" }).click();
  await page
    .locator(".quiz-card")
    .filter({ hasText: "Current detail quiz" })
    .getByRole("button", { name: "题目管理" })
    .click();
  await expect(page.getByPlaceholder("题目内容")).toHaveValue(
    "Current question",
  );

  const staleResponse = page.waitForResponse(
    (response) => new URL(response.url()).pathname === "/api/quizzes/10",
  );
  releaseStale();
  await staleResponse;
  await settleFrames(page);
  await expect(page.getByPlaceholder("题目内容")).toHaveValue(
    "Current question",
  );
  await page.getByRole("button", { name: "保存题目" }).click();

  await expect
    .poll(() => writes)
    .toEqual([
      {
        path: "/api/quizzes/11/questions",
        body: [
          {
            type: "SINGLE",
            content: "Current question",
            options: ["A", "B"],
            answer: JSON.stringify("A"),
            score: 10,
          },
        ],
      },
    ]);
  await expect(page.locator(".el-message--success")).toContainText(
    "题目已保存",
  );
  await captureResponsive(page, testInfo, "quiz-list-lifecycle");
});

test("detail read failure stays in retry state and cannot clear questions by saving an empty editor", async ({
  page,
}) => {
  await seedSession(page, profile);
  const writes = [];
  await page.route("**/*", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/courses/teaching") return fulfillApi(route, courses);
    if (path === "/api/quizzes/course/1") return fulfillApi(route, list);
    if (path === "/api/quizzes/10")
      return route.fulfill({
        status: 503,
        contentType: "application/json",
        body: JSON.stringify({ code: 503, msg: "题目服务暂时不可用" }),
      });
    if (path.endsWith("/questions")) {
      writes.push({ path, body: request.postDataJSON() });
      return fulfillApi(route, {});
    }
    return fulfillApi(route, []);
  });

  await page.goto("/teach/quiz");
  await chooseCourse(page, "Course 1");
  await page
    .locator(".quiz-card")
    .filter({ hasText: "Stale detail quiz" })
    .getByRole("button", { name: "题目管理" })
    .click();

  const dialog = page.getByRole("dialog", { name: /题目管理/ });
  await expect(dialog.getByRole("alert")).toContainText("题目服务暂时不可用");
  await expect(dialog.getByRole("button", { name: "重试" })).toBeVisible();
  await expect(dialog.getByRole("button", { name: "保存题目" })).toBeDisabled();
  await expect(dialog.getByRole("button", { name: "+ 添加题目" })).toHaveCount(
    0,
  );
  expect(writes).toEqual([]);
});
