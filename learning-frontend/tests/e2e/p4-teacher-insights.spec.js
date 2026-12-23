import { test, expect } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/p4-insights-browser";
mkdirSync(folder, { recursive: true });
const longName = "Synthetic course " + "long-name-".repeat(18);
async function setup(page, options = {}) {
  await seedSession(page, {
    id: 9206,
    username: "synthetic-insights-teacher",
    role: "TEACHER",
  });
  const calls = [];
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const req = route.request(),
      url = new URL(req.url()),
      path = url.pathname;
    calls.push({
      path,
      method: req.method(),
      params: Object.fromEntries(url.searchParams),
    });
    if (req.method() !== "GET")
      throw new Error(`Unexpected write or Provider request: ${path}`);
    if (path === "/api/auth/me")
      return fulfillApi(route, {
        id: 9206,
        username: "synthetic-insights-teacher",
        role: "TEACHER",
      });
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 7, title: longName },
        { id: 8, title: "Synthetic course B" },
      ]);
    if (path === "/api/classes/teaching")
      return fulfillApi(route, [{ id: 9, name: "Synthetic class" }]);
    if (path === "/api/teach/activity/logs")
      return fulfillApi(
        route,
        options.activityDenied
          ? null
          : {
              records: [
                {
                  id: 1,
                  courseId: 7,
                  courseTitle: longName,
                  title: "Synthetic activity",
                  summary: "<img src=x onerror=alert(1)> text only",
                  activityType: "COURSE",
                  occurredAt: "2026-10-31T08:30:00",
                },
              ],
              total: 1,
            },
        options.activityDenied ? 403 : 200,
      );
    if (path === "/api/stats/teacher/report")
      return fulfillApi(
        route,
        options.reportDenied
          ? null
          : {
              summary: {
                totalCourses: 2,
                activeCourses: 1,
                totalStudents: 0,
                riskStudents: 0,
                assignmentCompletionRate: 50,
              },
              courses: [{ courseId: 7, assignments: 1 }],
              classes: [
                {
                  classId: 9,
                  className: "Synthetic class",
                  completionRate: 50,
                  activities: 3,
                },
              ],
              riskStudents: [],
              alertSettings: { completionThreshold: 80 },
            },
        options.reportDenied ? 403 : 200,
      );
    if (path === "/api/stats/teacher/report/trends")
      return fulfillApi(route, {
        dates: ["2026-10-30", "2026-10-31"],
        submissions: [2, 0],
        graded: [1, 0],
        activities: [3, 0],
      });
    if (path === "/api/stats/teacher/sections")
      return fulfillApi(route, [
        { sectionId: 71, sectionTitle: longName, difficulty: 3.5 },
      ]);
    if (path === "/api/stats/teacher/copilot")
      return fulfillApi(route, { items: [] });
    if (path === "/api/stats/teacher/innovation-evaluation")
      return fulfillApi(route, {
        summary: {},
        features: [],
        courses: [],
        cohortComparison: {},
      });
    if (path === "/api/stats/teacher/class-heatmap")
      return fulfillApi(
        route,
        options.extensionDenied
          ? null
          : {
              students: ["Synthetic <img src=x>"],
              sections: ["Synthetic section"],
              matrix: [[0]],
            },
        options.extensionDenied ? 403 : 200,
      );
    if (path === "/api/stats/teacher/student-timeline")
      return fulfillApi(route, [{ date: "2026-10-31", minutes: 0 }]);
    if (path === "/api/stats/teacher/completion-funnel")
      return fulfillApi(route, [
        {
          sectionId: 71,
          sectionTitle: "Synthetic section",
          completed: 0,
          total: 0,
          rate: null,
        },
      ]);
    return fulfillApi(route, []);
  });
  return calls;
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock teacher insights ${width} ${theme}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 900 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const calls = await setup(page);
      await page.addInitScript((theme) => {
        localStorage.setItem("app-theme", theme);
      }, theme);
      await page.goto("/teach/activity-log");
      await expect(page.locator(".scope-hint")).toBeVisible();
      expect(
        calls.filter((c) => c.path.includes("activity/logs")),
      ).toHaveLength(0);
      await page.locator(".filter-field .el-select").nth(1).click();
      await page.getByRole("option", { name: longName, exact: true }).click();
      await expect(page.locator(".activity-item")).toHaveCount(1);
      await expect(page.locator(".activity-list")).toContainText(
        "<img src=x onerror=alert(1)>",
      );
      expect(
        await page
          .locator(".activity-log-page")
          .evaluate((n) => n.scrollWidth <= n.clientWidth + 1),
      ).toBe(true);
      await page.screenshot({
        path: `${folder}/activity-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await page.goto("/teach/analytics");
      await expect(
        page.locator(".summary-cards .card-value").first(),
      ).toHaveText("0");
      await expect(page.locator(".data-tables table").first()).toContainText(
        "2026-10-31",
      );
      await expect(page.locator(".data-tables table").first()).toContainText(
        "0",
      );
      await expect(
        page.locator(".header-toolbar .export-button").last(),
      ).toBeDisabled();
      await expect(page.locator(".panel-card--table")).toContainText(
        "班级汇总",
      );
      const layout = await page
        .locator(".analytics-dashboard")
        .evaluate((root) => ({
          width: root.clientWidth,
          scroll: root.scrollWidth,
          children: [...root.querySelectorAll("*")]
            .filter(
              (node) =>
                node.getBoundingClientRect().right >
                root.getBoundingClientRect().right + 1,
            )
            .slice(0, 12)
            .map((node) => ({
              tag: node.tagName,
              cls: node.className,
              width: node.clientWidth,
              scroll: node.scrollWidth,
            })),
        }));
      expect(layout.scroll <= layout.width + 1, JSON.stringify(layout)).toBe(
        true,
      );
      const details = page.locator(".data-tables details").first();
      await details.locator("summary").focus();
      await page.keyboard.press("Enter");
      await expect(details).not.toHaveAttribute("open");
      await page.keyboard.press("Enter");
      await expect(details).toHaveAttribute("open", "");
      await page.screenshot({
        path: `${folder}/analytics-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      expect(calls.some((c) => c.path.includes("export"))).toBe(false);
      expect(calls.every((c) => c.method === "GET")).toBe(true);
    });
test("mock scope failures show unknown totals and report values", async ({
  page,
}) => {
  await setup(page, { activityDenied: true, reportDenied: true });
  await page.goto("/teach/activity-log");
  await page.locator(".filter-field .el-select").nth(1).click();
  await page.getByRole("option", { name: longName, exact: true }).click();
  await expect(page.locator(".activity-list-card [role=alert]")).toBeVisible();
  await expect(page.locator(".list-chip")).toContainText("—");
  await page.goto("/teach/analytics");
  await expect(page.locator(".summary-cards .card-value").first()).toHaveText(
    "—",
  );
  await expect(
    page.locator(".header-toolbar .export-button").first(),
  ).toBeDisabled();
});
for (const code of [403, 500]) {
  test(`mock CSV HTTP 200 business ${code} produces no download`, async ({
    page,
  }) => {
    await setup(page);
    await page.route("**/api/export/analytics?**", (route) =>
      route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({
          code,
          msg: "Synthetic CSV unavailable",
          data: null,
        }),
      }),
    );
    let downloads = 0;
    page.on("download", () => downloads++);
    await page.goto("/teach/analytics");
    const button = page.locator(".header-toolbar .export-button").first();
    await expect(button).toBeEnabled();
    const request = page.waitForResponse(
      (r) => new URL(r.url()).pathname === "/api/export/analytics",
    );
    await button.click();
    await request;
    await expect(
      page.getByText("Synthetic CSV unavailable", { exact: true }),
    ).toBeVisible();
    await expect(button).toBeEnabled();
    expect(downloads).toBe(0);
  });
}
test("mock extension tables preserve zero and no-sample null without Provider calls", async ({
  page,
}) => {
  const calls = await setup(page);
  await page.goto("/teach/analytics");
  await expect(page.locator(".summary-cards")).toBeVisible();
  const panels = page.locator(".extension-grid > .panel-card");
  await panels.nth(0).locator("input[type=number]").first().fill("9");
  await panels
    .nth(0)
    .getByRole("button", { name: "加载", exact: true })
    .click();
  await expect(page.locator(".data-tables details").nth(2)).toContainText(
    "Synthetic <img src=x>",
  );
  await expect(page.locator(".data-tables details").nth(2)).toContainText("0%");
  expect(await page.locator(".data-tables img").count()).toBe(0);
  await panels.nth(1).locator("input[type=number]").first().fill("15");
  await panels
    .nth(1)
    .getByRole("button", { name: "加载", exact: true })
    .click();
  await expect(page.locator(".data-tables details").nth(3)).toContainText(
    "2026-10-31",
  );
  await panels.nth(2).locator("input[type=number]").first().fill("7");
  await panels
    .nth(2)
    .getByRole("button", { name: "加载", exact: true })
    .click();
  await expect(
    page.locator(".data-tables details").nth(4).locator("tbody tr"),
  ).toContainText("Synthetic section00—");
  expect(
    calls.find((c) => c.path.endsWith("completion-funnel")).params.courseId,
  ).toBe("7");
});
test("mock extensions denied expose recoverable error without old chart data", async ({
  page,
}) => {
  await setup(page, { extensionDenied: true });
  await page.goto("/teach/analytics");
  const panel = page.locator(".extension-grid > .panel-card").first();
  await panel.locator("input[type=number]").first().fill("999");
  await panel.getByRole("button", { name: "加载", exact: true }).click();
  await expect(panel.locator("[role=alert]")).toBeVisible();
  await expect(
    page.locator(".data-tables details").nth(2).locator("table"),
  ).toHaveCount(0);
});
test("mock 200 percent insight pages remain scrollable and usable", async ({
  page,
}) => {
  await page.setViewportSize({ width: 768, height: 900 });
  await setup(page);
  await page.goto("/teach/analytics");
  await expect(page.locator(".data-tables")).toBeVisible();
  await page.evaluate(() => {
    document.documentElement.style.zoom = "2";
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await page.screenshot({
    path: `${folder}/analytics-200-percent.png`,
    fullPage: true,
    animations: "disabled",
  });
});
