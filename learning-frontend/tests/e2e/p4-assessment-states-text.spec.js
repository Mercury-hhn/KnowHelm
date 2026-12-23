import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const teacher = {
  id: 9452,
  role: "TEACHER",
  username: "synthetic-assessment-states",
};
const longText =
  "合成教学正文 Synthetic teaching content " +
  "UnbrokenContentForAccessibility".repeat(6);
const course = { id: 1, title: `合成课程 ${longText}` };
const assignment = {
  id: 10,
  title: `合成作业 ${longText}`,
  courseId: 1,
  courseTitle: course.title,
  submissionCount: 1,
  gradedCount: 0,
  ungradedCount: 1,
};
const quiz = {
  id: 10,
  title: `合成测验 ${longText}`,
  courseId: 1,
  status: "PUBLISHED",
  questionCount: 1,
  durationMinutes: 30,
};
const paths = {
  assignments: "/api/assignments/teaching",
  courses: "/api/courses/teaching",
  classes: "/api/classes/teaching",
  submissions: "/api/assignments/10/submissions",
  audits: "/api/assignments/10/audits",
  peer: "/api/assignments/10/peer-review/report",
  task: "/api/assignments/10/peer-review/task",
  quiz: "/api/quizzes/course/1",
  result: "/api/quizzes/10",
  results: "/api/quizzes/10/results",
};
const targets = {
  assignments: {
    route: "/teach/assignments",
    root: ".teach-assignments-page",
    source: "assignments",
    ready: ".assignment-card",
    loading: ".loading-list",
    empty: "暂无待处理作业",
    error: "加载作业列表失败",
    samples: [
      ".page-title",
      ".page-subtitle",
      ".header-btn",
      ".assignment-title",
      ".assignment-meta",
      ".stat-label",
      ".secondary-btn",
    ],
  },
  assignment: {
    route: "/teach/assignments/10",
    root: ".teach-assignment-detail-page",
    source: "submissions",
    ready: ".answer-preview",
    loading: "text=正在加载提交记录…",
    empty: "暂无提交记录",
    error: "数据加载失败",
    samples: [
      ".hero-title",
      ".hero-subtitle",
      ".stat-label",
      ".stat-hint",
      ".answer-preview__text",
      ".audit-filter label",
      ".audit-filter input",
      ".row-action",
    ],
  },
  quiz: {
    route: "/teach/quiz",
    root: ".teach-quiz-page",
    source: "quiz",
    ready: ".quiz-card",
    loading: ".quiz-list .state-tip",
    empty: "当前课程还没有测验",
    error: "测验列表加载失败",
    samples: [
      ".hero-title",
      ".hero-subtitle",
      ".filter-copy strong",
      ".el-select__selected-item span",
      ".quiz-title",
      ".quiz-meta",
      ".row-action",
    ],
  },
  result: {
    route: "/teach/quiz/10",
    root: ".teach-quiz-detail-page",
    source: "result",
    ready: ".question-card",
    loading: ".questions-section .state-tip",
    empty: "暂无题目",
    error: "合成读取失败",
    samples: [
      ".hero-title",
      ".hero-subtitle",
      ".q-content",
      ".q-type",
      ".q-answer",
      ".el-table .cell",
      ".el-table__body .cell",
      ".ghost-btn",
    ],
  },
};

async function setup(page, theme, scenario = {}) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
  await page.route("**/ws/**", (route) => route.abort());
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { ...scenario, calls: [], writes: [], release };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const method = request.method();
    const source = Object.keys(paths).find((key) => paths[key] === path);
    state.calls.push({ path, method, source });
    if (method !== "GET") {
      state.writes.push({ path, method });
      return route.fulfill({ status: 405, body: "Unexpected test mutation" });
    }
    if (path === "/api/auth/profile" || path === "/api/auth/me")
      return fulfillApi(route, teacher);
    if (state.mode === "loading" && source === state.source) await gate;
    if (state.status && source === state.source)
      return route.fulfill({
        status: state.status,
        contentType: "application/json",
        body: JSON.stringify({
          code: state.status,
          msg: "合成读取失败",
          data: null,
        }),
      });
    if (source === "assignments" && Object.hasOwn(state, "metadataPayload"))
      return fulfillApi(route, state.metadataPayload);
    const empty = state.mode === "empty";
    const fixtures = {
      assignments: empty && state.source === "assignments" ? [] : [assignment],
      courses: [course],
      classes: [{ id: 2, name: `合成班级 ${longText}` }],
      submissions: empty
        ? []
        : [
            {
              id: 11,
              userId: 2,
              content: longText,
              score: null,
              createdAt: "2026-11-07T08:00:00",
            },
          ],
      audits: {
        records: empty
          ? []
          : [
              {
                id: 31,
                submissionId: 11,
                action: "SUBMITTED",
                message: longText,
                operatorName: "合成教师",
                createdAt: "2026-11-07T08:00:00",
              },
            ],
      },
      peer: [],
      task: null,
      quiz: empty ? [] : [quiz],
      result: {
        quiz,
        questions: empty
          ? []
          : [
              {
                id: 1,
                type: "SHORT",
                content: longText,
                score: 10,
                answer: longText,
              },
            ],
      },
      results: empty
        ? []
        : [
            {
              attemptId: 20,
              userId: 2,
              status: "PENDING_REVIEW",
              score: 0,
              answers: JSON.stringify({ 1: longText }),
              submittedAt: "2026-11-07T08:00:00",
            },
          ],
    };
    return fulfillApi(route, source ? fixtures[source] : []);
  });
  return state;
}

async function open(page, target) {
  await page.goto(targets[target].route);
  await expect(page.locator(targets[target].root)).toBeVisible();
  if (target === "quiz") {
    await page.locator(".filter-select").click();
    await page.getByRole("option", { name: course.title, exact: true }).click();
  }
}

async function keyboard(control) {
  await control.scrollIntoViewIfNeeded();
  await control.focus();
  await expect(control).toBeFocused();
  expect(
    await control.evaluate((element) => {
      const box = element.getBoundingClientRect();
      const hit = document.elementFromPoint(
        box.left + box.width / 2,
        box.top + box.height / 2,
      );
      return hit === element || element.contains(hit);
    }),
  ).toBe(true);
}

async function capture(page, info, target, theme, label) {
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  const geometry = await page.evaluate((selector) => {
    const root = document.querySelector(selector);
    const heroCopy = root.querySelector(".hero-copy");
    const heroActions = root.querySelector(".hero-actions");
    const lastHeroContent = heroCopy?.lastElementChild;
    const inspect = (element) => {
      const rect = element.getBoundingClientRect();
      return {
        class: element.className,
        width: element.clientWidth,
        scrollWidth: element.scrollWidth,
        left: rect.left,
        right: rect.right,
      };
    };
    return {
      root: inspect(root),
      document: document.documentElement.scrollWidth,
      viewport: window.innerWidth,
      heroActionGap:
        lastHeroContent && heroActions
          ? heroActions.getBoundingClientRect().top -
            lastHeroContent.getBoundingClientRect().bottom
          : null,
      cards: [
        ...root.querySelectorAll(
          ".hero-panel,.page-header,.assignment-card,.quiz-card,.panel,.question-card,.results-section,.questions-section",
        ),
        ...document.querySelectorAll(".el-dialog,.el-message-box"),
      ]
        .filter((element) => element.getClientRects().length)
        .map(inspect),
    };
  }, targets[target].root);
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect
    .soft(geometry.root.scrollWidth)
    .toBeLessThanOrEqual(geometry.root.width + 1);
  if (target === "assignment" && geometry.viewport <= 768)
    expect.soft(geometry.heroActionGap).toBeLessThanOrEqual(48);
  for (const item of geometry.cards) {
    expect
      .soft(item.scrollWidth, item.class)
      .toBeLessThanOrEqual(item.width + 1);
    expect
      .soft(item.right, item.class)
      .toBeLessThanOrEqual(geometry.viewport + 1);
    expect.soft(item.left, item.class).toBeGreaterThanOrEqual(-1);
  }
}

async function fontSizes(page, selectors) {
  const sizes = [];
  for (const selector of selectors) {
    const locator = page.locator(selector).filter({ visible: true }).first();
    await expect(locator, selector).toBeVisible();
    sizes.push({
      selector,
      ...(await locator.evaluate((element) => {
        const style = window.getComputedStyle(element);
        return {
          size: parseFloat(style.fontSize),
          lineHeight: parseFloat(style.lineHeight) || null,
        };
      })),
    });
  }
  return sizes;
}

async function contrast(page, info, target) {
  const measured = await page.locator(targets[target].root).evaluate((root) => {
    const rgb = (value) => value.match(/[\d.]+/g).map(Number);
    const luminance = (color) => {
      const channels = color.map((channel) => {
        const unit = channel / 255;
        return unit <= 0.04045 ? unit / 12.92 : ((unit + 0.055) / 1.055) ** 2.4;
      });
      return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722;
    };
    return [
      ...root.querySelectorAll("h1,.hero-subtitle,.page-subtitle,.q-type"),
    ].map((element) => {
      let node = element;
      let remaining = 1;
      const background = [0, 0, 0];
      while (node && remaining > 0) {
        const color = rgb(window.getComputedStyle(node).backgroundColor);
        const alpha = color[3] ?? 1;
        for (let channel = 0; channel < 3; channel++)
          background[channel] += color[channel] * alpha * remaining;
        remaining *= 1 - alpha;
        node = node.parentElement;
      }
      const foreground = rgb(window.getComputedStyle(element).color);
      for (let channel = 0; channel < 3; channel++) {
        background[channel] += 255 * remaining;
        foreground[channel] =
          foreground[channel] * (foreground[3] ?? 1) +
          background[channel] * (1 - (foreground[3] ?? 1));
      }
      const a = luminance(background),
        b = luminance(foreground.slice(0, 3));
      return {
        class: element.className,
        foreground,
        background,
        contrast: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
      };
    });
  });
  writeFileSync(
    info.outputPath("contrast.json"),
    JSON.stringify(measured, null, 2),
  );
  for (const item of measured)
    expect.soft(item.contrast, item.class).toBeGreaterThanOrEqual(4.5);
}

async function doubleText(page, info, label, selectors) {
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "100%";
  });
  const before = await fontSizes(page, selectors);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  const after = await fontSizes(page, selectors);
  writeFileSync(
    info.outputPath(`${label}-fonts.json`),
    JSON.stringify({ before, after }, null, 2),
  );
  for (let index = 0; index < before.length; index++) {
    expect
      .soft(after[index].size, before[index].selector)
      .toBeGreaterThanOrEqual(before[index].size * 1.99);
    if (
      before[index].selector.includes(".cell") ||
      before[index].selector.includes(".el-message-box__message p") ||
      before[index].selector.includes(".el-message-box__title")
    )
      expect
        .soft(after[index].lineHeight, `${before[index].selector} line height`)
        .toBeGreaterThanOrEqual(after[index].size * 1.25);
  }
}

async function dialogText(page, info, target, theme) {
  let trigger;
  if (target === "assignments") trigger = page.locator(".header-btn").first();
  if (target === "assignment")
    trigger = page.getByRole("button", { name: "评分", exact: true }).first();
  if (target === "quiz")
    trigger = page
      .getByRole("button", { name: "+ 创建测验", exact: true })
      .first();
  if (target === "result")
    trigger = page.getByRole("button", { name: "批阅", exact: true }).first();
  await keyboard(trigger);
  await page.keyboard.press("Enter");
  const dialog = page.getByRole("dialog").or(page.getByRole("alertdialog"));
  await expect(dialog).toBeVisible();
  const selectors =
    target === "result"
      ? [
          ".el-message-box__title",
          ".el-message-box__message p",
          ".el-message-box input",
          ".el-message-box__btns .el-button",
        ]
      : [
          ".el-dialog__title",
          ".el-form-item__label",
          ".el-dialog input",
          ".el-dialog textarea",
          ".el-dialog__footer .el-button",
        ];
  await doubleText(page, info, "dialog", selectors);
  await capture(page, info, target, theme, "dialog-text200");
  if (target === "result") {
    await page.locator(".el-message-box input").fill("8");
    await page.locator(".el-message-box__btns .el-button--primary").click();
    await expect(page.locator(".quiz-review-feedback")).toBeVisible();
    await expect(page.locator(".el-message-box:visible")).toHaveCount(1);
    await doubleText(page, info, "feedback", [
      ".quiz-review-prompt:has(.quiz-review-feedback) .el-message-box__message p",
      ".quiz-review-feedback",
      ".quiz-review-prompt:has(.quiz-review-feedback) .el-message-box__input textarea",
      ".quiz-review-prompt:has(.quiz-review-feedback) .el-message-box__btns .el-button",
    ]);
    await capture(page, info, target, theme, "feedback-text200");
  }
  const cancel = dialog.getByRole("button", { name: /取消|Cancel/ }).first();
  await keyboard(cancel);
  await page.keyboard.press("Escape");
  await expect(dialog).toHaveCount(0);
  if (target === "assignment") {
    await page.locator(".answer-preview").first().click();
    await expect(page.locator(".answer-dialog__content")).toHaveText(longText);
    await doubleText(page, info, "answer", [
      ".answer-dialog__content",
      ".answer-dialog__meta span",
      ".el-dialog__footer .el-button",
    ]);
    await capture(page, info, target, theme, "answer-text200");
    await page.keyboard.press("Escape");
    await expect(dialog).toHaveCount(0);
  }
  if (target === "quiz") {
    await page.getByRole("button", { name: "题目管理", exact: true }).click();
    await expect(page.locator(".question-item")).toBeVisible();
    await doubleText(page, info, "editor", [
      ".question-num",
      ".type-select .el-select__wrapper",
      ".question-content-input textarea",
      ".score-input input",
      ".el-dialog__footer .el-button",
    ]);
    await capture(page, info, target, theme, "editor-text200");
    await page.keyboard.press("Escape");
    await expect(dialog).toHaveCount(0);
    await page.getByRole("button", { name: "查看成绩", exact: true }).click();
    await expect(dialog.locator(".el-table")).toBeVisible();
    await doubleText(page, info, "results", [
      ".el-dialog .el-table .cell",
      ".el-dialog .el-table__body .cell",
      ".el-dialog__footer .el-button",
    ]);
    await capture(page, info, target, theme, "results-text200");
    await page.keyboard.press("Escape");
    await expect(dialog).toHaveCount(0);
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of Object.keys(targets)) {
      const config = targets[target];
      for (const mode of ["loading", "empty", "403", "500"])
        test(`${target} ${mode} ${width} ${theme}`, async ({ page }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const state = await setup(page, theme, {
            source: config.source,
            mode,
            status: Number(mode) || null,
          });
          try {
            await open(page, target);
            if (mode === "loading") {
              await expect(page.locator(config.loading)).toBeVisible();
              await expect(
                page.getByText(config.empty, { exact: true }),
              ).toHaveCount(0);
              if (target === "assignments")
                await expect(page.locator(".summary-pill strong")).toHaveText([
                  "—",
                  "—",
                  "—",
                ]);
              if (target === "assignment")
                await expect(page.locator(".stats-row .stat-value")).toHaveText(
                  ["—", "—", "—"],
                );
              if (target === "result") {
                await expect(page.locator(".hero-subtitle")).toContainText(
                  "— 道题 · — 分钟",
                );
                await expect(page.locator(".questions-section h2")).toHaveText(
                  "题目列表（— 题）",
                );
              }
            } else if (mode === "empty") {
              await expect(
                page.getByText(config.empty, { exact: true }),
              ).toBeVisible();
              if (target === "assignments")
                await expect(page.locator(".summary-pill strong")).toHaveText([
                  "0",
                  "0",
                  "0",
                ]);
              if (target === "assignment")
                await expect(page.locator(".stats-row .stat-value")).toHaveText(
                  ["0", "0", "0"],
                );
            } else {
              await expect(
                page
                  .locator(config.root)
                  .getByText(config.error, { exact: false })
                  .first(),
              ).toBeVisible();
              await expect(
                page.getByText(config.empty, { exact: true }),
              ).toHaveCount(0);
            }
            if (target === "result" && (mode === "403" || mode === "500"))
              await expect(page.locator(".hero-subtitle")).toContainText(
                "— 道题 · — 分钟",
              );
            await capture(page, info, target, theme, mode);
            if (mode === "loading") {
              state.mode = "ready";
              state.release();
              await expect(page.locator(config.ready).first()).toBeVisible();
            } else if (mode !== "empty") {
              const before = state.calls.filter(
                (call) => call.source === config.source,
              ).length;
              state.status = null;
              const retry = page
                .locator(config.root)
                .getByRole("button", { name: /重试/ })
                .first();
              await keyboard(retry);
              await page.keyboard.press("Enter");
              await expect(page.locator(config.ready).first()).toBeVisible();
              expect(
                state.calls.filter((call) => call.source === config.source)
                  .length,
              ).toBe(before + 1);
            }
            expect(state.writes).toEqual([]);
          } finally {
            state.release();
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(state.calls, null, 2),
            );
          }
        });

      test(`${target} text200 ${width} ${theme}`, async ({ page }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme);
        await open(page, target);
        await expect(page.locator(config.ready).first()).toBeVisible();
        await contrast(page, info, target);
        await doubleText(
          page,
          info,
          "page",
          [
            ...config.samples,
            ...(target === "assignment" && width >= 1200
              ? [
                  ".submission-table .cell",
                  ".submission-table .el-table__body .cell",
                ]
              : []),
          ].map((selector) => `${config.root} ${selector}`),
        );
        await capture(page, info, target, theme, "page-text200");
        await dialogText(page, info, target, theme);
        expect(state.writes).toEqual([]);
      });
    }

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["assignments", "quiz"])
      test(`${target} long-options ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme);
        await page.goto(targets[target].route);
        if (target === "assignments")
          await page.locator(".header-btn").first().click();
        const control =
          target === "assignments"
            ? page.getByRole("dialog").locator(".el-select").first()
            : page.locator(".filter-select");
        await control.click();
        const option = page.getByRole("option", {
          name: course.title,
          exact: true,
        });
        await expect(option).toBeVisible();
        const before = await option.evaluate((element) =>
          parseFloat(window.getComputedStyle(element).fontSize),
        );
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        const measured = await option.evaluate((element) => {
          const box = element.getBoundingClientRect();
          return {
            font: parseFloat(window.getComputedStyle(element).fontSize),
            left: box.left,
            right: box.right,
            width: element.clientWidth,
            content: element.scrollWidth,
            viewport: window.innerWidth,
          };
        });
        writeFileSync(
          info.outputPath("option.json"),
          JSON.stringify({ before, ...measured }, null, 2),
        );
        await page.screenshot({
          path: info.outputPath("options.png"),
          fullPage: true,
        });
        expect.soft(measured.font).toBeGreaterThanOrEqual(before * 1.99);
        expect.soft(measured.left).toBeGreaterThanOrEqual(0);
        expect.soft(measured.right).toBeLessThanOrEqual(measured.viewport);
        expect.soft(measured.content).toBeLessThanOrEqual(measured.width + 1);
        const combo = control.getByRole("combobox");
        await keyboard(combo);
        await page.keyboard.press("Escape");
        await expect(option).toBeHidden();
        await page.keyboard.press("Enter");
        await expect(option).toBeVisible();
        await page.keyboard.press("ArrowDown");
        await page.keyboard.press("Enter");
        await expect(option).toBeHidden();
        expect(state.writes).toEqual([]);
      });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const source of ["classes", "audits", "peer", "results", "courses"])
      test(`partial ${source} ${width} ${theme}`, async ({ page }, info) => {
        const target =
          source === "classes"
            ? "assignments"
            : source === "courses"
              ? "quiz"
              : source === "results"
                ? "result"
                : "assignment";
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme, { source, status: 500 });
        if (source === "courses") await page.goto(targets.quiz.route);
        else await open(page, target);
        let scope = page.locator(targets[target].root);
        if (source === "classes") {
          await expect(page.locator(".assignment-card")).toBeVisible();
          await page.locator(".header-btn").first().click();
          scope = page.getByRole("dialog");
          await expect(scope.getByRole("textbox").first()).toBeDisabled();
        } else if (source === "audits" || source === "peer") {
          await expect(page.locator(".answer-preview").first()).toBeVisible();
          scope =
            source === "audits"
              ? page.locator(".content-grid > .panel").last()
              : page.locator(".peer-review-report-panel");
        } else if (source === "results") {
          await expect(page.locator(".question-card")).toBeVisible();
          scope = page.locator(".results-section");
        }
        await expect(scope.getByText(/失败/).first()).toBeVisible();
        if (source === "peer")
          await expect(
            page.getByTestId("peer-review-report-empty"),
          ).toHaveCount(0);
        if (source === "results")
          await expect(scope.getByText("提交记录待产生")).toHaveCount(0);
        if (source === "courses") {
          await expect(page.locator(".course-empty-state")).toHaveCount(0);
          await expect(
            page.getByRole("button", { name: "+ 创建测验", exact: true }),
          ).toBeDisabled();
        }
        await capture(page, info, target, theme, "partial-failed");
        state.status = null;
        const before = state.calls.filter(
          (call) => call.source === source,
        ).length;
        await keyboard(scope.getByRole("button", { name: /重试|刷新/ }).last());
        await page.keyboard.press("Enter");
        await expect(scope.getByText(/失败/)).toHaveCount(0);
        expect(
          state.calls.filter((call) => call.source === source).length,
        ).toBe(before + 1);
        if (source === "classes")
          await expect(scope.getByRole("textbox").first()).toBeEnabled();
        if (source === "peer")
          await expect(
            page.getByTestId("peer-review-report-empty"),
          ).toBeVisible();
        if (source === "results")
          await expect(
            scope.getByRole("button", { name: "批阅", exact: true }),
          ).toBeVisible();
        expect(state.writes).toEqual([]);
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(state.calls, null, 2),
        );
      });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const scenario of [
      "loading",
      "403",
      "503",
      "empty",
      "missing",
      "malformed",
    ])
      test(`metadata ${scenario} ${width} ${theme}`, async ({ page }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const options = { source: "assignments" };
        if (scenario === "loading") options.mode = "loading";
        if (scenario === "403" || scenario === "503")
          options.status = Number(scenario);
        if (scenario === "empty") options.metadataPayload = [];
        if (scenario === "missing")
          options.metadataPayload = [{ ...assignment, id: 20 }];
        if (scenario === "malformed") options.metadataPayload = null;
        const state = await setup(page, theme, options);
        await open(page, "assignment");
        const scope = page.locator(".assignment-meta-status");
        await expect(scope).toBeVisible();
        await expect(page.locator(".hero-subtitle")).toHaveText("—");
        await expect(page.locator(".answer-preview").first()).toBeVisible();
        await expect(page.locator(".hero-title")).toHaveText("作业详情");
        await expect(scope).toHaveAttribute(
          "role",
          ["403", "503", "malformed"].includes(scenario) ? "alert" : "status",
        );
        await expect(scope).toContainText(
          scenario === "loading"
            ? "加载中"
            : scenario === "403"
              ? "没有访问此资源的权限"
              : ["empty", "missing"].includes(scenario)
                ? "暂无数据"
                : "数据加载失败",
        );
        await doubleText(page, info, "metadata", [
          ".assignment-meta-status p",
          ...(scenario === "loading" ? [] : [".assignment-meta-status button"]),
        ]);
        await capture(page, info, "assignment", theme, "metadata-state");
        const before = state.calls.length;
        state.status = null;
        delete state.metadataPayload;
        if (scenario === "loading") {
          await expect(
            page.locator(".hero-actions").getByRole("button", {
              name: "刷新",
              exact: true,
            }),
          ).toBeDisabled();
          state.release();
        } else {
          await keyboard(
            scope.getByRole("button", { name: "重试", exact: true }),
          );
          await page.keyboard.press("Enter");
        }
        await expect(scope).toHaveCount(0);
        await expect(page.locator(".hero-title")).toHaveText(assignment.title);
        await expect(page.locator(".hero-subtitle")).toContainText(
          course.title,
        );
        await expect(page.locator(".answer-preview").first()).toBeVisible();
        expect(state.calls.slice(before).filter((call) => call.source)).toEqual(
          scenario === "loading"
            ? []
            : [
                {
                  path: paths.assignments,
                  method: "GET",
                  source: "assignments",
                },
              ],
        );
        expect(state.writes).toEqual([]);
        writeFileSync(
          info.outputPath("metadata-requests.json"),
          JSON.stringify(state.calls, null, 2),
        );
      });

for (const lateStatus of [200, 503])
  test(`metadata late ${lateStatus} A-B-A keeps current assignment`, async ({
    page,
  }, info) => {
    const state = await setup(page, "light");
    let release;
    const pending = new Promise((resolve) => {
      release = resolve;
    });
    const metadataCalls = [];
    await page.route(`**${paths.assignments}`, async (route) => {
      const index = metadataCalls.length;
      const call = { index, method: route.request().method(), released: false };
      metadataCalls.push(call);
      if (index < 2) await pending;
      if (index === 0 && lateStatus === 503)
        await route.fulfill({
          status: 503,
          contentType: "application/json",
          body: JSON.stringify({
            code: 503,
            msg: "旧作业读取失败",
            data: null,
          }),
        });
      else
        await fulfillApi(route, [
          {
            ...assignment,
            id: index === 1 ? 20 : 10,
            title: index < 2 ? `旧作业 ${index}` : "当前作业",
          },
        ]);
      call.released = true;
    });
    await open(page, "assignment");
    await expect.poll(() => metadataCalls.length).toBe(1);
    const navigate = async (id) => {
      await page.evaluate((value) => {
        window.history.pushState({}, "", `/teach/assignments/${value}`);
        window.dispatchEvent(new window.PopStateEvent("popstate"));
      }, id);
    };
    await navigate(20);
    await expect.poll(() => metadataCalls.length).toBe(2);
    await navigate(10);
    await expect(page.locator(".hero-title")).toHaveText("当前作业");
    release();
    await expect
      .poll(() => metadataCalls.every((call) => call.released))
      .toBe(true);
    await expect(page.locator(".hero-title")).toHaveText("当前作业");
    await expect(page.locator(".assignment-meta-status")).toHaveCount(0);
    expect(state.writes).toEqual([]);
    expect(metadataCalls.map((call) => call.method)).toEqual([
      "GET",
      "GET",
      "GET",
    ]);
    writeFileSync(
      info.outputPath("metadata-route-requests.json"),
      JSON.stringify(metadataCalls, null, 2),
    );
    await capture(page, info, "assignment", "light", "metadata-current-route");
  });
