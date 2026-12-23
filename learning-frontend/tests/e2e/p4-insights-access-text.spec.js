import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const teacher = {
  id: 9416,
  username: "synthetic-insights-state-teacher",
  role: "TEACHER",
};
const courseName = "合成课程 Synthetic-course-".repeat(8);
const className = "合成班级 Synthetic-class-".repeat(8);
const activityTitle = "合成活动 Synthetic activity for manual review ".repeat(
  5,
);
const activitySummary =
  "合成长内容用于核对可读性。 Synthetic details remain available at enlarged text sizes. ".repeat(
    8,
  );
const reportPath = "/api/stats/teacher/report";
const activityPath = "/api/teach/activity/logs";
const sources = [
  reportPath,
  `${reportPath}/trends`,
  "/api/stats/teacher/sections",
  "/api/stats/teacher/copilot",
  "/api/stats/teacher/innovation-evaluation",
];
const pages = [
  {
    name: "activity",
    path: "/teach/activity-log",
    root: ".activity-log-page",
    text: [
      ".page-title",
      ".page-subtitle",
      ".section-description",
      ".filter-field > span",
      ".filter-field .el-select__placeholder",
      ".date-range-picker .el-range-input",
      ".filter-actions .is-primary",
      ".list-chip",
      ".activity-title",
      ".activity-summary",
      ".activity-meta .filter-action",
    ],
  },
  {
    name: "analytics",
    path: "/teach/analytics",
    root: ".analytics-dashboard",
    text: [
      ".page-title",
      ".page-subtitle",
      ".period-label",
      ".period-pill",
      ".contract-hint",
      ".card-value",
      ".card-label",
      ".card-note",
      ".panel-head h3",
      ".panel-head p",
      ".panel-card--table .el-table__header th .cell",
      ".panel-card--table .el-table__body td .cell",
      ".data-tables summary",
      ".data-tables th",
      ".data-tables td",
    ],
  },
];

function dataset(path, empty) {
  if (path === activityPath)
    return {
      records: empty
        ? []
        : [
            {
              id: 1,
              courseId: 7,
              courseTitle: courseName,
              className,
              title: activityTitle,
              summary: activitySummary,
              activityType: "COURSE",
              occurredAt: "2026-10-31T08:30:00",
            },
          ],
      total: empty ? 0 : 1,
    };
  if (path === reportPath)
    return {
      summary: {
        totalCourses: empty ? 0 : 2,
        activeCourses: empty ? 0 : 1,
        totalStudents: empty ? 0 : 3,
        riskStudents: 0,
        assignmentCompletionRate: empty ? null : 50,
      },
      courses: empty ? [] : [{ courseId: 7, assignments: 1 }],
      classes: empty
        ? []
        : [{ classId: 9, className, completionRate: 0, activities: 0 }],
      riskStudents: [],
      alertSettings: { completionThreshold: 80 },
    };
  if (path === `${reportPath}/trends`)
    return {
      dates: empty ? [] : ["2026-10-30", "2026-10-31"],
      submissions: empty ? [] : [0, 0],
      graded: empty ? [] : [0, 0],
      activities: empty ? [] : [0, 0],
    };
  if (path === "/api/stats/teacher/sections")
    return empty
      ? []
      : [{ sectionId: 71, sectionTitle: courseName, difficulty: 3.5 }];
  if (path === "/api/stats/teacher/copilot") return { items: [] };
  return { summary: {}, features: [], courses: [], cohortComparison: {} };
}

async function install(page, target, mode, theme) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const calls = [];
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { mode, partialStatus: null, release };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const call = {
      path,
      method: request.method(),
      params: Object.fromEntries(url.searchParams),
    };
    calls.push(call);
    if (request.method() !== "GET")
      throw new Error(`Unexpected write or Provider request: ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, teacher);
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [{ id: 7, title: courseName }]);
    if (path === "/api/classes/teaching")
      return fulfillApi(route, [{ id: 9, name: className }]);
    if (
      (target === "activity" && path === activityPath) ||
      (target === "analytics" && sources.includes(path))
    ) {
      if (state.mode === "loading") await gate;
      const status =
        state.partialStatus && path === reportPath
          ? state.partialStatus
          : typeof state.mode === "number"
            ? state.mode
            : 200;
      call.status = status;
      if (status !== 200)
        return route.fulfill({
          status,
          contentType: "application/json",
          body: JSON.stringify({
            code: status,
            msg: status === 403 ? "无权读取合成教学资料" : "合成教学读取失败",
            data: null,
          }),
        });
      return fulfillApi(route, dataset(path, state.mode === "empty"));
    }
    return fulfillApi(route, []);
  });
  return { calls, state };
}

async function chooseCourse(page) {
  await page.locator(".filter-field .el-select").nth(1).click();
  const option = page.getByRole("option", { name: courseName, exact: true });
  await option.click();
  await expect(
    page.getByRole("combobox", { name: "选择课程", exact: true }),
  ).toHaveAttribute("aria-expanded", "false");
  await expect(option).toBeHidden();
}

async function openPage(page, target, calls, theme) {
  await page.goto(target.path);
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  if (target.name === "activity") {
    await expect(page.locator(".scope-hint")).toBeVisible();
    await expect(page.locator(".list-chip")).toContainText(/等待/);
    expect(calls.filter(({ path }) => path === activityPath)).toHaveLength(0);
    await expect(page.locator(".filter-actions .is-primary")).toBeDisabled();
    await chooseCourse(page);
  }
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  const hit = await control.evaluate((element) => {
    const rect = element.getBoundingClientRect();
    const target = document.elementFromPoint(
      rect.left + rect.width / 2,
      rect.top + rect.height / 2,
    );
    return target === element || element.contains(target);
  });
  expect.soft(hit, "control center receives a pointer hit").toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function capture(page, root, info, label) {
  const geometry = await root.evaluate((element) => ({
    content: element.scrollWidth,
    column: element.clientWidth,
    document: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
  }));
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect.soft(geometry.content).toBeLessThanOrEqual(geometry.column + 1);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
}

async function ready(page, target) {
  if (target.name === "activity") {
    await expect(page.locator(".activity-item")).toHaveCount(1);
    await expect(page.locator(".list-chip")).toContainText("1");
  } else {
    await expect(page.locator(".summary-cards .card-value").first()).toHaveText(
      "3",
    );
    await expect(page.locator(".data-tables table").first()).toContainText(
      "2026-10-31",
    );
    await expect(
      page.locator(".header-toolbar .export-button").first(),
    ).toBeEnabled();
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of pages) {
      for (const mode of ["loading", "empty", 403, 500]) {
        test(`mock insights ${target.name} ${mode} ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const { state, calls } = await install(
            page,
            target.name,
            mode,
            theme,
          );
          try {
            await openPage(page, target, calls, theme);
            const root = page.locator(target.root);
            if (target.name === "activity") {
              if (mode === "loading")
                await expect(root.locator(".loading-state")).toBeVisible();
              else if (mode === "empty") {
                await expect(
                  root.locator(".activity-list-card > .empty-state"),
                ).toBeVisible();
                await expect(root.locator("[role=alert]")).toHaveCount(0);
              } else
                await expect(
                  root.locator(".activity-list-card > [role=alert]"),
                ).toBeVisible();
              await expect(root.locator(".activity-item")).toHaveCount(0);
              await expect(root.locator(".list-chip")).toContainText(
                mode === "empty" ? "0" : "—",
              );
              for (const call of calls.filter(
                ({ path }) => path === activityPath,
              ))
                expect(call.params.courseId).toBe("7");
            } else {
              const exportButton = root
                .locator(".header-toolbar .export-button")
                .first();
              if (mode === "loading") {
                await expect(root.locator(".el-loading-mask")).toBeVisible();
                await expect(root.locator(".card-value")).toHaveText([
                  "—",
                  "—",
                  "—",
                  "—",
                ]);
                await expect(exportButton).toBeDisabled();
                await expect(
                  root.locator(".dashboard-state--error"),
                ).toHaveCount(0);
              } else if (mode === "empty") {
                await expect(root.locator(".card-value")).toHaveText([
                  "0",
                  "—",
                  "—",
                  "0",
                ]);
                await expect(root.locator(".dashboard-state")).toHaveCount(0);
                await expect(
                  root.locator(".data-tables details").first(),
                ).toContainText("当前范围没有样本；比例不可计算。");
                await expect(root.locator(".data-tables table")).toHaveCount(0);
                await expect(exportButton).toBeEnabled();
              } else {
                await expect(
                  root.locator(".dashboard-state--error"),
                ).toBeVisible();
                await expect(root.locator(".summary-cards")).toHaveCount(0);
                await expect(root.locator(".data-tables table")).toHaveCount(0);
                await expect(exportButton).toBeDisabled();
              }
              await expect(
                root.locator(".header-toolbar .export-button").last(),
              ).toBeDisabled();
            }
            await capture(page, root, info, "initial-state");
            if (mode !== "empty") {
              state.mode = "ready";
              if (mode === "loading") state.release();
              else {
                const retry = root
                  .locator(
                    target.name === "activity"
                      ? ".activity-list-card > [role=alert]"
                      : ".dashboard-state--error",
                  )
                  .getByRole("button");
                await reachable(retry);
                await page.keyboard.press("Enter");
              }
              await ready(page, target);
              await capture(page, root, info, "recovered-state");
            }
            if (target.name === "analytics" && typeof mode === "number") {
              state.partialStatus = mode;
              const period = root.locator(".period-pill").last();
              await reachable(period);
              await page.keyboard.press("Enter");
              await expect(
                root.locator(".dashboard-state--warning"),
              ).toBeVisible();
              await expect(root.locator(".dashboard-state--error")).toHaveCount(
                0,
              );
              await expect(root.locator(".card-value")).toHaveText([
                "—",
                "—",
                "—",
                "—",
              ]);
              await expect(
                root.locator(".data-tables table").first(),
              ).toContainText("2026-10-31");
              await expect(
                root.locator(".header-toolbar .export-button").first(),
              ).toBeDisabled();
              await capture(page, root, info, "partial-failure");
              state.partialStatus = null;
              await reachable(
                root.locator(".dashboard-state--warning").getByRole("button"),
              );
              await page.keyboard.press("Enter");
              await ready(page, target);
            }
            expect(calls.every(({ method }) => method === "GET")).toBe(true);
            expect(calls.some(({ path }) => path.includes("/export/"))).toBe(
              false,
            );
            if (typeof mode === "number")
              expect(calls.some(({ status }) => status === mode)).toBe(true);
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(calls, null, 2),
            );
          } finally {
            state.release();
          }
        });
      }

      test(`mock insights ${target.name} text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1100 });
        const { calls } = await install(page, target.name, "ready", theme);
        await openPage(page, target, calls, theme);
        await ready(page, target);
        const root = page.locator(target.root);
        const sizes = async () =>
          Promise.all(
            target.text.map(async (selector) => {
              const node = root.locator(selector).first();
              await expect(node).toBeVisible();
              return node.evaluate((element) =>
                parseFloat(window.getComputedStyle(element).fontSize),
              );
            }),
          );
        const before = await sizes();
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        const after = await sizes();
        const measurements = target.text.map((selector, index) => ({
          selector,
          before: before[index],
          after: after[index],
        }));
        writeFileSync(
          info.outputPath("text-sizes.json"),
          JSON.stringify(measurements, null, 2),
        );
        for (const row of measurements)
          expect
            .soft(row.after, row.selector)
            .toBeGreaterThanOrEqual(row.before * 1.95);
        await capture(page, root, info, "text200");
        if (target.name === "activity") {
          const refresh = root.locator(".filter-actions .is-primary");
          await reachable(refresh);
          const response = page.waitForResponse(
            (reply) => new URL(reply.url()).pathname === activityPath,
          );
          await page.keyboard.press("Enter");
          await response;
          await ready(page, target);
          await reachable(root.locator(".filter-actions button").last());
          await page.keyboard.press("Enter");
          await expect(root.locator(".list-chip")).toContainText(/等待/);
          await expect(root.locator(".activity-item")).toHaveCount(0);
        } else {
          const details = root.locator(".data-tables details").first();
          const summary = details.locator("summary");
          await reachable(summary);
          await page.keyboard.press("Enter");
          await expect(details).not.toHaveAttribute("open");
          await page.keyboard.press("Enter");
          await expect(details).toHaveAttribute("open", "");
          const table = details.locator(".table-shell");
          await table.focus();
          await expect(table).toBeFocused();
          await expect(table.locator("tbody tr")).toHaveCount(2);
          await expect(table).toContainText("0");
          await reachable(root.locator(".period-pill").last());
          await page.keyboard.press("Enter");
          await expect(root.locator(".period-pill").last()).toHaveAttribute(
            "aria-pressed",
            "true",
          );
          await ready(page, target);
        }
        expect(calls.every(({ method }) => method === "GET")).toBe(true);
        expect(calls.some(({ path }) => path.includes("/export/"))).toBe(false);
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(calls, null, 2),
        );
      });
    }

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock activity course filter long option ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const { calls } = await install(page, "activity", "ready", theme);
      await page.goto("/teach/activity-log");
      await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
      const courseFilter = page.getByRole("combobox", {
        name: "选择课程",
        exact: true,
      });
      await courseFilter.focus();
      await expect(courseFilter).toBeFocused();
      await page.keyboard.press("Enter");
      const option = page.getByRole("option", {
        name: courseName,
        exact: true,
      });
      await expect(option).toBeVisible();
      const measure = () =>
        option.evaluate((element) => {
          const popup = element.closest(".el-select__popper");
          const rect = popup.getBoundingClientRect();
          return {
            left: rect.left,
            right: rect.right,
            width: rect.width,
            viewport: window.innerWidth,
            document: document.documentElement.scrollWidth,
            fontSize: parseFloat(window.getComputedStyle(element).fontSize),
            content: element.scrollWidth,
            column: element.clientWidth,
          };
        });
      const before = await measure();
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      const after = await measure();
      writeFileSync(
        info.outputPath("course-options.json"),
        JSON.stringify({ before, after }, null, 2),
      );
      await page.screenshot({
        path: info.outputPath("course-options.png"),
        animations: "disabled",
      });
      for (const row of [before, after]) {
        expect.soft(row.left).toBeGreaterThanOrEqual(0);
        expect.soft(row.right).toBeLessThanOrEqual(row.viewport + 1);
        expect.soft(row.document).toBeLessThanOrEqual(row.viewport + 1);
        expect.soft(row.content).toBeLessThanOrEqual(row.column + 1);
      }
      expect
        .soft(after.fontSize)
        .toBeGreaterThanOrEqual(before.fontSize * 1.95);
      await page.keyboard.press("Escape");
      await expect(option).toBeHidden();
      await expect(courseFilter).toHaveAttribute("aria-expanded", "false");
      await expect(courseFilter).toBeFocused();
      expect(calls.every(({ method }) => method === "GET")).toBe(true);
      expect(calls.some(({ path }) => path === activityPath)).toBe(false);
    });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock activity date range popup ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 950 });
      const { calls } = await install(page, "activity", "ready", theme);
      await openPage(page, pages[0], calls, theme);
      const inputs = page.locator(".date-range-picker .el-range-input");
      const popup = page.locator(".activity-date-popper:visible");
      const settlePopup = () =>
        popup.evaluate(async (element) => {
          await Promise.all(
            element
              .getAnimations({ subtree: true })
              .map((animation) => animation.finished.catch(() => {})),
          );
          await new Promise((resolve) =>
            window.requestAnimationFrame(() =>
              window.requestAnimationFrame(resolve),
            ),
          );
        });
      const measure = () =>
        popup.evaluate((element) => {
          const panels = [
            ...element.querySelectorAll(".el-date-range-picker__content"),
          ];
          const body = element.querySelector(".el-picker-panel__body");
          return {
            viewport: window.innerWidth,
            height: window.innerHeight,
            document: document.documentElement.scrollWidth,
            popup: element.getBoundingClientRect().toJSON(),
            body: { width: body.clientWidth, content: body.scrollWidth },
            panels: panels.map((panel) => ({
              box: panel.getBoundingClientRect().toJSON(),
              font: parseFloat(
                window.getComputedStyle(
                  panel.querySelector(".el-date-table-cell__text"),
                ).fontSize,
              ),
              wrappedDates: [
                ...panel.querySelectorAll(".el-date-table-cell__text"),
              ]
                .filter((cell) => {
                  const range = document.createRange();
                  range.selectNodeContents(cell);
                  return range.getClientRects().length > 1;
                })
                .map((cell) => cell.textContent),
            })),
          };
        });
      await inputs.first().click();
      await expect(popup).toBeVisible();
      await settlePopup();
      const before = await measure();
      await page.keyboard.press("Escape");
      await expect(popup).toBeHidden();
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      await inputs.first().click();
      await expect(popup).toBeVisible();
      await settlePopup();
      const after = await measure();
      writeFileSync(
        info.outputPath("date-popup-geometry.json"),
        JSON.stringify({ before, after }, null, 2),
      );
      await page.screenshot({
        path: info.outputPath("date-popup.png"),
        animations: "disabled",
      });
      for (const row of [before, after]) {
        expect(row.popup.left).toBeGreaterThanOrEqual(0);
        expect(row.popup.right).toBeLessThanOrEqual(row.viewport + 1);
        expect(row.popup.top).toBeGreaterThanOrEqual(0);
        expect(row.popup.bottom).toBeLessThanOrEqual(row.height + 1);
        expect(row.document).toBeLessThanOrEqual(row.viewport + 1);
        expect(row.body.content).toBeLessThanOrEqual(row.body.width + 1);
        for (const panel of row.panels) {
          expect(panel.box.left).toBeGreaterThanOrEqual(row.popup.left);
          expect(panel.box.right).toBeLessThanOrEqual(row.popup.right + 1);
          expect(panel.wrappedDates).toEqual([]);
        }
      }
      expect(after.panels[0].font).toBeGreaterThanOrEqual(
        before.panels[0].font * 1.95,
      );
      const left = popup.locator(".el-date-range-picker__content.is-left");
      const right = popup.locator(".el-date-range-picker__content.is-right");
      await left.locator("td.available").filter({ hasText: /^1$/ }).click();
      await right.locator("td.available").filter({ hasText: /^2$/ }).click();
      await expect(popup).toBeHidden();
      const start = await inputs.first().inputValue();
      const end = await inputs.last().inputValue();
      await expect
        .poll(
          () =>
            calls.filter(({ path }) => path === activityPath).at(-1)?.params
              .start,
        )
        .toBe(`${start}T00:00:00.000`);
      expect(
        calls.filter(({ path }) => path === activityPath).at(-1)?.params.end,
      ).toBe(`${end}T23:59:59.999`);
      const count = calls.length;
      await inputs.first().click();
      await page.keyboard.press("Escape");
      await expect(popup).toBeHidden();
      await expect(inputs.first()).toBeFocused();
      expect(calls.length).toBe(count);
      await page.emulateMedia({ forcedColors: "active" });
      await page.keyboard.press("Enter");
      await expect(popup).toBeVisible();
      await page.keyboard.press("ControlOrMeta+A");
      await page.keyboard.type("2026-11-03");
      await page.keyboard.press("Tab");
      await expect(inputs.last()).toBeFocused();
      await page.keyboard.press("ControlOrMeta+A");
      await page.keyboard.type("2026-12-04");
      await page.keyboard.press("Enter");
      await expect(popup).toBeHidden();
      await expect
        .poll(
          () =>
            calls.filter(({ path }) => path === activityPath).at(-1)?.params
              .end,
        )
        .toBe("2026-12-04T23:59:59.999");
      expect(
        calls.filter(({ path }) => path === activityPath).at(-1)?.params.start,
      ).toBe("2026-11-03T00:00:00.000");
      await page.screenshot({
        path: info.outputPath("keyboard-range-forced.png"),
        animations: "disabled",
      });
      expect(calls.every(({ method }) => method === "GET")).toBe(true);
      writeFileSync(
        info.outputPath("date-popup-requests.json"),
        JSON.stringify(calls, null, 2),
      );
    });
