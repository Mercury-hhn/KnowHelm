import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const teacher = {
  id: 9451,
  username: "synthetic-question-access-teacher",
  nickname: "合成题目教师",
  role: "TEACHER",
};
const coursesPath = "/api/courses/teaching";
const sectionsPath = "/api/sections";
const generatePath = "/api/ai/quiz/generate";
const shortSection = "合成章节 Synthetic section";
const longSection = "合成长章节 Synthetic accessible section ".repeat(5);
const longCourse = "合成长课程 Synthetic teaching course ".repeat(8);
const generateButton = (page) => page.locator(".primary-action").first();
const saveButton = (page) => page.locator(".draft-handoff__form .el-button");

function generated(empty = false) {
  return {
    mock: false,
    requested: 5,
    generated: empty ? 0 : 1,
    validated: true,
    passRate: null,
    durationMs: null,
    questions: empty
      ? []
      : [
          {
            type: "choice",
            difficulty: "medium",
            stem: "需要人工复核的合成题目 Synthetic question for review. ".repeat(
              5,
            ),
            options: [
              "合成选项 A Synthetic option for manual inspection. ".repeat(3),
              "合成选项 B Synthetic alternative. ".repeat(3),
            ],
            answer: 1,
          },
        ],
  };
}

async function setup(page, scenario, theme) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = {
    ...scenario,
    calls: [],
    unexpectedWrites: [],
    explicitGenerations: 0,
    release,
  };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const method = request.method();
    const call = { path, method, query: Object.fromEntries(url.searchParams) };
    state.calls.push(call);
    if (method !== "GET") {
      const posts = state.calls.filter((item) => item.method !== "GET");
      if (
        method !== "POST" ||
        path !== generatePath ||
        posts.length > state.explicitGenerations
      ) {
        state.unexpectedWrites.push(call);
        return route.fulfill({
          status: 405,
          contentType: "application/json",
          body: JSON.stringify({ code: 405, data: null }),
        });
      }
      call.body = request.postDataJSON();
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, teacher);
    const source =
      path === coursesPath
        ? "courses"
        : path === sectionsPath
          ? "sections"
          : path === generatePath
            ? "generate"
            : null;
    if (!source) return fulfillApi(route, []);
    if (
      (state.mode === "loading" && source !== "generate") ||
      (state.mode === "generating" && source === "generate")
    )
      await gate;
    call.status = state.source === source && state.status ? state.status : 200;
    if (call.status !== 200)
      return route.fulfill({
        status: call.status,
        contentType: "application/json",
        body: JSON.stringify({
          code: call.status,
          msg: call.status === 403 ? "无权读取合成资料" : "合成服务失败",
          data: null,
        }),
      });
    if (source === "courses")
      return fulfillApi(
        route,
        state.mode === "no-courses"
          ? []
          : [
              {
                id: 10,
                title: state.longOptions ? longCourse : "合成课程",
              },
            ],
      );
    if (source === "sections")
      return fulfillApi(route, {
        records:
          state.mode === "no-sections"
            ? []
            : [
                {
                  id: 77,
                  courseId: 10,
                  title: state.longOptions ? longSection : shortSection,
                },
              ],
      });
    return fulfillApi(route, generated(state.mode === "zero"));
  });
  return state;
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  const hit = await control.evaluate((element) => {
    const box = element.getBoundingClientRect();
    const target = document.elementFromPoint(
      box.left + box.width / 2,
      box.top + box.height / 2,
    );
    return element === target || element.contains(target);
  });
  expect.soft(hit, "control center receives pointer input").toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function capture(page, info, label, theme) {
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  const geometry = await page
    .locator(".question-generator")
    .evaluate((root) => {
      const inspect = (element) => ({
        selector: element.className,
        content: element.scrollWidth,
        column: element.clientWidth,
        right: element.getBoundingClientRect().right,
      });
      return {
        root: inspect(root),
        document: document.documentElement.scrollWidth,
        viewport: window.innerWidth,
        theme: document.documentElement.dataset.theme,
        cards: [
          ...root.querySelectorAll(
            ".studio-hero, .metric-card, .mode-card, .config-panel, .evidence-panel, .review-panel, .draft-handoff, .question-item, .scope-card, .primary-action",
          ),
        ]
          .filter((element) => element.getClientRects().length)
          .map(inspect),
      };
    });
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect
    .soft(geometry.root.content)
    .toBeLessThanOrEqual(geometry.root.column + 1);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  for (const card of geometry.cards) {
    expect
      .soft(card.content, card.selector)
      .toBeLessThanOrEqual(card.column + 1);
    expect
      .soft(card.right, card.selector)
      .toBeLessThanOrEqual(geometry.viewport + 1);
  }
}

function requests(state, info) {
  writeFileSync(
    info.outputPath("requests.json"),
    JSON.stringify(state.calls, null, 2),
  );
  expect(state.unexpectedWrites).toEqual([]);
  const writes = state.calls.filter(({ method }) => method !== "GET");
  expect(writes).toHaveLength(state.explicitGenerations);
  for (const call of writes) {
    expect(call.path).toBe(generatePath);
    expect(call.body).toEqual({
      sectionId: 77,
      types: ["choice", "truefalse", "blank", "short"],
      count: 5,
      difficulty: "medium",
      autoValidate: true,
    });
  }
  for (const call of state.calls.filter(({ path }) => path === sectionsPath))
    expect(call.query).toEqual({ page: "1", size: "100" });
}

async function selectSection(page, state) {
  await page.locator(".section-select").click();
  await page
    .getByRole("option", {
      name: state.longOptions ? longSection : shortSection,
      exact: true,
    })
    .click();
}

async function generate(page, state) {
  expect(state.calls.filter(({ method }) => method !== "GET")).toHaveLength(
    state.explicitGenerations,
  );
  state.explicitGenerations++;
  await reachable(generateButton(page));
  await page.keyboard.press("Enter");
  await expect
    .poll(() => state.calls.filter(({ path }) => path === generatePath).length)
    .toBe(state.explicitGenerations);
}

async function preview(page) {
  await expect(page.locator(".question-item")).toHaveCount(1);
  await expect(page.locator(".draft-handoff__form")).toBeVisible();
  await expect(page.locator(".draft-handoff__saved")).toHaveCount(0);
  await expect(page.locator(".results-stats")).toContainText("—");
  await expect(page.locator(".stop-generation")).toHaveCount(0);
  await expect(generateButton(page)).toBeEnabled();
}

const scenarios = [
  { name: "loading", mode: "loading" },
  { name: "no-courses", mode: "no-courses" },
  { name: "no-sections", mode: "no-sections" },
  { name: "generating", mode: "generating" },
  ...["courses", "sections", "generate"].flatMap((source) =>
    [403, 500].map((status) => ({
      name: `${source}-${status}`,
      source,
      status,
    })),
  ),
  { name: "zero", mode: "zero" },
];

const textSelectors = [
  ".hero-eyebrow",
  ".hero-copy h2",
  ".hero-copy p",
  ".metric-card strong",
  ".metric-card span",
  ".scope-note",
  ".mode-card strong",
  ".mode-card small",
  ".panel-kicker",
  ".panel-header h3",
  ".generator-form .el-form-item__label",
  ".section-select .el-select__selected-item:visible",
  ".count-input .el-input__inner",
  ".el-radio-button__inner",
  ".el-checkbox-button__inner",
  ".validate-switch > span",
  ".primary-action > span",
  ".evidence-desc",
  ".scope-card span",
  ".scope-card strong",
  ".quality-item span",
  ".results-header h3",
  ".results-stats .el-tag",
  ".draft-handoff h4",
  ".draft-handoff p",
  ".draft-handoff__form .el-form-item__label",
  ".draft-handoff__form .el-input__inner",
  ".draft-handoff__form .el-button > span",
  ".q-num",
  ".q-text",
  ".option-item",
  ".question-trust__status span",
  ".question-trust__status strong",
  ".q-answer",
  ".question-actions .el-button > span",
];

async function fontSizes(page) {
  return Promise.all(
    textSelectors.map(async (selector) => {
      const node = page.locator(`.question-generator ${selector}`).first();
      await expect(node).toBeVisible();
      return node.evaluate((element) =>
        parseFloat(window.getComputedStyle(element).fontSize),
      );
    }),
  );
}

async function optionGeometry(page, option, info, label) {
  await expect(option).toBeVisible();
  let previous;
  await expect
    .poll(
      async () => {
        const current = await option.evaluate((element) => {
          const popup = element.closest(".el-popper");
          const box = popup.getBoundingClientRect();
          return JSON.stringify({
            x: box.x,
            y: box.y,
            width: box.width,
            height: box.height,
            opacity: window.getComputedStyle(popup).opacity,
          });
        });
        const stable =
          current === previous && JSON.parse(current).opacity === "1";
        previous = current;
        return stable;
      },
      { intervals: [50, 100] },
    )
    .toBe(true);
  const measurement = await option.evaluate((element) => {
    const popup = element.closest(".el-popper");
    const rect = popup.getBoundingClientRect();
    const style = window.getComputedStyle(element);
    const rgb = (value) => value.match(/[\d.]+/g).map(Number);
    const foreground = rgb(style.color);
    const background = rgb(style.backgroundColor);
    const luminance = (color) => {
      const values = color.slice(0, 3).map((channel) => {
        const value = channel / 255;
        return value <= 0.04045
          ? value / 12.92
          : ((value + 0.055) / 1.055) ** 2.4;
      });
      return values[0] * 0.2126 + values[1] * 0.7152 + values[2] * 0.0722;
    };
    const foregroundLuminance = luminance(foreground);
    const backgroundLuminance = luminance(background);
    const opaque = (color) => color.length === 3 || color[3] === 1;
    return {
      font: parseFloat(style.fontSize),
      content: element.scrollWidth,
      column: element.clientWidth,
      contentHeight: element.scrollHeight,
      height: element.clientHeight,
      color: style.color,
      background: style.backgroundColor,
      selected: element.classList.contains("is-selected"),
      contrast:
        opaque(foreground) && opaque(background)
          ? (Math.max(foregroundLuminance, backgroundLuminance) + 0.05) /
            (Math.min(foregroundLuminance, backgroundLuminance) + 0.05)
          : null,
      popup: { left: rect.left, right: rect.right, width: rect.width },
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
    };
  });
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(measurement, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect.soft(measurement.popup.left, label).toBeGreaterThanOrEqual(-1);
  expect
    .soft(measurement.popup.right, label)
    .toBeLessThanOrEqual(measurement.viewport + 1);
  expect
    .soft(measurement.content, label)
    .toBeLessThanOrEqual(measurement.column + 1);
  expect
    .soft(measurement.contentHeight, label)
    .toBeLessThanOrEqual(measurement.height + 1);
  expect
    .soft(measurement.document, label)
    .toBeLessThanOrEqual(measurement.viewport + 1);
  if (measurement.selected)
    expect
      .soft(measurement.contrast, `${label} selected contrast`)
      .toBeGreaterThanOrEqual(4.5);
  return measurement;
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    for (const scenario of scenarios)
      test(`mock questions ${scenario.name} ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, scenario, theme);
        try {
          await page.goto("/teach/questions");
          const count = page.locator(".metric-card strong").first();
          if (scenario.mode === "loading") {
            await expect(
              page.locator(".question-generator > [role=status]"),
            ).toBeVisible();
            await expect(count).toHaveText("—");
            await expect(page.locator(".scope-error")).toHaveCount(0);
            await expect(page.locator(".empty-review")).toBeVisible();
            await capture(page, info, "loading", theme);
            state.mode = "ready";
            state.release();
            await expect(count).toHaveText("1");
            await expect(
              page.locator(".question-generator > [role=status]"),
            ).toHaveCount(0);
          } else if (scenario.mode === "no-sections") {
            await expect(count).toHaveText("0");
            await expect(page.locator(".scope-error")).toHaveCount(0);
            await page.locator(".section-select").click();
            await expect(
              page.locator(
                ".el-select-dropdown:visible .el-select-dropdown__empty",
              ),
            ).toBeVisible();
            await expect(page.getByRole("option")).toHaveCount(0);
            await page.keyboard.press("Escape");
            await reachable(generateButton(page));
            await page.keyboard.press("Enter");
            await expect(page.locator(".el-message--warning")).toContainText(
              "请选择章节",
            );
            await expect(
              page.locator(".question-item, .draft-handoff"),
            ).toHaveCount(0);
          } else if (scenario.source && scenario.source !== "generate") {
            await expect(
              page.locator(".scope-error[role=alert]"),
            ).toBeVisible();
            await expect(count).toHaveText(
              scenario.source === "sections" ? "—" : "1",
            );
            await capture(page, info, "source-error", theme);
            state.status = null;
            await reachable(page.locator(".scope-error .el-button"));
            await page.keyboard.press("Enter");
            await expect(page.locator(".scope-error")).toHaveCount(0);
            await expect(count).toHaveText("1");
          } else {
            await expect(count).toHaveText("1");
            await selectSection(page, state);
            await generate(page, state);
            if (scenario.mode === "generating") {
              await expect(page.locator(".stop-generation")).toBeVisible();
              await expect(generateButton(page)).toBeDisabled();
              for (const control of [
                ".mode-card",
                ".validate-switch",
                ".count-input input",
              ])
                await expect(page.locator(control).first()).toBeDisabled();
              await expect(
                page.locator(".question-item, .draft-handoff"),
              ).toHaveCount(0);
              await reachable(page.locator(".stop-generation"));
              await capture(page, info, "generating", theme);
              state.mode = "ready";
              state.release();
              await preview(page);
            } else if (scenario.source === "generate") {
              await expect(
                page.locator(".scope-error[role=alert]"),
              ).toContainText("生成失败");
              await expect(
                page.locator(".question-item, .draft-handoff, .results-stats"),
              ).toHaveCount(0);
              await expect(generateButton(page)).toBeEnabled();
              await capture(page, info, "generation-error", theme);
              state.status = null;
              await generate(page, state);
              await preview(page);
              await expect(page.locator(".scope-error")).toHaveCount(0);
            } else if (scenario.mode === "zero") {
              await expect(page.locator(".results-stats")).toContainText("0/5");
              await expect(page.locator(".results-stats")).toContainText("—");
              await expect(
                page.locator(
                  ".question-item, .draft-handoff, .stop-generation",
                ),
              ).toHaveCount(0);
              await expect(page.locator(".empty-review")).toBeVisible();
              await expect(generateButton(page)).toBeEnabled();
            } else {
              await preview(page);
              await expect(saveButton(page)).toBeDisabled();
              await expect(page.locator(".scope-error")).toHaveCount(0);
              await page.locator(".draft-handoff__form .el-select").click();
              await expect(
                page.locator(
                  ".el-select-dropdown:visible .el-select-dropdown__empty",
                ),
              ).toBeVisible();
              await expect(page.getByRole("option")).toHaveCount(0);
              await page.keyboard.press("Escape");
            }
          }
          await capture(page, info, "final-state", theme);
          if (scenario.status)
            expect(
              state.calls.some(({ status }) => status === scenario.status),
            ).toBe(true);
        } finally {
          state.release();
          requests(state, info);
        }
      });

    test(`mock questions text200 ${width} ${theme}`, async ({ page }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const state = await setup(page, {}, theme);
      try {
        await page.goto("/teach/questions");
        await expect(page.locator(".metric-card strong").first()).toHaveText(
          "1",
        );
        await selectSection(page, state);
        await generate(page, state);
        await preview(page);
        await expect(page.locator(".el-message")).toHaveCount(0);
        const before = await fontSizes(page);
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        const after = await fontSizes(page);
        const measurements = textSelectors.map((selector, index) => ({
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
        await capture(page, info, "text200", theme);
        await reachable(saveButton(page));
        await expect(saveButton(page)).toBeEnabled();
        await expect(page.locator(".draft-handoff__saved")).toHaveCount(0);
      } finally {
        state.release();
        requests(state, info);
      }
    });

    test(`mock questions long-options ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const state = await setup(page, { longOptions: true }, theme);
      try {
        await page.goto("/teach/questions");
        await expect(page.locator(".metric-card strong").first()).toHaveText(
          "1",
        );
        const sections = page.locator(".section-select");
        const sectionOption = page.getByRole("option", {
          name: longSection,
          exact: true,
        });
        const sectionInput = sections.getByRole("combobox");
        await reachable(sectionInput);
        await page.keyboard.press("Enter");
        await expect(sectionInput).toHaveAttribute("aria-expanded", "true");
        const sectionBefore = await optionGeometry(
          page,
          sectionOption,
          info,
          "section-options-100",
        );
        await page.keyboard.press("Escape");
        await expect(sectionInput).toHaveAttribute("aria-expanded", "false");
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        await reachable(sectionInput);
        await page.keyboard.press("Enter");
        await expect(sectionInput).toHaveAttribute("aria-expanded", "true");
        const sectionAfter = await optionGeometry(
          page,
          sectionOption,
          info,
          "section-options-200",
        );
        expect
          .soft(sectionAfter.font, "section option font")
          .toBeGreaterThanOrEqual(sectionBefore.font * 1.95);
        await sectionOption.click();
        await generate(page, state);
        await preview(page);
        await expect(page.locator(".el-message")).toHaveCount(0);
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "100%";
        });
        const courses = page.locator(".draft-handoff__form .el-select");
        const courseOption = page.getByRole("option", {
          name: longCourse,
          exact: true,
        });
        const courseInput = courses.getByRole("combobox");
        writeFileSync(
          info.outputPath("course-control.json"),
          JSON.stringify(
            await courseInput.evaluate((element) => {
              const nodes = [];
              for (
                let node = element;
                node && nodes.length < 6;
                node = node.parentElement
              ) {
                const css = window.getComputedStyle(node);
                const rect = node.getBoundingClientRect();
                nodes.push({
                  class: node.className,
                  width: rect.width,
                  height: rect.height,
                  display: css.display,
                  visibility: css.visibility,
                  position: css.position,
                  overflow: css.overflow,
                });
              }
              return nodes;
            }),
            null,
            2,
          ),
        );
        await reachable(courseInput);
        await page.keyboard.press("Enter");
        await expect(courseInput).toHaveAttribute("aria-expanded", "true");
        const courseBefore = await optionGeometry(
          page,
          courseOption,
          info,
          "course-options-100",
        );
        await page.keyboard.press("Escape");
        await expect(courseInput).toHaveAttribute("aria-expanded", "false");
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        await reachable(courseInput);
        await page.keyboard.press("Enter");
        await expect(courseInput).toHaveAttribute("aria-expanded", "true");
        const courseAfter = await optionGeometry(
          page,
          courseOption,
          info,
          "course-options-200",
        );
        expect
          .soft(courseAfter.font, "course option font")
          .toBeGreaterThanOrEqual(courseBefore.font * 1.95);
        await page.keyboard.press("Escape");
        await expect(courseInput).toHaveAttribute("aria-expanded", "false");
        await capture(page, info, "long-options-selected", theme);
      } finally {
        state.release();
        requests(state, info);
      }
    });
  }
