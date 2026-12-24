import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const teacher = {
  id: 9421,
  username: "synthetic-overview-profile-teacher",
  nickname: "合成教师 Synthetic teacher",
  role: "TEACHER",
};
const longCourse = "合成课程 Synthetic teaching course ".repeat(8);
const longAssignment =
  "待批作业 Synthetic assignment for manual review ".repeat(6);
const profilePath = "/api/profile/teacher";
const alertsPath = `${profilePath}/alerts`;
const overviewSources = [
  "/api/courses/teaching",
  "/api/submissions/pending",
  "/api/stats/teacher/alerts",
  "/api/teach/activity",
];
const pages = [
  {
    name: "overview",
    path: "/teach/overview",
    root: ".teach-overview",
    text: [
      ".hero-kicker span",
      ".page-title",
      ".page-subtitle",
      ".hero-summary__title",
      ".hero-summary__description",
      ".hero-summary__link",
      ".section-title",
      ".priority-callout__copy > strong",
      ".priority-callout__copy > p",
      ".priority-task strong",
      ".priority-task small",
      ".context-card__copy strong",
      ".context-card__copy span",
      ".alert-item p",
      ".timeline-text",
      ".timeline-meta",
      ".state-link",
    ],
  },
  {
    name: "profile",
    path: "/teach/profile",
    root: ".teach-profile-page",
    text: [
      ".page-header h1",
      ".page-header p",
      ".page-header button",
      ".stat-card span",
      ".stat-card strong",
      ".profile-content > p",
      ".profile-content time",
      ".alert-section h2",
      ".alert-section > p",
      ".alert-form label",
      "#completion-threshold",
      "#risk-threshold",
      ".form-actions button",
    ],
  },
];

function dataset(path, empty) {
  if (path === "/api/courses/teaching")
    return empty
      ? []
      : [
          { id: 11, title: longCourse, enrollCount: null },
          { id: 12, title: "合成零人数课程", enrollCount: 0 },
        ];
  if (path === "/api/submissions/pending")
    return empty
      ? []
      : [
          {
            id: 21,
            assignmentId: 31,
            assignmentTitle: longAssignment,
            studentName: "合成学生 Synthetic learner",
            courseName: longCourse,
            submittedAt: "2026-10-31T12:00:00",
          },
        ];
  if (path === "/api/stats/teacher/alerts")
    return {
      alerts: empty
        ? []
        : [
            {
              type: "CUSTOM",
              title: "合成教学提醒 Synthetic alert",
              summary:
                "需人工核对的合成长内容 Synthetic alert details. ".repeat(6),
              occurredAt: "2026-10-31T12:00:00",
            },
          ],
    };
  if (path === "/api/teach/activity")
    return empty
      ? []
      : [
          {
            id: 41,
            title: "合成活动 Synthetic teaching activity ".repeat(4),
            summary: "已确认的合成流水 Synthetic activity description. ".repeat(
              5,
            ),
            timestamp: "2026-10-31T12:00:00",
          },
        ];
  if (path === profilePath)
    return {
      userId: teacher.id,
      totalClasses: 0,
      totalLearners: null,
      activeClassrooms30d: empty ? 0 : 2,
      aiReviewSessions: empty ? 0 : 3,
      updatedAt: empty ? null : "2026-10-31T12:00:00",
    };
  if (path === alertsPath)
    return { completionThreshold: 80, riskThreshold: 30 };
  return [];
}

async function install(page, target, scenario, theme) {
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
  const state = { ...scenario, partialSource: null, release };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const call = { path, method: request.method() };
    calls.push(call);
    if (request.method() !== "GET")
      throw new Error(`Unexpected write in state matrix: ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, teacher);
    const isSource =
      target === "overview"
        ? overviewSources.includes(path)
        : [profilePath, alertsPath].includes(path);
    if (!isSource) return fulfillApi(route, []);
    if (state.mode === "loading") await gate;
    const rejected =
      state.status &&
      (target === "overview"
        ? !state.partialSource || path === state.partialSource
        : path === (state.source === "profile" ? profilePath : alertsPath));
    call.status = rejected ? state.status : 200;
    if (rejected)
      return route.fulfill({
        status: state.status,
        contentType: "application/json",
        body: JSON.stringify({
          code: state.status,
          msg: state.status === 403 ? "无权读取合成教师资料" : "合成读取失败",
          data: null,
        }),
      });
    return fulfillApi(route, dataset(path, state.mode === "empty"));
  });
  return { calls, state };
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

async function capture(page, root, info, label, theme) {
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  const geometry = await root.evaluate((element) => ({
    content: element.scrollWidth,
    column: element.clientWidth,
    document: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
    theme: document.documentElement.dataset.theme,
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

async function ready(root, target) {
  if (target.name === "overview") {
    await expect(root.locator(".context-card")).toHaveCount(2);
    await expect(root.locator(".priority-task strong")).toHaveText([
      "1",
      "1",
      "2",
    ]);
    await expect(
      root.locator(".context-card__copy span").first(),
    ).toContainText("—");
    await expect(root.locator(".context-card__copy span").last()).toContainText(
      "0",
    );
    await expect(root.locator(".guided-empty--error")).toHaveCount(0);
  } else {
    await expect(root.locator(".stat-card strong")).toHaveText([
      "0",
      "—",
      "2",
      "3",
    ]);
    await expect(root.locator("#completion-threshold")).toHaveValue("80");
    await expect(root.locator("#risk-threshold")).toHaveValue("30");
    await expect(root.locator("[role=alert]")).toHaveCount(0);
  }
}

const overviewStates = [
  { name: "loading", mode: "loading" },
  { name: "empty", mode: "empty" },
  { name: "403", mode: "ready", status: 403 },
  { name: "500", mode: "ready", status: 500 },
];
const profileStates = [
  { name: "loading", mode: "loading" },
  { name: "empty", mode: "empty" },
  ...["profile", "alerts"].flatMap((source) =>
    [403, 500].map((status) => ({
      name: `${source}-${status}`,
      mode: "ready",
      source,
      status,
    })),
  ),
];

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of pages) {
      for (const scenario of target.name === "overview"
        ? overviewStates
        : profileStates) {
        test(`mock ${target.name} ${scenario.name} ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const { calls, state } = await install(
            page,
            target.name,
            scenario,
            theme,
          );
          try {
            await page.goto(target.path);
            const root = page.locator(target.root);
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            if (target.name === "profile") {
              await expect(page.locator(".role-shell__title")).toHaveText(
                "教师画像",
              );
              await expect(
                page.locator(".el-breadcrumb__item").last(),
              ).toContainText("教师画像");
            }
            if (target.name === "overview") {
              if (scenario.mode === "loading") {
                await expect(
                  root.locator(".loading-state[role=status]"),
                ).toBeVisible();
                await expect(
                  root.locator(".hero-summary__title"),
                ).toContainText(/加载/);
                await expect(root.locator(".guided-empty")).toHaveCount(0);
              } else if (scenario.mode === "empty") {
                await expect(root.locator(".guided-empty")).toHaveCount(4);
                await expect(root.locator(".guided-empty--error")).toHaveCount(
                  0,
                );
                await expect(root.locator(".hero-summary__title")).toHaveText(
                  "已加载列表中暂无待办",
                );
              } else {
                await expect(root.locator(".hero-alert")).toBeVisible();
                await expect(root.locator(".guided-empty--error")).toHaveCount(
                  4,
                );
                await expect(
                  root.locator(".hero-summary__title"),
                ).not.toContainText("已加载列表中暂无待办");
              }
              await expect(
                root.locator(".context-card, .priority-task"),
              ).toHaveCount(0);
            } else if (scenario.mode === "loading") {
              await expect(
                root.locator(":scope > [role=status]"),
              ).toBeVisible();
              await expect(
                root.locator(".alert-section > [role=status]"),
              ).toBeVisible();
              await expect(root.locator(".stat-card, .alert-form")).toHaveCount(
                0,
              );
              await expect(root.locator(".page-header button")).toBeDisabled();
            } else if (scenario.mode === "empty") {
              await expect(root.locator(".stat-card strong")).toHaveText([
                "0",
                "—",
                "0",
                "0",
              ]);
              await expect(root.locator(".profile-content time")).toHaveText(
                "—",
              );
              await expect(root.locator("#completion-threshold")).toHaveValue(
                "80",
              );
              await expect(root.locator("[role=alert]")).toHaveCount(0);
              await expect(
                root.locator(".alert-form button[type=submit]"),
              ).toBeDisabled();
            } else if (scenario.source === "profile") {
              await expect(
                root.locator(":scope > .error-state[role=alert]"),
              ).toBeVisible();
              await expect(root.locator(".stat-card")).toHaveCount(0);
              await expect(root.locator("#completion-threshold")).toHaveValue(
                "80",
              );
              await expect(
                root.locator(".alert-section [role=alert]"),
              ).toHaveCount(0);
            } else {
              await expect(
                root.locator(".alert-section > .error-state[role=alert]"),
              ).toBeVisible();
              await expect(root.locator(".stat-card strong")).toHaveText([
                "0",
                "—",
                "2",
                "3",
              ]);
              await expect(root.locator(".alert-form")).toHaveCount(0);
              await expect(
                root.locator(":scope > .error-state[role=alert]"),
              ).toHaveCount(0);
            }
            await capture(page, root, info, "initial-state", theme);
            if (scenario.mode !== "empty") {
              state.mode = "ready";
              state.status = null;
              if (scenario.mode === "loading") state.release();
              else {
                const retry = root.locator(
                  target.name === "overview"
                    ? ".hero-alert__action"
                    : scenario.source === "profile"
                      ? ":scope > .error-state[role=alert] button"
                      : ".alert-section > .error-state[role=alert] button",
                );
                await reachable(retry);
                await page.keyboard.press("Enter");
              }
              await ready(root, target);
              await capture(page, root, info, "recovered-state", theme);
            }
            if (target.name === "overview" && scenario.status) {
              state.status = scenario.status;
              state.partialSource = "/api/courses/teaching";
              await page.reload();
              await expect(root.locator(".guided-empty--error")).toHaveCount(1);
              await expect(root.locator(".priority-task strong")).toHaveText([
                "1",
                "1",
                "—",
              ]);
              await expect(root.locator(".alert-item")).toHaveCount(1);
              await expect(root.locator(".timeline-item")).toHaveCount(1);
              await expect(root.locator(".context-card")).toHaveCount(0);
              await capture(page, root, info, "partial-failure", theme);
              state.status = null;
              await reachable(root.locator(".hero-alert__action"));
              await page.keyboard.press("Enter");
              await ready(root, target);
            }
            expect(calls.every(({ method }) => method === "GET")).toBe(true);
            if (scenario.status)
              expect(
                calls.some(({ status }) => status === scenario.status),
              ).toBe(true);
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(calls, null, 2),
            );
          } finally {
            state.release();
          }
        });
      }

      test(`mock ${target.name} text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1100 });
        const { calls } = await install(
          page,
          target.name,
          { mode: "ready" },
          theme,
        );
        await page.goto(target.path);
        const root = page.locator(target.root);
        await ready(root, target);
        await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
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
        await capture(page, root, info, "text200", theme);
        if (target.name === "overview") {
          const action = root.locator(".priority-callout .state-link");
          await expect(action).toHaveAttribute("href", "/teach/assignments/31");
          await reachable(action);
          await page.keyboard.press("Enter");
          await expect(page).toHaveURL(/\/teach\/assignments\/31$/);
        } else {
          const completion = root.locator("#completion-threshold");
          await reachable(completion);
          await completion.fill("71");
          await page.keyboard.press("Tab");
          await expect(root.locator("#risk-threshold")).toBeFocused();
          await expect(
            root.locator(".alert-form button[type=submit]"),
          ).toBeEnabled();
          await reachable(root.locator(".form-actions button[type=button]"));
          await page.keyboard.press("Enter");
          const dialog = page.locator(".el-message-box");
          await expect(dialog).toBeVisible();
          await page.screenshot({
            path: info.outputPath("draft-discard.png"),
            fullPage: true,
            animations: "disabled",
          });
          await page.keyboard.press("Escape");
          await expect(dialog).toBeHidden();
          await expect(completion).toHaveValue("71");
          await expect(
            root.locator(".alert-form button[type=submit]"),
          ).toBeEnabled();
        }
        expect(calls.every(({ method }) => method === "GET")).toBe(true);
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(calls, null, 2),
        );
      });
    }
