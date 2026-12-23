import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const teacher = { id: 9481, username: "synthetic-management", role: "TEACHER" };
const coursesPath = "/api/courses/teaching";
const classesPath = "/api/classes/teaching";
const sectionsPath = "/api/courses/31/sections";
const membersPath = "/api/classes/41/members";
const courseTitle = "合成课程 Synthetic course title ".repeat(6);
const classTitle = "合成班级 Synthetic classroom ".repeat(6);
const sectionTitle = "合成章节 Synthetic section title ".repeat(6);
const description = "合成教学说明 Synthetic teaching description. ".repeat(8);
const courses = [
  {
    id: 31,
    title: courseTitle,
    description,
    teacherId: teacher.id,
    status: 1,
    enrollCount: 0,
    sectionCount: 1,
    tags: "合成标签",
  },
];
const classes = [
  {
    id: 41,
    name: classTitle,
    description,
    memberCount: 0,
    courseCount: 1,
    code: "SYNTHETIC41",
  },
];
const sections = [{ id: 51, courseId: 31, title: sectionTitle, sort: 1 }];
const members = [
  {
    id: 61,
    userId: 11,
    username: "synthetic_student",
    nickname: "合成成员长昵称 Synthetic learner ".repeat(5),
    role: "STUDENT",
  },
];
const targets = [
  {
    name: "courses",
    path: "/teach/courses",
    root: ".teach-courses-page",
    source: coursesPath,
    row: ".course-row",
    loading: ".loading-stack",
    error: ".task-state-panel--error",
    empty: ".task-state-panel",
    text: [
      ".page-kicker",
      ".page-title",
      ".page-subtitle",
      ".header-note",
      ".page-count",
      ".course-search span",
      ".course-search input",
      ".course-tab",
      ".course-row__title",
      ".course-row__desc",
      ".course-row__subline",
      ".course-status",
      ".course-row__meta-item",
      ".row-action span",
    ],
  },
  {
    name: "classes",
    path: "/teach/classes",
    root: ".teach-classes-page",
    source: classesPath,
    row: ".class-card",
    loading: ".loading-grid",
    error: ".empty-state[role=alert]",
    empty: ".empty-state",
    text: [
      ".header-kicker",
      ".page-title",
      ".page-subtitle",
      ".metric-item span",
      ".metric-item strong",
      ".create-btn",
      ".section-eyebrow",
      ".section-title",
      ".section-chip",
      ".class-index",
      ".class-name",
      ".class-desc",
      ".info-item",
      ".class-code",
      ".card-action",
    ],
  },
  {
    name: "sections",
    path: "/teach/courses/31/sections",
    root: ".teach-course-workspace",
    source: sectionsPath,
    row: ".section-item",
    loading: ".task-state-panel",
    error: ".task-state-panel--error",
    empty: ".task-state-panel",
    text: [
      ".hero-kicker",
      ".hero-title",
      ".hero-subtitle",
      ".hero-actions button",
      ".hero-links button",
      ".panel-head h2",
      ".section-copy h3",
      ".section-order",
      ".section-actions button",
      ".side-card__eyebrow",
      ".side-card__title",
      ".side-card p",
      ".side-card__chips span",
    ],
  },
];

async function install(page, target, scenario, theme) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
  await page.route("**/ws/**", (route) => route.abort());
  const calls = [];
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { ...scenario, release };
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();
    const call = { path, method };
    calls.push(call);
    if (method !== "GET")
      throw new Error(`Unexpected management mutation: ${method} ${path}`);
    if (path === "/api/auth/profile" || path === "/api/auth/me")
      return fulfillApi(route, teacher);
    const affected = path === (state.source || target.source);
    if (affected && state.mode === "loading") await gate;
    if (affected && state.status) {
      call.status = state.status;
      return route.fulfill({
        status: state.status,
        contentType: "application/json",
        body: JSON.stringify({
          code: state.status,
          msg: "合成读取拒绝或失败",
          data: null,
        }),
      });
    }

    call.status = 200;
    if (affected && state.mode === "empty") return fulfillApi(route, []);
    return fulfillApi(
      route,
      {
        [coursesPath]: courses,
        [classesPath]: classes,
        [sectionsPath]: sections,
        [membersPath]: members,
      }[path] || [],
    );
  });
  return { state, calls };
}

async function capture(page, root, info, label) {
  const geometry = await root.evaluate((element) => ({
    content: element.scrollWidth,
    column: element.clientWidth,
    document: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
    rootFont: window.getComputedStyle(document.documentElement).fontSize,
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
  expect
    .soft(geometry.content, `${label} content width`)
    .toBeLessThanOrEqual(geometry.column + 1);
  expect
    .soft(geometry.document, `${label} document width`)
    .toBeLessThanOrEqual(geometry.viewport + 1);
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  expect(
    await control.evaluate((el) => {
      const rect = el.getBoundingClientRect();
      const hit = document.elementFromPoint(
        rect.x + rect.width / 2,
        rect.y + rect.height / 2,
      );
      return el === hit || el.contains(hit);
    }),
  ).toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function ready(root, target) {
  await expect(root.locator(target.row)).toHaveCount(1);
  await expect(root.locator(target.error)).toHaveCount(0);
  if (target.name === "courses")
    await expect(root.locator(".course-row__title")).toHaveText(courseTitle);
  if (target.name === "classes")
    await expect(root.locator(".class-name")).toHaveText(classTitle);
}

async function sample(root, selectors) {
  return Promise.all(
    selectors.map(async (selector) => {
      const node = root.locator(selector).first();
      await expect(node, selector).toBeVisible();
      return {
        selector,
        size: await node.evaluate((el) =>
          parseFloat(window.getComputedStyle(el).fontSize),
        ),
      };
    }),
  );
}

function checkDoubled(before, after, info, label) {
  const measurements = before.map((entry, index) => ({
    selector: entry.selector,
    before: entry.size,
    after: after[index].size,
  }));
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(measurements, null, 2),
  );
  for (const row of measurements)
    expect
      .soft(row.after, row.selector)
      .toBeGreaterThanOrEqual(row.before * 1.99);
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of targets) {
      const states = [
        { name: "loading", mode: "loading" },
        { name: "empty", mode: "empty" },
        { name: "403", status: 403 },
        { name: "500", status: 500 },
      ];
      if (target.name === "sections")
        states.push(
          ...states.map((state) => ({
            ...state,
            name: `course-${state.name}`,
            source: coursesPath,
          })),
        );
      for (const scenario of states)
        test(`mock management ${target.name} ${scenario.name} ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const { calls, state } = await install(page, target, scenario, theme);
          try {
            await page.goto(target.path);
            const root = page.locator(target.root);
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            if (scenario.mode === "loading") {
              await expect(root.locator(target.loading)).toBeVisible();
              await expect(root.locator(target.error)).toHaveCount(0);
            } else if (scenario.status) {
              await expect(root.locator(target.error)).toBeVisible();
            } else {
              await expect(root.locator(target.empty)).toBeVisible();
              await expect(root.locator(target.error)).toHaveCount(0);
            }
            await expect(root.locator(target.row)).toHaveCount(0);
            if (target.name === "courses") {
              await expect(root.locator(".page-count")).toContainText(
                scenario.mode === "empty" ? "0" : "—",
              );
              await expect(root.locator(".header-stat strong")).toHaveText(
                scenario.mode === "empty" ? ["0", "0", "0"] : ["—", "—", "—"],
              );
            }
            if (target.name === "classes")
              await expect(root.locator(".metric-item strong")).toHaveText(
                scenario.mode === "empty" ? ["0", "0", "0"] : ["—", "—", "—"],
              );
            if (target.name === "sections" && scenario.source === coursesPath) {
              for (const action of await root
                .locator(".hero-actions button")
                .all())
                await expect(action).toBeDisabled();
              expect(calls.some((call) => call.path === sectionsPath)).toBe(
                false,
              );
            }
            await capture(page, root, info, "initial-state");
            state.mode = "ready";
            state.status = null;
            state.release();
            if (scenario.status) {
              await reachable(root.locator(`${target.error} button`).first());
              await page.keyboard.press("Enter");
            } else if (scenario.mode !== "loading") await page.reload();
            await ready(root, target);
            await capture(page, root, info, "resolved-state");
            expect(calls.every((call) => call.method === "GET")).toBe(true);
            if (scenario.status)
              expect(
                calls.some((call) => call.status === scenario.status),
              ).toBe(true);
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(calls, null, 2),
            );
          } finally {
            state.release();
          }
        });

      test(`mock management ${target.name} real text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        await page.setViewportSize({ width, height: 1100 });
        const { calls } = await install(page, target, { mode: "ready" }, theme);
        await page.goto(target.path);
        const root = page.locator(target.root);
        await ready(root, target);
        const before = await sample(root, target.text);
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        checkDoubled(
          before,
          await sample(root, target.text),
          info,
          "page-font-sizes",
        );
        await capture(page, root, info, "text200");
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "";
        });
        const opener =
          target.name === "sections"
            ? root.locator(".hero-actions .primary-btn")
            : root.locator(".create-btn");
        await reachable(opener);
        await page.keyboard.press("Enter");
        const dialog = page.getByRole("dialog").filter({ visible: true });
        await expect(dialog).toBeVisible();
        const dialogSelectors =
          target.name === "classes"
            ? [
                ".el-dialog__title",
                ".dialog-label",
                "input:not([type=file])",
                "textarea",
                ".dialog-secondary-btn",
                ".dialog-primary-btn",
              ]
            : [
                ".el-dialog__title",
                ".el-form-item__label",
                "input:not([type=file])",
                ".el-dialog__footer button",
              ];
        const dialogBefore = await sample(dialog, dialogSelectors);
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        checkDoubled(
          dialogBefore,
          await sample(dialog, dialogSelectors),
          info,
          "dialog-font-sizes",
        );
        await capture(page, dialog, info, "dialog-text200");
        await reachable(dialog.locator("input:not([type=file])").first());
        await page.keyboard.press("Escape");
        await expect(dialog).toHaveCount(0);
        expect(calls.every((call) => call.method === "GET")).toBe(true);
      });
    }

async function measureContrast(root, selectors) {
  return root.evaluate((root, selectors) => {
    const rgba = (value) => {
      if (!/^rgba?\(/.test(value))
        throw new Error(`Unsupported color ${value}`);
      const [r, g, b, a = 1] = value.match(/[\d.]+/g).map(Number);
      return [r, g, b, a];
    };
    const blend = (foreground, background) => [
      ...foreground
        .slice(0, 3)
        .map((v, i) => v * foreground[3] + background[i] * (1 - foreground[3])),
      1,
    ];
    const luminance = (rgb) =>
      rgb
        .slice(0, 3)
        .map((v) => v / 255)
        .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
        .reduce(
          (sum, value, index) => sum + value * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    return selectors.flatMap((selector) =>
      [...root.querySelectorAll(selector)].map((element) => {
        let background = [255, 255, 255, 1],
          images = [];
        const ancestors = [];
        for (let node = element; node; node = node.parentElement)
          ancestors.unshift(node);
        for (const node of ancestors) {
          const style = window.getComputedStyle(node);
          const color = rgba(style.backgroundColor);
          if (style.opacity !== "1")
            throw new Error(`Unsupported opacity ${selector}`);
          if (color[3] === 1) images = [];
          if (style.backgroundImage !== "none")
            images.push(style.backgroundImage);
          background = blend(color, background);
        }
        if (images.length) throw new Error(`Unsupported gradient ${selector}`);
        const foreground = blend(
          rgba(window.getComputedStyle(element).color),
          background,
        );
        const a = luminance(foreground),
          b = luminance(background);
        return {
          selector,
          foreground,
          background,
          ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
        };
      }),
    );
  }, selectors);
}

for (const theme of ["light", "dark"])
  test(`mock management sections readable labels ${theme}`, async ({
    page,
  }, info) => {
    const target = targets.find((item) => item.name === "sections");
    await page.setViewportSize({ width: 1440, height: 1000 });
    await install(page, target, { mode: "ready" }, theme);
    await page.goto(target.path);
    await ready(page.locator(target.root), target);
    const samples = await measureContrast(page.locator(target.root), [
      ".hero-kicker",
      ".panel-kicker",
      ".panel-badge",
      ".side-card__eyebrow",
      ".section-order",
      ".row-btn-danger",
    ]);
    expect(samples.length).toBeGreaterThanOrEqual(6);
    writeFileSync(
      info.outputPath("label-contrast.json"),
      JSON.stringify(samples, null, 2),
    );
    for (const row of samples)
      expect
        .soft(row.ratio, `${theme} ${row.selector}`)
        .toBeGreaterThanOrEqual(4.5);
    await capture(page, page.locator(target.root), info, "labels");
  });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    for (const scenario of [
      { name: "loading", mode: "loading" },
      { name: "empty", mode: "empty" },
      { name: "403", status: 403 },
      { name: "500", status: 500 },
      { name: "text200", mode: "ready" },
    ])
      test(`mock class members ${scenario.name} ${width} ${theme}`, async ({
        page,
      }, info) => {
        const target = targets.find((item) => item.name === "classes");
        await page.setViewportSize({ width, height: 1100 });
        const { state, calls } = await install(
          page,
          target,
          { ...scenario, source: membersPath },
          theme,
        );
        try {
          await page.goto(target.path);
          await ready(page.locator(target.root), target);
          const opener = page.getByRole("button", {
            name: "管理成员",
            exact: true,
          });
          await reachable(opener);
          await page.keyboard.press("Enter");
          const dialog = page.locator(".member-dialog:visible");
          await expect(dialog).toBeVisible();
          const add = dialog.getByRole("button", {
            name: "添加成员",
            exact: true,
          });
          if (scenario.mode !== "ready") {
            await expect(dialog.locator(".member-empty")).toBeVisible();
            if (scenario.status) {
              await expect(dialog.getByRole("alert")).toBeVisible();
              await expect(add).toBeDisabled();
            } else if (scenario.mode === "loading") {
              await expect(dialog.locator(".member-empty")).toContainText(
                "加载",
              );
              await expect(add).toBeDisabled();
            } else {
              await expect(dialog.locator(".member-empty")).toContainText(
                "还没有成员",
              );
            }
            await capture(page, dialog, info, "members-initial-state");
            state.mode = "ready";
            state.status = null;
            state.release();
            if (scenario.status) {
              await reachable(
                dialog.getByRole("button", { name: "重试", exact: true }),
              );
              await page.keyboard.press("Enter");
            } else if (scenario.mode === "empty") {
              await page.keyboard.press("Escape");
              await expect(dialog).toHaveCount(0);
              await reachable(opener);
              await page.keyboard.press("Enter");
            }
          }
          await expect(dialog.locator(".el-table__body tr")).toHaveCount(1);
          await expect(dialog.locator(".member-empty")).toHaveCount(0);
          await expect(add).toBeEnabled();
          if (scenario.mode === "ready") {
            const colors = await measureContrast(dialog, [
              ".member-toolbar-note",
              ".el-select__placeholder",
              ".member-role-tag",
              ".member-link",
            ]);
            expect(colors).toHaveLength(5);
            writeFileSync(
              info.outputPath("member-contrast.json"),
              JSON.stringify(colors, null, 2),
            );
            for (const color of colors)
              expect
                .soft(color.ratio, `${theme} ${color.selector}`)
                .toBeGreaterThanOrEqual(4.5);
            await reachable(dialog.locator(".member-input input"));
            const select = dialog.locator(".member-role-select");
            await select.locator(".el-select__wrapper").click();
            const dropdown = page.locator(".el-select__popper:visible");
            await expect(dropdown).toBeVisible();
            await expect(dropdown).toHaveCSS("opacity", "1");
            const roleColors = await measureContrast(dropdown, [
              ".el-select-dropdown__item",
            ]);
            expect(roleColors).toHaveLength(2);
            writeFileSync(
              info.outputPath("member-options-contrast.json"),
              JSON.stringify(roleColors, null, 2),
            );
            for (const color of roleColors)
              expect
                .soft(color.ratio, `${theme} role option`)
                .toBeGreaterThanOrEqual(4.5);
            const optionSize = await sample(dropdown, [
              ".el-select-dropdown__item",
            ]);
            await page.keyboard.press("Escape");
            await expect(dropdown).toHaveCount(0);
            await expect(dialog).toBeVisible();
            const selectors = [
              ".el-dialog__title",
              ".section-eyebrow",
              ".member-toolbar-note",
              ".member-input input",
              ".el-select__placeholder",
              ".dialog-primary-btn",
              ".el-table__header .cell",
              ".el-table__body .cell",
              ".member-role-tag",
              ".member-link",
            ];
            const before = await sample(dialog, selectors);
            await page.evaluate(() => {
              document.documentElement.style.fontSize = "200%";
            });
            checkDoubled(
              before,
              await sample(dialog, selectors),
              info,
              "members-font-sizes",
            );
            const geometry = await dialog.evaluate((root) =>
              [
                ".el-dialog__body",
                ".member-toolbar",
                ".member-toolbar-controls",
              ].map((selector) => {
                const element = root.querySelector(selector);
                return {
                  selector,
                  scrollWidth: element.scrollWidth,
                  clientWidth: element.clientWidth,
                };
              }),
            );
            writeFileSync(
              info.outputPath("members-inner-geometry.json"),
              JSON.stringify(geometry, null, 2),
            );
            for (const item of geometry)
              expect
                .soft(item.scrollWidth, item.selector)
                .toBeLessThanOrEqual(item.clientWidth + 1);
            await select.locator(".el-select__wrapper").click();
            checkDoubled(
              optionSize,
              await sample(dropdown, [".el-select-dropdown__item"]),
              info,
              "member-role-font-sizes",
            );
            await page.keyboard.press("Escape");
            await expect(dropdown).toHaveCount(0);
            await expect(dialog).toBeVisible();
            const edit = dialog.getByRole("button", {
              name: "修改昵称",
              exact: true,
            });
            await reachable(edit);
            await page.keyboard.press("Enter");
            const prompt = page.locator(".el-message-box:visible");
            await expect(prompt).toBeVisible();
            await reachable(prompt.locator("input"));
            await capture(page, prompt, info, "nickname-prompt-text200");
            await page.keyboard.press("Escape");
            await expect(prompt).toHaveCount(0);
          }
          await capture(page, dialog, info, "members-resolved-state");
          await page.keyboard.press("Escape");
          await expect(dialog).toHaveCount(0);
          expect(calls.every((call) => call.method === "GET")).toBe(true);
          writeFileSync(
            info.outputPath("requests.json"),
            JSON.stringify(calls, null, 2),
          );
        } finally {
          state.release();
        }
      });
  }
