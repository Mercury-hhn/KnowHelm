import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
const course = {
  id: 11,
  name: "接口夹具课程：数据库系统与并发控制".repeat(2),
  teacherName: "长名称教师",
  progress: null,
  studentCount: 0,
};
async function setup(page, failures = {}) {
  await seedSession(page, {
    id: 1,
    role: "STUDENT",
    nickname: "学习者".repeat(15),
  });
  await page.route(/^http:\/\/127\.0\.0\.1:4189\/api\//, async (route) => {
    const path = new URL(route.request().url()).pathname;
    const block = path.split("/").at(-1);
    if (failures[block])
      return route.fulfill({
        status: failures[block],
        contentType: "application/json",
        body: JSON.stringify({ code: failures[block], msg: "fixture failure" }),
      });
    const data = {
      stats: {
        studyHours: 0,
        pendingAssignments: 1,
        courseProgress: null,
        ranking: null,
      },
      todos: [
        {
          id: 42,
          type: "assignment",
          name: "完成接口夹具作业".repeat(5),
          urgency: "urgent-today",
          deadline: "2026-10-30",
        },
      ],
      "chart-data": {
        weeklyStudyHours: [
          { date: "2026-10-24", hours: 0 },
          { date: "2026-10-30", hours: 2 },
        ],
        courseCompletion: [{ name: "学习中", value: 1 }],
      },
      "recent-courses": [course],
    };
    return fulfillApi(
      route,
      path.includes("/dashboard/") ? (data[block] ?? []) : [],
    );
  });
}
for (const width of [390, 768, 1440])
  for (const dark of [false, true])
    test(`home ${width} ${dark ? "dark" : "light"}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 1000 });
      await setup(page);
      await page.goto("/");
      if (dark)
        await page.evaluate(() =>
          document.documentElement.setAttribute("data-theme", "dark"),
        );
      await expect(page.locator(".stat-value").first()).toHaveText("0h");
      await expect(page.locator(".stat-value").nth(2)).toHaveText(
        "暂无可靠数据",
      );
      await expect(page.locator(".course-name")).toHaveText(course.name);
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth,
        ),
      ).toBe(true);
      await page.screenshot({
        path: `../.local/teaching-core/p3-home-${width}-${dark ? "dark" : "light"}.png`,
        fullPage: true,
      });
      await page.locator(".todo-content").click();
      await expect(page).toHaveURL(/assignments\?assignmentId=42/);
    });
test("partial error retry and forbidden clearing", async ({ page }) => {
  const failures = { todos: 500 };
  await setup(page, failures);
  await page.goto("/");
  await expect(page.locator(".stat-value").first()).toHaveText("0h");
  await expect(page.locator(".block-error")).toContainText("待办事项");
  expect(await page.locator(".todo-list").count()).toBe(0);
  delete failures.todos;
  await page.locator(".block-error button").click();
  await expect(page.locator(".todo-content")).toBeVisible();
  failures.todos = 403;
  await page.reload();
  await expect(page.locator(".dashboard-error")).toContainText("无权");
  await expect(page.locator(".stat-value")).toHaveCount(0);
});
test("reduced motion forced colors keyboard and text zoom", async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 1000 });
  await page.emulateMedia({ reducedMotion: "reduce", forcedColors: "active" });
  await setup(page);
  await page.goto("/");
  await expect(page.locator(".todo-content")).toBeVisible();
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.locator(".todo-content").focus();
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/assignments\?assignmentId=42/);
});

test("empty collections and actual navigation targets", async ({ page }) => {
  await setup(page);
  await page.route(
    /^http:\/\/127\.0\.0\.1:4189\/api\/dashboard\/(todos|recent-courses)/,
    (route) => fulfillApi(route, []),
  );
  await page.goto("/");
  await expect(page.locator(".todo-list")).toContainText("暂无待办事项");
  await expect(page.locator(".recent-courses")).toContainText("暂无课程记录");
  await page.locator(".quick-actions button").nth(1).click();
  await expect(page).toHaveURL(/calendar/);
  await page.goto("/");
  await page.locator(".all-courses-link").click();
  await expect(page).toHaveURL(/courses/);
});
test("course and all-todo actions use real routes", async ({ page }) => {
  await setup(page);
  await page.goto("/");
  await page.locator(".course-card").click();
  await expect(page).toHaveURL(/course\/11/);
  await page.goto("/");
  await page.locator(".todo-header button").click();
  await expect(page).toHaveURL(/assignments$/);
  await page.goto("/");
  await page.locator(".quick-actions button").nth(2).click();
  await expect(page).toHaveURL(/messages/);
});

for (const dark of [false, true])
  test(`contrast probe ${dark ? "dark" : "light"}`, async ({ page }) => {
    await setup(page);
    await page.goto("/");
    await expect(page.locator(".todo-content")).toBeVisible();
    await page.evaluate(
      (dark) =>
        document.documentElement.setAttribute(
          "data-theme",
          dark ? "dark" : "light",
        ),
      dark,
    );
    await page.locator(".todo-content").focus();
    await page.waitForTimeout(350);
    const evidence = await page.evaluate(() => {
      const rgb = (color) =>
        color
          .match(/[\d.]+/g)
          .slice(0, 3)
          .map(Number);
      const luminance = (color) =>
        rgb(color)
          .map((n) => {
            n /= 255;
            return n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4;
          })
          .reduce((v, n, i) => v + n * [0.2126, 0.7152, 0.0722][i], 0);
      const ratio = (a, b) => {
        const values = [luminance(a), luminance(b)].sort((a, b) => b - a);
        return (values[0] + 0.05) / (values[1] + 0.05);
      };
      const result = {};
      for (const [selector, parent] of [
        [".todo-action", ".todo-list"],
        [".all-courses-link", ".recent-courses"],
      ]) {
        const fg = window.getComputedStyle(
            document.querySelector(selector),
          ).color,
          bg = window.getComputedStyle(
            document.querySelector(parent),
          ).backgroundColor;
        result[selector] = { fg, bg, ratio: ratio(fg, bg) };
      }
      const focus = window.getComputedStyle(
          document.querySelector(".todo-content"),
        ).outlineColor,
        bg = window.getComputedStyle(
          document.querySelector(".todo-list"),
        ).backgroundColor;
      result.focus = { fg: focus, bg, ratio: ratio(focus, bg) };
      const canvas = document.querySelector(".chart canvas"),
        ctx = canvas.getContext("2d"),
        pixels = ctx.getImageData(0, 0, canvas.width, canvas.height).data;
      const sample = document.createElement("span");
      sample.style.color = "var(--primary)";
      document.body.append(sample);
      const primary = window.getComputedStyle(sample).color;
      sample.remove();
      const target = rgb(primary);
      let matches = 0;
      for (let i = 0; i < pixels.length; i += 4)
        if (
          pixels[i] === target[0] &&
          pixels[i + 1] === target[1] &&
          pixels[i + 2] === target[2] &&
          pixels[i + 3] > 240
        )
          matches++;
      const chartBg = window.getComputedStyle(
        document.querySelector(".progress-chart"),
      ).backgroundColor;
      result.chart = {
        fg: primary,
        bg: chartBg,
        ratio: ratio(primary, chartBg),
        matchingPixels: matches,
      };
      return result;
    });
    for (const selector of [".todo-action", ".all-courses-link"])
      expect(evidence[selector].ratio).toBeGreaterThanOrEqual(4.5);
    expect(evidence.focus.ratio).toBeGreaterThanOrEqual(3);
    expect(evidence.chart.ratio).toBeGreaterThanOrEqual(3);
    expect(evidence.chart.matchingPixels).toBeGreaterThan(0);
    await import("node:fs/promises").then((fs) =>
      fs.writeFile(
        `../.local/teaching-core/p3-home-fix1-contrast-${dark ? "dark" : "light"}.json`,
        JSON.stringify(evidence, null, 2),
      ),
    );
  });
test("English home translates task labels and chart scope", async ({
  page,
}) => {
  await setup(page);
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  await page.goto("/");
  await expect(page.locator(".todo-title")).toHaveText("To do");
  await expect(page.locator(".todo-action")).toHaveText("Go to task");
  await expect(page.locator(".todo-type")).toContainText("Assignment");
  await expect(page.locator(".todo-deadline")).toContainText("Due today");
  await expect(page.locator(".chart-scope")).toContainText(
    "Server dates (timezone not supplied)",
  );
  await expect(page.locator(".chart-scope")).toContainText(
    "Hours / course count",
  );
  const text = await page.locator(".home-page").innerText();
  expect(text).not.toMatch(
    /待办事项|查看全部|去完成|今天截止|时区未提供|课程数/,
  );
  await page.screenshot({
    path: "../.local/teaching-core/p3-home-fix1-en.png",
    fullPage: true,
  });
});
