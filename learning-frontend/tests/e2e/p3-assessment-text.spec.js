import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { Buffer } from "node:buffer";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const student = { id: 9357, role: "STUDENT", username: "synthetic-text" };
const longText =
  "合成学习正文 Synthetic assessment " +
  "UnbrokenLearningTextForAccessibility".repeat(5);
const assignment = {
  id: 1,
  title: `合成作业 ${longText}`,
  description: longText,
  courseId: 1,
  courseTitle: `合成课程 ${longText}`,
  deadline: "2099-11-07T08:00:00",
  submitted: false,
  graded: false,
};
const task = {
  taskId: 5,
  submissionId: 9,
  assignmentId: 1,
  assignmentTitle: assignment.title,
  content: longText,
  rubric: longText,
  maxScore: 100,
  taskStatus: "OPEN",
  submitted: false,
  status: "PENDING",
  submittedAt: "2026-11-07T08:00:00",
  deadline: "2099-11-07T08:00:00",
};
const quiz = {
  id: 10,
  title: `合成测验 ${longText}`,
  durationMinutes: 60,
  status: "PUBLISHED",
  questionCount: 2,
};
const sources = {
  assignments: "/api/assignments/learning",
  quiz: "/api/quizzes/10",
  tasks: "/api/peer-review/my-tasks",
  submit: "/api/peer-review/my-tasks",
};
const targets = {
  assignments: {
    route: "/assignments",
    root: ".assignments-page",
    ready: ".assignment-row",
    loading: ".loading-box",
    empty: ".assignment-board-card .empty-box",
    error: ".empty-box--error",
    samples: [
      ".student-course-context__title",
      ".snapshot-chip small",
      ".assignment-eyebrow",
      ".filter-pill",
      ".card-course",
      ".card-status",
      ".card-title",
      ".card-desc",
      ".assignment-row__detail strong",
      ".detail-btn",
      ".peer-review-entry",
      ".quiz-chip-title",
      ".quiz-chip-meta",
      ".quiz-chip-btn",
    ],
  },
  quiz: {
    route: "/quiz/10/attempt",
    root: ".quiz-attempt-page",
    ready: ".question-panel",
    loading: ".fullscreen-center",
    empty: ".quiz-state-card",
    error: ".quiz-state-card--error",
    samples: [
      ".quiz-title-bar",
      ".progress-label",
      ".timer",
      ".submit-btn",
      ".question-type-badge",
      ".question-content",
      ".opt-key",
      ".opt-text",
      ".nav-btn",
    ],
  },
  tasks: {
    route: "/peer-reviews",
    root: ".peer-review-tasks-page",
    ready: ".task-card",
    loading: "[data-testid=peer-review-tasks-loading]",
    empty: "[data-testid=peer-review-empty-pending]",
    error: "[data-testid=peer-review-tasks-error]",
    samples: [
      ".page-header h2",
      ".subtitle",
      ".el-tabs__item",
      ".task-title",
      ".el-tag",
      ".info-row .label",
      ".info-row .value",
      ".task-action-label",
    ],
  },
  submit: {
    route: "/peer-reviews/5/submit?submissionId=9",
    root: ".peer-review-submit-page",
    ready: ".review-form",
    loading: ".loading-card",
    empty: "[data-testid=peer-review-submit-empty]",
    error: "[data-testid=peer-review-submit-error]",
    samples: [
      ".el-page-header__title",
      ".el-page-header__content",
      ".card-header",
      ".info-item .label",
      ".info-item .value",
      ".content-text",
      ".rubric-panel h4",
      ".rubric-panel p",
      ".el-form-item__label",
      ".score-control__output",
      ".score-control__limit",
      ".score-control__hint",
      ".quick-score-btn__label",
      ".quick-score-btn__value",
      ".el-textarea__inner",
      ".el-input__count",
      ".el-button",
    ],
  },
};

async function setup(page, theme, target, mode = "ready") {
  await seedSession(page, student);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ colorScheme: theme, reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { mode, release, calls: [], writes: [] };
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();
    state.calls.push({ path, method });
    if (method !== "GET") {
      state.writes.push({ path, method });
      return route.fulfill({ status: 405, body: "Unexpected test mutation" });
    }
    if (path === "/api/auth/profile" || path === "/api/auth/me")
      return fulfillApi(route, student);
    if (path === sources[target]) {
      if (state.mode === "loading") await gate;
      if (state.mode === "403" || state.mode === "503")
        return route.fulfill({
          status: Number(state.mode),
          contentType: "application/json",
          body: JSON.stringify({
            code: Number(state.mode),
            msg: "合成读取失败",
            data: null,
          }),
        });
    }
    const empty = state.mode === "empty";
    if (path === sources.assignments)
      return fulfillApi(
        route,
        empty
          ? []
          : [
              assignment,
              {
                ...assignment,
                id: 2,
                title: `已批改 ${longText}`,
                submitted: true,
                graded: true,
                score: 88,
                content: longText,
                aiComment: longText,
                gradedAt: "2026-11-07T08:00:00",
              },
            ],
      );
    if (path === sources.tasks)
      return fulfillApi(
        route,
        empty
          ? []
          : [
              {
                ...task,
                taskStatus: state.mode === "closed" ? "CLOSED" : "OPEN",
                submitted: state.mode === "submitted",
                score: 80,
                comment: state.mode === "submitted" ? longText : null,
              },
              {
                ...task,
                taskId: 6,
                submissionId: 10,
                submitted: true,
                status: "COMPLETED",
                score: 90,
                comment: longText,
              },
            ],
      );
    if (path === "/api/quizzes/course/1") return fulfillApi(route, [quiz]);
    if (path === sources.quiz)
      return fulfillApi(route, {
        quiz,
        questions: empty
          ? []
          : [
              {
                id: 1,
                type: "SINGLE",
                content: longText,
                options: JSON.stringify([longText, "第二个合成选项"]),
              },
              { id: 2, type: "SHORT", content: longText },
            ],
      });
    if (path === "/api/quizzes/10/attempt")
      return fulfillApi(route, {
        status:
          state.mode === "pending"
            ? "PENDING_REVIEW"
            : state.mode === "graded"
              ? "SUBMITTED"
              : "IN_PROGRESS",
        remainingSeconds: 3600,
        score: 88,
        feedback: longText,
      });
    return fulfillApi(route, []);
  });
  return state;
}

async function keyboard(control) {
  await control.scrollIntoViewIfNeeded();
  await control.focus();
  await expect(control).toBeFocused();
  expect(
    await control.evaluate((element) => {
      const rect = element.getBoundingClientRect();
      const hit = document.elementFromPoint(
        rect.left + rect.width / 2,
        rect.top + rect.height / 2,
      );
      return hit === element || element.contains(hit);
    }),
  ).toBe(true);
}

async function doubleText(page, info, label, selectors) {
  const measure = async () => {
    const result = [];
    for (const selector of selectors) {
      const locator = page.locator(selector).filter({ visible: true }).first();
      await expect(locator, selector).toBeVisible();
      result.push({
        selector,
        ...(await locator.evaluate((element) => {
          const style = window.getComputedStyle(element);
          return {
            font: parseFloat(style.fontSize),
            lineHeight: parseFloat(style.lineHeight) || null,
          };
        })),
      });
    }
    return result;
  };
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "100%";
  });
  const before = await measure();
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  const after = await measure();
  writeFileSync(
    info.outputPath(`${label}-fonts.json`),
    JSON.stringify({ before, after }, null, 2),
  );
  for (let index = 0; index < before.length; index++)
    expect
      .soft(after[index].font, `${label} ${before[index].selector}`)
      .toBeGreaterThanOrEqual(before[index].font * 1.99);
}

async function capture(page, info, target, theme, label) {
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  const geometry = await page.locator(targets[target].root).evaluate((root) => {
    const measure = (element) => {
      const box = element.getBoundingClientRect();
      return {
        class: element.className,
        width: element.clientWidth,
        scroll: element.scrollWidth,
        height: element.clientHeight,
        scrollHeight: element.scrollHeight,
        left: box.left,
        right: box.right,
      };
    };
    const visible = (element) => element.getClientRects().length;
    return {
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
      root: measure(root),
      cards: [
        ...root.querySelectorAll(
          ".student-course-context,.system-card,.assignment-row,.snapshot-chip,.quiz-chip,.quiz-header,.question-panel,.option-item,.nav-footer,.quiz-state-card,.result-feedback,.el-card,.tasks-tabs,.el-tabs__nav-wrap,.quick-score-grid,.score-control,.info-grid",
        ),
        ...document.querySelectorAll(".el-dialog,.el-message-box"),
      ]
        .filter(visible)
        .map(measure),
      controls: [
        ...root.querySelectorAll(
          ".el-button,.detail-btn,.filter-pill,.submit-btn,.nav-btn,.quick-score-btn,.el-tabs__item",
        ),
        ...document.querySelectorAll(
          ".el-dialog button,.el-message-box button",
        ),
      ]
        .filter(visible)
        .map(measure),
    };
  });
  writeFileSync(
    info.outputPath(`${label}-geometry.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  await page.screenshot({
    path: info.outputPath(`${label}-viewport.png`),
    animations: "disabled",
  });
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect
    .soft(geometry.root.scroll)
    .toBeLessThanOrEqual(geometry.root.width + 1);
  for (const card of geometry.cards) {
    expect.soft(card.scroll, card.class).toBeLessThanOrEqual(card.width + 1);
    expect.soft(card.left, card.class).toBeGreaterThanOrEqual(-1);
    expect
      .soft(card.right, card.class)
      .toBeLessThanOrEqual(geometry.viewport + 1);
  }
  for (const control of geometry.controls) {
    expect
      .soft(control.scroll, `${control.class} text width`)
      .toBeLessThanOrEqual(control.width + 1);
    expect
      .soft(control.scrollHeight, `${control.class} text height`)
      .toBeLessThanOrEqual(control.height + 1);
  }
}

async function messageBox(page, info, target, theme, label) {
  const dialog = page.locator(".el-message-box:visible");
  await expect(dialog).toHaveCount(1);
  await doubleText(page, info, label, [
    ".el-message-box__title",
    ".el-message-box__message p",
    ".el-message-box__btns .el-button",
  ]);
  await capture(page, info, target, theme, label);
  await keyboard(dialog.locator(".el-message-box__btns .el-button").first());
  await page.keyboard.press("Enter");
  await expect(dialog).toHaveCount(0);
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const [target, config] of Object.entries(targets)) {
      test(`${target} text200 ${width} ${theme}`, async ({ page }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme, target);
        await page.goto(config.route);
        await expect(page.locator(config.ready).first()).toBeVisible();
        await doubleText(
          page,
          info,
          "page",
          config.samples.map((selector) => `${config.root} ${selector}`),
        );
        await capture(page, info, target, theme, "page");
        if (target === "assignments") {
          await page
            .locator(".filter-pill")
            .filter({ hasText: "全部" })
            .click();
          const feedback = page
            .locator(".assignment-row")
            .filter({ hasText: "已批改" })
            .getByRole("button", { name: "查看提交与反馈", exact: true });
          await keyboard(feedback);
          await page.keyboard.press("Enter");
          await expect(page.getByRole("dialog")).toBeVisible();
          await doubleText(page, info, "feedback", [
            ".assignment-dialog .el-dialog__title",
            ".assignment-feedback h3",
            ".assignment-feedback h4",
            ".assignment-feedback__text",
            ".assignment-feedback__status",
            ".assignment-feedback__date",
            ".assignment-dialog .el-dialog__footer .el-button",
          ]);
          await capture(page, info, target, theme, "feedback");
          await page
            .getByRole("dialog")
            .getByRole("button", { name: "关闭", exact: true })
            .click();
          await expect(page.getByRole("dialog")).toHaveCount(0);
          const open = page
            .locator(".assignment-row")
            .first()
            .getByRole("button", { name: "打开提交流程", exact: true });
          await keyboard(open);
          await page.keyboard.press("Enter");
          const dialog = page.getByRole("dialog");
          await expect(dialog).toBeVisible();
          await dialog.locator("textarea").fill(longText);
          await dialog.locator("input[type=file]").setInputFiles({
            name: `合成附件${"LongName".repeat(12)}.txt`,
            mimeType: "text/plain",
            buffer: Buffer.from(longText),
          });
          await doubleText(page, info, "submission", [
            ".assignment-dialog .el-dialog__title",
            ".assignment-dialog .el-form-item__label",
            ".assignment-dialog textarea",
            ".attachment-picker__button",
            ".file-name",
            ".assignment-dialog .el-dialog__footer .el-button",
          ]);
          await capture(page, info, target, theme, "submission");
          await keyboard(
            dialog.getByRole("button", { name: "取消", exact: true }),
          );
          await page.keyboard.press("Enter");
          await messageBox(page, info, target, theme, "discard-cancel");
          await expect(dialog.locator("textarea")).toHaveValue(longText);
        }
        if (target === "quiz") {
          const radio = page.getByRole("radio").first();
          await keyboard(radio);
          await page.keyboard.press("ArrowDown");
          await expect(page.getByRole("radio").nth(1)).toHaveAttribute(
            "aria-checked",
            "true",
          );
          await page
            .getByRole("button", { name: "下一题 →", exact: true })
            .click();
          await page.locator("textarea").fill(longText);
          await doubleText(page, info, "short-answer", [
            ".question-content",
            ".short-answer textarea",
            ".nav-footer .nav-btn",
          ]);
          await capture(page, info, target, theme, "short-answer");
          await keyboard(page.locator(".submit-btn"));
          await page.keyboard.press("Enter");
          await messageBox(page, info, target, theme, "quiz-confirm-cancel");
          await expect(page.locator("textarea")).toHaveValue(longText);
        }
        if (target === "tasks") {
          await keyboard(
            page.getByRole("tab", { name: "待互评", exact: true }),
          );
          await page.keyboard.press("ArrowRight");
          await expect(
            page.getByRole("tab", { name: "已提交或已关闭", exact: true }),
          ).toBeFocused();
          await expect(page.locator(".task-card.completed")).toBeVisible();
          await doubleText(page, info, "completed", [
            ".task-card.completed .task-title",
            ".task-card.completed .info-row:last-child .value",
            ".task-card.completed .el-tag",
          ]);
          await capture(page, info, target, theme, "completed");
          await page.getByRole("tab", { name: "待互评", exact: true }).click();
          await keyboard(
            page.getByRole("link", {
              name: `开始互评：${task.assignmentTitle}`,
              exact: true,
            }),
          );
          await page.keyboard.press("Enter");
          await expect(page).toHaveURL(
            /\/peer-reviews\/5\/submit\?submissionId=9$/,
          );
        }
        if (target === "submit") {
          const slider = page.getByRole("slider");
          await keyboard(slider);
          await page.keyboard.press("ArrowRight");
          await expect(page.locator(".score-control__output")).toContainText(
            "85",
          );
          await page.locator("textarea").fill(longText);
          await keyboard(
            page.getByRole("button", { name: "提交互评", exact: true }),
          );
          await page.keyboard.press("Enter");
          await messageBox(page, info, target, theme, "peer-confirm-cancel");
          await expect(page.locator("textarea")).toHaveValue(longText);
        }
        expect(state.writes).toEqual([]);
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(state.calls, null, 2),
        );
      });

      for (const mode of ["loading", "empty", "403", "503"])
        test(`${target} ${mode} ${width} ${theme}`, async ({ page }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const state = await setup(page, theme, target, mode);
          await page.goto(config.route);
          const selector =
            config[mode === "403" || mode === "503" ? "error" : mode];
          await expect(page.locator(selector).first()).toBeVisible();
          const samples =
            mode === "loading" && target === "submit"
              ? [".el-page-header__content"]
              : [
                  mode === "loading" && target === "tasks"
                    ? `${selector} span`
                    : mode === "loading" && target === "assignments"
                      ? selector
                      : `${selector} p`,
                ];
          if (mode === "empty" && target === "assignments")
            samples[0] = selector;
          if (["403", "503"].includes(mode)) samples.push(`${selector} button`);
          await doubleText(page, info, mode, samples);
          await capture(page, info, target, theme, mode);
          state.mode = "ready";
          if (mode === "loading") state.release();
          else if (["403", "503"].includes(mode)) {
            await expect(page.locator(".el-message")).toHaveCount(0);
            const retry = page
              .locator(selector)
              .getByRole("button", { name: /重试/ })
              .first();
            await keyboard(retry);
            await page.keyboard.press("Enter");
          } else await page.reload();
          await expect(page.locator(config.ready).first()).toBeVisible();
          expect(state.writes).toEqual([]);
          writeFileSync(
            info.outputPath("requests.json"),
            JSON.stringify(state.calls, null, 2),
          );
        });
    }

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const [target, mode] of [
      ["quiz", "pending"],
      ["quiz", "graded"],
      ["submit", "closed"],
      ["submit", "submitted"],
    ])
      test(`${target} ${mode} text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme, target, mode);
        await page.goto(targets[target].route);
        const selectors =
          target === "quiz"
            ? [
                ".result-panel h1",
                ".result-score",
                ".result-score strong",
                ".result-hint",
                ".result-panel .primary-btn",
                ...(mode === "graded"
                  ? [".result-feedback h2", ".result-feedback p"]
                  : []),
              ]
            : [
                ".peer-state",
                ".content-text",
                ".review-form textarea",
                ".quick-score-btn__label",
                ".review-form .el-button",
              ];
        await doubleText(page, info, mode, selectors);
        await capture(page, info, target, theme, mode);
        if (target === "submit")
          await expect(page.locator("textarea")).toBeDisabled();
        if (mode === "pending")
          await expect(page.locator(".result-score strong")).toHaveText(
            "待批改",
          );
        expect(state.writes).toEqual([]);
      });
