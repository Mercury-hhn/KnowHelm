import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const account = {
  id: 9452,
  username: "synthetic-text-student",
  nickname: "合成学习者 Synthetic learner",
  role: "STUDENT",
};
const longTitle = "合成长标题 Synthetic learning announcement ".repeat(4);
const longContent =
  "合成长正文用于检查实际字号、换行与键盘访问。 Synthetic evidence remains readable when text is enlarged. ".repeat(
    5,
  );
const meText = [
  ".system-kicker span",
  ".user-name",
  ".user-role",
  ".user-stats .stat",
  ".action-btn",
  ".card-value",
  ".card-label",
  ".card-hint",
  ".section-title",
  ".item-label",
  ".item-value",
  ".item-sub",
  ".tag",
  ".risk-alert span",
  ".view-all",
  ".activity-title",
  ".activity-course",
  ".activity-meta .score",
  ".activity-meta .deadline",
  ".chart-value",
  ".chart-label",
  ".summary-value",
  ".summary-label",
  ".quick-link",
];
const noticesText = [
  ".system-kicker span",
  ".system-title",
  ".system-subtitle",
  ".system-stat-copy small",
  ".system-stat-copy strong",
  ".system-stat-copy span",
  ".realtime-status",
  ".panel-kicker",
  ".notices-toolbar h2",
  ".notices-toolbar p",
  ".notices-tabs button",
  ".tab-count",
  ".action-link",
  ".missed-header strong",
  ".missed-tag",
  ".notice-type",
  ".notice-time",
  ".notice-title",
  ".notice-content",
  ".side-card-head h3",
  ".side-card-title",
  ".side-card-desc",
  ".side-card-meta span",
  ".side-btn",
  ".focus-list span",
  ".focus-list strong",
];

async function install(page, target, failed, theme, state = { mode: "ready" }) {
  await seedSession(page, account);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const requests = [];
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();
    requests.push({ path, method });
    if (method !== "GET") {
      await route.abort();
      throw new Error(`Unexpected write ${method} ${path}`);
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    const stateTarget =
      target === "me"
        ? [
            "/api/profile/me",
            "/api/stats/student/dashboard",
            "/api/assignments/learning",
            "/api/enrollments",
          ].includes(path)
        : [
            "/api/notifications/history",
            "/api/notifications/unread-count",
            "/api/notifications/missed",
            "/api/notices",
          ].includes(path);
    if (stateTarget && state.mode === "loading") await state.wait;
    if (stateTarget && state.mode === "403")
      return fulfillApi(route, null, 403);
    if (stateTarget && state.mode === "empty") {
      if (path === "/api/profile/me") return fulfillApi(route, null);
      if (path === "/api/stats/student/dashboard")
        return fulfillApi(route, {
          submittedAssignments: 0,
          studyDates: [],
          studyHours: [],
        });
      if (path.endsWith("/unread-count"))
        return fulfillApi(route, { count: 0 });
      return fulfillApi(route, []);
    }
    if (
      failed &&
      (target === "me"
        ? [
            "/api/profile/me",
            "/api/stats/student/dashboard",
            "/api/assignments/learning",
          ].includes(path)
        : [
            "/api/notifications/history",
            "/api/notifications/unread-count",
            "/api/notifications/missed",
            "/api/notices",
          ].includes(path))
    )
      return route.fulfill({
        status: path.endsWith("/unread-count") ? 403 : 500,
        contentType: "application/json",
        body: JSON.stringify({
          code: path.endsWith("/unread-count") ? 403 : 500,
          msg: "合成读取失败 Synthetic read failure",
          data: null,
        }),
      });
    if (path === "/api/profile/me")
      return fulfillApi(route, {
        totalStudySeconds: 7200,
        streakDays: 0,
        aiSessionCount: 2,
        aiSessionRatio: 20,
        activeDays7d: 2,
        activeDays30d: 5,
        topCourseTags: ["合成长标签 Synthetic interdisciplinary practice"],
        weakTopics: ["合成待复习主题 Synthetic reasoning"],
        riskFlags: ["合成提醒 Synthetic study reminder"],
        learningStyle: "visual",
      });
    if (path === "/api/enrollments")
      return fulfillApi(route, [{ id: 1, title: "合成课程" }]);
    if (path === "/api/stats/student/dashboard")
      return fulfillApi(route, {
        submittedAssignments: 1,
        studyDates: [
          "2026-11-01",
          "2026-11-02",
          "2026-11-03",
          "2026-11-04",
          "2026-11-05",
          "2026-11-06",
          "2026-11-07",
        ],
        studyHours: [0, 1, 0, null, 0.5, 0, 0],
      });
    if (path === "/api/assignments/learning")
      return fulfillApi(route, [
        {
          id: 1,
          title: longTitle,
          courseTitle: "合成课程 Synthetic evidence",
          submitted: false,
          deadline: "2026-11-11",
        },
        {
          id: 2,
          title: "合成已评分作业",
          courseTitle: "合成课程",
          submitted: true,
          graded: true,
          score: 0,
        },
      ]);
    if (path.endsWith("/history"))
      return fulfillApi(route, [
        {
          id: 11,
          type: "ASSIGNMENT",
          title: longTitle,
          content: longContent,
          read: false,
          createdAt: "2026-11-07T10:00:00",
        },
      ]);
    if (path.endsWith("/unread-count")) return fulfillApi(route, { count: 1 });
    if (path.endsWith("/missed"))
      return fulfillApi(route, [{ id: 11, title: longTitle }]);
    if (path === "/api/notices")
      return fulfillApi(route, [
        {
          id: 1,
          title: longTitle,
          content: `**合成强调 Synthetic emphasis**\n${longContent}`,
          createdAt: "2026-11-07T10:00:00",
          creatorName: "合成教师 Synthetic teacher",
          priority: "HIGH",
        },
      ]);
    return fulfillApi(route, []);
  });
  return requests;
}

async function textSizes(root, selectors) {
  return Promise.all(
    selectors.map(async (selector) => {
      const node = root.locator(selector).first();
      await expect(node).toBeVisible();
      return node.evaluate((element) =>
        parseFloat(window.getComputedStyle(element).fontSize),
      );
    }),
  );
}

async function measure(page, root, selectors, info, label) {
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "";
  });
  const before = await textSizes(root, selectors);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  const after = await textSizes(root, selectors);
  const rows = selectors.map((selector, index) => ({
    selector,
    before: before[index],
    after: after[index],
  }));
  writeFileSync(
    info.outputPath(`${label}-fonts.json`),
    JSON.stringify(rows, null, 2),
  );
  for (const row of rows)
    expect
      .soft(row.after, row.selector)
      .toBeGreaterThanOrEqual(row.before * 1.95);
  const geometry = await root.evaluate((element) => {
    const rect = element.getBoundingClientRect();
    return {
      rootFont: parseFloat(
        window.getComputedStyle(document.documentElement).fontSize,
      ),
      left: rect.left,
      right: rect.right,
      content: element.scrollWidth,
      column: element.clientWidth,
      document: document.documentElement.scrollWidth,
      viewport: window.innerWidth,
    };
  });
  writeFileSync(
    info.outputPath(`${label}-geometry.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: (await root.getAttribute("role")) !== "dialog",
    animations: "disabled",
  });
  expect.soft(geometry.rootFont).toBe(32);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.content).toBeLessThanOrEqual(geometry.column + 1);
  expect.soft(geometry.left).toBeGreaterThanOrEqual(-1);
  expect.soft(geometry.right).toBeLessThanOrEqual(geometry.viewport + 1);
}

async function focus(control) {
  await control.scrollIntoViewIfNeeded();
  await control.focus();
  await focusedTargetIsVisible(control);
}

async function focusedTargetIsVisible(control) {
  await expect(control).toBeFocused();
  writeFileSync(
    test.info().outputPath("focus-target.json"),
    JSON.stringify(
      await control.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const hit = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        return {
          target: element.className,
          text: element.textContent,
          rectangle: rect.toJSON(),
          hitTag: hit?.tagName,
          hitClass: hit?.className,
          hitText: hit?.textContent,
        };
      }),
      null,
      2,
    ),
  );
  await expect
    .poll(() =>
      control.evaluate((element) => {
        const target = element.matches("input.el-switch__input")
          ? element.closest(".el-switch")
          : element;
        const rect = target.getBoundingClientRect();
        const hit = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        return hit === target || target.contains(hit);
      }),
    )
    .toBe(true);
}

async function readableChart(root, info) {
  const labels = await root.locator(".chart-label").evaluateAll((elements) =>
    elements.map((element) => {
      const rect = element.getBoundingClientRect();
      return {
        text: element.textContent,
        left: rect.left,
        right: rect.right,
        top: rect.top,
        bottom: rect.bottom,
      };
    }),
  );
  writeFileSync(
    info.outputPath("chart-labels.json"),
    JSON.stringify(labels, null, 2),
  );
  expect(labels).toHaveLength(7);
  for (let index = 1; index < labels.length; index++) {
    const previous = labels[index - 1];
    const current = labels[index];
    if (Math.abs(current.top - previous.top) < 2)
      expect
        .soft(
          current.left,
          `${previous.text} and ${current.text} stay separate`,
        )
        .toBeGreaterThanOrEqual(previous.right + 2);
    else
      expect
        .soft(current.top, "wrapped chart rows stay separate")
        .toBeGreaterThanOrEqual(previous.bottom + 2);
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["me", "notices"])
      for (const failed of [false, true])
        test(`mock ${target} ${failed ? "failure" : "ready"} actual text200 ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const requests = await install(page, target, failed, theme);
          const errors = [];
          page.on("pageerror", (error) => errors.push(error.message));
          try {
            await page.goto(`/${target}`);
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            const root = page.locator(`.${target}-page`);
            if (target === "me") {
              await expect(root).toHaveAttribute("aria-busy", "false");
              if (failed) {
                await expect(root.locator(".page-alert")).toBeVisible();
                await expect(root.locator(".section-warning")).toHaveCount(3);
                await measure(
                  page,
                  root,
                  [
                    ".user-name",
                    ".card-label",
                    ".card-hint",
                    ".page-alert__copy strong",
                    ".page-alert__copy p",
                    ".page-alert__action",
                    ".section-warning__copy strong",
                    ".section-warning__copy p",
                    ".section-warning__action",
                  ],
                  info,
                  "me-failure-text200",
                );
                await focus(root.locator(".page-alert__action"));
              } else {
                await expect(root.locator(".profile-content")).toBeVisible();
                await expect(root.locator(".activity-item")).toHaveCount(2);
                await measure(page, root, meText, info, "me-ready-text200");
                await readableChart(root, info);
                await focus(root.locator(".action-btn"));
                await page.keyboard.press("Enter");
                const dialog = page
                  .getByRole("dialog")
                  .filter({ visible: true });
                await expect(dialog).toBeVisible();
                await measure(
                  page,
                  dialog,
                  [
                    ".el-dialog__title",
                    ".settings-note",
                    ".setting-label",
                    ".setting-item a",
                  ],
                  info,
                  "me-settings-text200",
                );
                await focus(dialog.getByRole("switch"));
                await page.keyboard.press("Escape");
                await expect(dialog).toBeHidden();
              }
            } else if (failed) {
              await expect(root.locator(".section-error")).toHaveCount(2);
              await measure(
                page,
                root,
                [
                  ".system-title",
                  ".system-subtitle",
                  ".system-stat-copy small",
                  ".system-stat-copy strong",
                  ".notices-toolbar p",
                  ".section-error p",
                  ".section-error .action-link",
                  ".side-card-empty",
                ],
                info,
                "notices-failure-text200",
              );
              await focus(root.locator(".section-error .action-link").first());
              await focus(root.locator(".notices-tabs button").last());
              await page.keyboard.press("Enter");
              await expect(
                root.locator(".tab-content .section-error"),
              ).toBeVisible();
              await measure(
                page,
                root.locator(".tab-content"),
                [".section-error p", ".section-error .action-link"],
                info,
                "announcement-failure-text200",
              );
            } else {
              await expect(root.locator(".notice-card")).toHaveCount(1);
              await expect(root.locator(".missed-tag")).toHaveCount(1);
              await measure(
                page,
                root,
                noticesText,
                info,
                "notices-ready-text200",
              );
              await focus(root.locator(".notices-tabs button").last());
              await page.keyboard.press("Enter");
              await expect(root.locator(".announcement-card")).toHaveCount(1);
              await measure(
                page,
                root,
                [
                  ".announcement-tag",
                  ".announcement-date",
                  ".announcement-title",
                  ".announcement-preview",
                  ".announcement-footer .author",
                ],
                info,
                "announcements-text200",
              );
              await focus(root.locator(".announcement-card"));
              await page.keyboard.press("Enter");
              const dialog = page.getByRole("dialog").filter({ visible: true });
              await expect(dialog.locator(".detail-body")).toContainText(
                "Synthetic emphasis",
              );
              await measure(
                page,
                dialog,
                [
                  ".el-dialog__title",
                  ".meta-item",
                  ".detail-body",
                  ".detail-body strong",
                ],
                info,
                "announcement-dialog-text200",
              );
              const body = dialog.locator(".detail-body strong");
              await body.scrollIntoViewIfNeeded();
              await expect(body).toBeInViewport({ ratio: 0.5 });
              await page.screenshot({
                path: info.outputPath("announcement-dialog-reading.png"),
                animations: "disabled",
              });
              await focus(dialog.locator(".el-dialog__headerbtn"));
              await page.keyboard.press("Escape");
              await expect(dialog).toBeHidden();
            }
            expect(errors).toEqual([]);
          } finally {
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(requests, null, 2),
            );
            expect(requests.every(({ method }) => method === "GET")).toBe(true);
          }
        });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["me", "notices"])
      for (const mode of ["loading", "empty", "403"])
        test(`mock ${target} state ${mode} text200 ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const state = { mode };
          state.wait = new Promise((resolve) => (state.release = resolve));
          const requests = await install(page, target, false, theme, state);
          const errors = [];
          page.on("pageerror", (error) => errors.push(error.message));
          try {
            await page.goto(`/${target}`);
            const root = page.locator(`.${target}-page`);
            await expect(root).toBeVisible();
            if (target === "me") {
              if (mode === "loading") {
                await expect(root).toHaveAttribute("aria-busy", "true");
                await expect(root.locator(".page-alert")).toHaveCount(0);
                await expect(root.locator(".empty-activity")).toHaveCount(0);
                await expect(root.locator(".card-value").first()).toHaveText(
                  "--h",
                );
                await measure(
                  page,
                  root,
                  [
                    ".user-name",
                    ".card-label",
                    ".card-value",
                    ".section-title",
                  ],
                  info,
                  "me-loading",
                );
                state.mode = "ready";
                state.release();
                await expect(root).toHaveAttribute("aria-busy", "false");
                await expect(root.locator(".activity-item")).toHaveCount(2);
              } else if (mode === "empty") {
                await expect(root).toHaveAttribute("aria-busy", "false");
                await expect(root.locator(".page-alert")).toHaveCount(0);
                await expect(root.locator(".empty-profile")).toHaveCount(2);
                await expect(root.locator(".empty-activity")).toBeVisible();
                await expect(root.locator(".activity-item")).toHaveCount(0);
                await expect(root.locator(".card-value").first()).toHaveText(
                  "--h",
                );
                await measure(
                  page,
                  root,
                  [
                    ".empty-profile strong",
                    ".empty-profile p",
                    ".empty-activity strong",
                    ".empty-activity p",
                    ".empty-state-link",
                  ],
                  info,
                  "me-empty",
                );
                const next = root.locator(".empty-activity a");
                await focus(next);
                await expect(next).toHaveAttribute("href", "/assignments");
              } else {
                await expect(root).toHaveAttribute("aria-busy", "false");
                await expect(root.locator(".page-alert")).toBeVisible();
                await expect(root.locator(".section-warning")).toHaveCount(3);
                await expect(root.locator(".empty-activity")).toHaveCount(0);
                await measure(
                  page,
                  root,
                  [
                    ".page-alert__copy strong",
                    ".page-alert__copy p",
                    ".page-alert__action",
                    ".section-warning__copy strong",
                    ".section-warning__action",
                  ],
                  info,
                  "me-permission",
                );
                state.mode = "ready";
                await focus(root.locator(".page-alert__action").first());
                await page.keyboard.press("Enter");
                await expect(root.locator(".page-alert")).toHaveCount(0);
                await expect(root.locator(".activity-item")).toHaveCount(2);
              }
            } else {
              const main = root.locator(".tab-content");
              if (mode === "loading") {
                await expect(main.locator(".loading-list")).toBeVisible();
                await expect(main.locator(".empty-state")).toHaveCount(0);
                await expect(main.locator(".section-error")).toHaveCount(0);
                await measure(
                  page,
                  root,
                  [
                    ".system-title",
                    ".system-stat-copy strong",
                    ".notices-tabs button",
                    ".notices-toolbar p",
                  ],
                  info,
                  "notices-loading",
                );
                await focus(root.locator(".notices-tabs button").last());
                await page.keyboard.press("Enter");
                await expect(main.locator(".loading-list")).toBeVisible();
                state.mode = "ready";
                state.release();
                await expect(main.locator(".announcement-card")).toHaveCount(1);
                await expect(main.locator(".loading-list")).toHaveCount(0);
              } else if (mode === "empty") {
                await expect(main.locator(".empty-state")).toBeVisible();
                await expect(root.locator(".section-error")).toHaveCount(0);
                await expect(
                  root.locator(".system-stat-copy strong").first(),
                ).toHaveText("0");
                await measure(
                  page,
                  root,
                  [
                    ".empty-state h3",
                    ".empty-state p",
                    ".notices-tabs button",
                    ".side-card-empty",
                  ],
                  info,
                  "notices-empty",
                );
                await focus(root.locator(".notices-tabs button").last());
                await page.keyboard.press("Enter");
                await expect(main.locator(".empty-state")).toBeVisible();
                await expect(main.locator(".announcement-card")).toHaveCount(0);
                await measure(
                  page,
                  main,
                  [".empty-state h3", ".empty-state p"],
                  info,
                  "announcements-empty",
                );
              } else {
                await expect(root.locator(".section-error")).toHaveCount(2);
                await expect(main.locator(".empty-state")).toHaveCount(0);
                await measure(
                  page,
                  root,
                  [
                    ".section-error p",
                    ".section-error .action-link",
                    ".system-stat-copy strong",
                  ],
                  info,
                  "notices-permission",
                );
                state.mode = "ready";
                await focus(main.locator(".section-error .action-link"));
                await page.keyboard.press("Enter");
                await expect(main.locator(".notice-card")).toHaveCount(1);
                await focus(
                  root.locator(
                    ".notices-shell > .notices-main > .section-error .action-link",
                  ),
                );
                await page.keyboard.press("Enter");
                await expect(
                  root.locator(".notices-main > .section-error"),
                ).toHaveCount(0);
                await focus(root.locator(".notices-tabs button").first());
                await page.keyboard.press("Tab");
                await focusedTargetIsVisible(
                  root.locator(".notices-tabs button").last(),
                );
                await page.keyboard.press("Enter");
                await expect(main.locator(".section-error")).toBeVisible();
                await measure(
                  page,
                  main,
                  [".section-error p", ".section-error .action-link"],
                  info,
                  "announcements-permission",
                );
                await focus(main.locator(".section-error .action-link"));
                await page.keyboard.press("Enter");
                await expect(main.locator(".announcement-card")).toHaveCount(1);
              }
            }
            expect(errors).toEqual([]);
          } finally {
            state.release();
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(requests, null, 2),
            );
            expect(requests.every(({ method }) => method === "GET")).toBe(true);
          }
        });
