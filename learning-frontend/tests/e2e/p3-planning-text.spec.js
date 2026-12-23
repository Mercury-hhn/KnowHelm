import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = { id: 9479, username: "synthetic-planning", role: "STUDENT" };
const title = "合成学习计划 Synthetic learning plan ".repeat(5);
const body =
  "合成说明用于核对文字放大和长内容。 Synthetic readable content. ".repeat(5);
const today = new Date();
const date = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-12`;
const courses = [
  { id: 7, title },
  { id: 8, title: "第二门合成课程 Synthetic alternate course ".repeat(4) },
];
const nodes = [
  {
    sectionId: 71,
    title,
    type: "section",
    estimatedMinutes: 27,
    completed: false,
  },
  {
    sectionId: 72,
    title: "合成练习 Synthetic practice",
    type: "section",
    estimatedMinutes: 0,
    completed: false,
  },
];

async function setup(page, target, mode, theme) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "zh-CN");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  let release;
  const pending = new Promise((resolve) => (release = resolve));
  const state = { mode, calls: [], release };
  await page.route("**/api/**", async (route) => {
    const req = route.request(),
      path = new URL(req.url()).pathname;
    state.calls.push({ path, method: req.method() });
    if (req.method() !== "GET")
      throw Error(`Unexpected write ${req.method()} ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    const main =
      target === "calendar"
        ? path === "/api/calendar/events" || path === "/api/stats/heatmap"
        : path.startsWith("/api/learning-paths/course/");
    if (main && state.mode === "loading") await pending;
    if (main && ["403", "500"].includes(state.mode))
      return fulfillApi(route, null, Number(state.mode));
    if (path === "/api/calendar/events")
      return fulfillApi(
        route,
        state.mode === "empty"
          ? []
          : [{ id: 1, title, date, time: "10:30", type: "study", note: body }],
      );
    if (path === "/api/stats/heatmap")
      return fulfillApi(route, {
        data: state.mode === "empty" ? [] : [{ date, count: 75 }],
      });
    if (path === "/api/enrollments")
      return fulfillApi(route, state.mode === "empty" ? [] : courses);
    if (path === "/api/learning-paths/my") return fulfillApi(route, []);
    if (path.startsWith("/api/learn/mastery/")) return fulfillApi(route, null);
    if (path.startsWith("/api/learning-paths/course/"))
      return fulfillApi(route, {
        id: 17,
        courseId: 7,
        progressPercent: 0,
        pathType: "DEFAULT",
        status: "ACTIVE",
        path: nodes.map((node, index) => ({
          id: node.sectionId,
          order: index + 1,
          name: node.title,
          type: node.type,
          status: "pending",
          description: body,
          prerequisites: [],
        })),
      });
    if (path === "/api/learning-paths/17")
      return fulfillApi(route, {
        path: { id: 17, courseId: 7, pathData: JSON.stringify(nodes) },
        progress: [],
      });
    if (path === "/api/courses/7")
      return fulfillApi(route, {
        id: 7,
        sections: [
          ...nodes.map((node) => ({ id: node.sectionId, title: node.title })),
          {
            id: 73,
            title: "合成可添加章节 Synthetic additional section ".repeat(5),
          },
        ],
      });
    return fulfillApi(route, []);
  });
  return state;
}

async function textScale(page, root, selectors, info, label) {
  const read = async () =>
    Promise.all(
      selectors.map(async (selector) => {
        const element = root.locator(selector).first();
        await expect(element, selector).toBeVisible();
        return element.evaluate((node) =>
          parseFloat(window.getComputedStyle(node).fontSize),
        );
      }),
    );
  await page.evaluate(() => (document.documentElement.style.fontSize = ""));
  const before = await read();
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await read();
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
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: "instant" }));
  // Allow normal layout updates, while still rejecting persistent viewport overflow.
  await expect
    .poll(() =>
      page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth + 1,
      ),
    )
    .toBe(true);
  const geometry = await root.evaluate(
    (element, selectors) => ({
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
      width: element.clientWidth,
      scroll: element.scrollWidth,
      rows: selectors.flatMap((selector) =>
        [...element.querySelectorAll(selector)]
          .filter((node) => node.getClientRects().length)
          .map((node) => ({
            selector,
            text: node.textContent.trim().slice(0, 60),
            width: node.clientWidth,
            scroll: node.scrollWidth,
            height: node.clientHeight,
            scrollHeight: node.scrollHeight,
            nativeInput: node.matches("input, textarea"),
            overflowY: window.getComputedStyle(node).overflowY,
          })),
      ),
    }),
    selectors,
  );
  writeFileSync(
    info.outputPath(`${label}-geometry.json`),
    JSON.stringify(geometry, null, 2),
  );
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.scroll).toBeLessThanOrEqual(geometry.width + 1);
  for (const row of geometry.rows) {
    if (row.width > 0 && !row.nativeInput)
      expect
        .soft(row.scroll, `${row.selector} horizontal`)
        .toBeLessThanOrEqual(row.width + 1);
    if (
      row.height > 0 &&
      !row.nativeInput &&
      ["hidden", "clip"].includes(row.overflowY)
    )
      expect
        .soft(row.scrollHeight, `${row.selector} vertical`)
        .toBeLessThanOrEqual(row.height + 1);
  }
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: "instant" }));
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
}

async function contrast(root, selectors, info, name) {
  const rows = await root.evaluate((element, selectors) => {
    const rgba = (value) => {
      const numbers = value.match(/[\d.]+/g).map(Number);
      return [...numbers.slice(0, 3), numbers[3] ?? 1];
    };
    const blend = (a, b) => [
      ...a.slice(0, 3).map((n, index) => n * a[3] + b[index] * (1 - a[3])),
      1,
    ];
    const lum = (color) =>
      color
        .slice(0, 3)
        .map((n) => {
          n /= 255;
          return n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4;
        })
        .reduce(
          (sum, n, index) => sum + n * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    return selectors.flatMap((selector) =>
      [...element.querySelectorAll(selector)]
        .filter(
          (node) =>
            node.getClientRects().length &&
            (node.textContent.trim() || node.value) &&
            !node.closest(".is-disabled"),
        )
        .map((node) => {
          const parents = [];
          for (let p = node; p; p = p.parentElement) parents.unshift(p);
          let background = [255, 255, 255, 1];
          let images = [];
          for (const p of parents) {
            const style = window.getComputedStyle(p);
            const color = rgba(style.backgroundColor);
            if (color[3] === 1) images = [];
            if (style.backgroundImage !== "none")
              images.push(style.backgroundImage);
            background = blend(color, background);
          }
          if (images.length) throw new Error(`Unresolved surface ${selector}`);
          const foreground = blend(
            rgba(window.getComputedStyle(node).color),
            background,
          );
          const a = lum(foreground),
            b = lum(background);
          return {
            selector,
            foreground,
            background,
            ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
          };
        }),
    );
  }, selectors);
  writeFileSync(
    info.outputPath(`${name}-contrast.json`),
    JSON.stringify(rows, null, 2),
  );
  expect(rows.length).toBeGreaterThan(0);
  for (const row of rows)
    expect.soft(row.ratio, row.selector).toBeGreaterThanOrEqual(4.5);
}

async function focus(control) {
  await control.evaluate((node) =>
    node.scrollIntoView({ block: "center", behavior: "instant" }),
  );
  await control.focus();
  await expect(control).toBeFocused();
  expect(
    await control.evaluate((node) => {
      const surface = node.closest(".el-select__wrapper") || node;
      const box = surface.getBoundingClientRect();
      const hit = document.elementFromPoint(
        box.left + box.width / 2,
        box.top + box.height / 2,
      );
      return hit === surface || surface.contains(hit);
    }),
  ).toBe(true);
}

const calendarText = [
  ".system-kicker",
  ".system-title",
  ".system-subtitle",
  ".calendar-header__actions .btn",
  ".calendar-insights span",
  ".calendar-insights strong",
  ".contract-note",
];
const pathText = [
  ".student-course-context__title",
  ".student-course-context__description",
  ".student-course-context__name",
  ".student-course-context__hint",
  ".course-selector__label",
];
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["calendar", "path"])
      for (const mode of ["ready", "empty", "loading", "403", "500"])
        test(`mock planning ${target} ${mode} ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const state = await setup(page, target, mode, theme);
          const root = page.locator(
            target === "calendar" ? ".calendar-page" : ".learning-path-page",
          );
          await page.goto(
            target === "calendar" ? "/calendar" : "/learning-path",
          );
          await expect(root).toBeVisible();
          if (mode === "loading") {
            const loading =
              target === "calendar"
                ? ".calendar-state--loading"
                : ".loading-state";
            await expect(root.locator(loading)).toBeVisible();
            await textScale(
              page,
              root,
              [
                ...(target === "calendar" ? calendarText : pathText),
                `${loading} ${target === "calendar" ? "span" : "p"}`,
              ],
              info,
              "loading",
            );
            state.mode = "ready";
            state.release();
          } else if (mode === "403" || mode === "500") {
            const error = root.locator(
              target === "calendar"
                ? ".calendar-state--error"
                : ".path-error-state",
            );
            await expect(error).toBeVisible();
            await textScale(
              page,
              root,
              [
                ...(target === "calendar" ? calendarText : pathText),
                target === "calendar"
                  ? ".calendar-state--error strong"
                  : ".path-error-state strong",
                target === "calendar"
                  ? ".calendar-state--error button"
                  : ".path-error-state button",
              ],
              info,
              "failure",
            );
            state.mode = "ready";
            await error.locator("button").click();
          } else if (mode === "empty") {
            await expect(
              root.locator(
                target === "calendar" ? ".month-agenda p" : ".empty-state",
              ),
            ).toBeVisible();
            await textScale(
              page,
              root,
              [
                ...(target === "calendar" ? calendarText : pathText),
                ...(target === "calendar"
                  ? [".month-agenda h2", ".month-agenda p"]
                  : [".empty-state h3", ".empty-state p", ".empty-state a"]),
              ],
              info,
              "empty",
            );
          }
          if (mode !== "empty") {
            await expect(
              root
                .locator(target === "calendar" ? ".agenda-event" : ".path-node")
                .first(),
            ).toBeVisible();
            if (mode === "ready") {
              if (target === "calendar") {
                await root.locator(".agenda-event").click();
                await textScale(
                  page,
                  root,
                  [
                    ...calendarText,
                    ".calendar-nav h2",
                    ".weekday-header span",
                    ".day-number",
                    ...(width > 768 ? [".study-indicator span"] : []),
                    ".month-agenda h2",
                    ".agenda-event time",
                    ".agenda-event strong",
                    ".agenda-event > span",
                    ".detail-header h3",
                    ".summary-item span",
                    ".event-time",
                    ".event-title",
                    ".event-type",
                    ".edit-btn",
                  ],
                  info,
                  "ready",
                );
              } else {
                await textScale(
                  page,
                  root,
                  [
                    ...pathText,
                    ".course-selector__control .el-select__selected-item:not(.is-hidden)",
                    ".course-selector__hint",
                    ".status-pill",
                    ".path-summary__course",
                    ".path-summary__hint",
                    ".path-action",
                    ".student-metric-rail__label",
                    ".student-metric-rail__value",
                    ".path-summary__progress-meta strong",
                    ".mastery-summary-card__title",
                    ".mastery-summary-card__status",
                    ".mastery-summary-card__headline",
                    ".mastery-summary-card__hint",
                    ".panel-title > span",
                    ".mini-btn",
                    ".node-name",
                    ".node-desc",
                    ".node-type",
                    ".node-status-pill",
                    ".node-meta-chip",
                    ".node-action",
                  ],
                  info,
                  "ready",
                );
                if (width === 1440) {
                  const columns = await root
                    .locator(
                      ".student-course-context__name, .student-metric-rail__value",
                    )
                    .evaluateAll((elements) =>
                      elements.map((element) => ({
                        width: element.getBoundingClientRect().width,
                        font: parseFloat(
                          window.getComputedStyle(element).fontSize,
                        ),
                        text: element.textContent,
                      })),
                    );
                  expect(columns).toHaveLength(4);
                  writeFileSync(
                    info.outputPath("readable-columns.json"),
                    JSON.stringify(columns, null, 2),
                  );
                  for (const column of columns)
                    expect
                      .soft(column.width, column.text)
                      .toBeGreaterThanOrEqual(column.font * 8);
                }
              }
            }
          }
          expect(state.calls.every((call) => call.method === "GET")).toBe(true);
          writeFileSync(
            info.outputPath("requests.json"),
            JSON.stringify(state.calls, null, 2),
          );
        });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    test(`mock planning calendar pickers ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, "calendar", "ready", theme);
      await page.goto("/calendar");
      await expect(page.locator(".agenda-event")).toBeVisible();
      await page.locator(".calendar-header__actions .btn-primary").click();
      await page.locator("#calendar-event-date").click();
      const datePanel = page.locator(".el-date-picker:visible");
      await expect(datePanel).toBeVisible();
      await textScale(
        page,
        datePanel,
        [
          ".el-date-picker__header-label",
          ".el-date-table th",
          ".el-date-table-cell__text",
        ],
        info,
        "date-picker",
      );
      await contrast(
        datePanel,
        [".el-date-table th", "td.available .el-date-table-cell__text"],
        info,
        "date-picker",
      );
      const dates = await datePanel
        .locator(".el-date-table-cell__text")
        .evaluateAll((elements) =>
          elements.map((element) => {
            const range = document.createRange();
            range.selectNodeContents(element);
            const lines = [...range.getClientRects()];
            const cell = element.closest("td").getBoundingClientRect();
            return {
              text: element.textContent,
              lines: lines.length,
              cell: { top: cell.top, bottom: cell.bottom },
              textTop: lines[0]?.top,
              textBottom: lines.at(-1)?.bottom,
            };
          }),
        );
      writeFileSync(
        info.outputPath("date-cell-lines.json"),
        JSON.stringify(dates, null, 2),
      );
      for (const row of dates) {
        expect.soft(row.lines, row.text).toBe(1);
        expect.soft(row.textTop, row.text).toBeGreaterThanOrEqual(row.cell.top);
        expect
          .soft(row.textBottom, row.text)
          .toBeLessThanOrEqual(row.cell.bottom);
      }
      await datePanel.locator(".el-date-picker__header-label").first().click();
      await textScale(
        page,
        datePanel,
        [".el-year-table .el-date-table-cell__text"],
        info,
        "year-picker",
      );
      await contrast(
        datePanel,
        [".el-year-table .el-date-table-cell__text"],
        info,
        "year-picker",
      );
      await datePanel
        .locator(".el-year-table .el-date-table-cell__text")
        .filter({ hasText: new RegExp(`^${today.getFullYear()}$`) })
        .click();
      await textScale(
        page,
        datePanel,
        [".el-month-table .el-date-table-cell__text"],
        info,
        "month-picker",
      );
      await contrast(
        datePanel,
        [".el-month-table .el-date-table-cell__text"],
        info,
        "month-picker",
      );
      await datePanel
        .locator(".el-month-table .el-date-table-cell__text")
        .nth(today.getMonth())
        .click();
      await datePanel
        .locator("td.available:not(.prev-month):not(.next-month)")
        .filter({ hasText: /^15$/ })
        .click();
      await expect(page.locator("#calendar-event-date")).toHaveValue(
        `${date.slice(0, 7)}-15`,
      );
      await expect(datePanel).toBeHidden();
      await page.locator("#calendar-event-date").click();
      await page.keyboard.press("Escape");
      await expect(datePanel).toBeHidden();
      await expect(page.locator(".modal-content")).toBeVisible();
      const timeInput = page.locator("#calendar-event-time");
      const timePanel = page.locator(".el-time-panel:visible");
      await timeInput.click();
      await expect(timePanel).toBeVisible();
      await timeInput.fill("10:30");
      await expect(timeInput).toHaveValue("10:30");
      await timeInput.press("Enter");
      // Wait for the committed picker to finish closing before reopening it.
      await expect(page.locator(".el-time-panel")).toHaveCount(0);
      await expect(timeInput).toHaveValue("10:30");
      await timeInput.click();
      await expect(timePanel).toBeVisible();
      await textScale(
        page,
        timePanel,
        [".el-time-spinner__item.is-active", ".el-time-panel__btn"],
        info,
        "time-picker",
      );
      await expect(timeInput).toHaveValue("10:30");
      await contrast(
        timePanel,
        [".el-time-spinner__item", ".el-time-panel__btn"],
        info,
        "time-picker",
      );
      const spinners = timePanel.locator(".el-time-spinner__wrapper");
      await spinners.first().getByText("11", { exact: true }).click();
      await spinners.nth(1).getByText("31", { exact: true }).click();
      await timePanel.locator(".el-time-panel__btn.confirm").click();
      await expect(timeInput).toHaveValue("11:31");
      await expect(timePanel).toBeHidden();
      await timeInput.click();
      await page.keyboard.press("Escape");
      await expect(timePanel).toBeHidden();
      await expect(page.locator(".modal-content")).toBeVisible();
      expect(state.calls.every((call) => call.method === "GET")).toBe(true);
    });
    test(`mock planning calendar dialog ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, "calendar", "ready", theme);
      await page.goto("/calendar");
      await expect(page.locator(".agenda-event")).toBeVisible();
      await focus(page.locator(".calendar-header__actions .btn-primary"));
      await page.keyboard.press("Enter");
      const dialog = page.getByRole("dialog");
      await expect(dialog).toBeVisible();
      await page.locator("#calendar-event-title").fill(title.slice(0, 240));
      await page.locator("#calendar-event-note").fill(body);
      await textScale(
        page,
        dialog,
        [
          ".modal-header h3",
          ".form-group label",
          ".el-input__inner",
          ".el-select__selected-item:not(.is-hidden)",
          ".el-textarea__inner",
          ".form-actions button",
        ],
        info,
        "dialog",
      );
      await focus(dialog.locator(".el-select").getByRole("combobox"));
      await page.keyboard.press("ArrowDown");
      const list = page.getByRole("listbox");
      await expect(list).toBeVisible();
      await textScale(
        page,
        list,
        [".el-select-dropdown__item"],
        info,
        "type-options",
      );
      await page.keyboard.press("Escape");
      await expect(list).toBeHidden();
      await expect(dialog).toBeVisible();
      expect(state.calls.every((call) => call.method === "GET")).toBe(true);
    });
    test(`mock planning path controls ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, "path", "ready", theme);
      await page.goto("/learning-path");
      await expect(page.locator(".path-node")).toHaveCount(2);
      await focus(
        page.locator(".course-selector__control").getByRole("combobox"),
      );
      await page.keyboard.press("ArrowDown");
      let list = page.getByRole("listbox");
      await expect(list).toBeVisible();
      await textScale(
        page,
        list,
        [
          ".course-option__title",
          ".course-option__meta",
          ".course-option__status",
        ],
        info,
        "course-options",
      );
      await page.keyboard.press("Escape");
      await expect(list).toBeHidden();
      await focus(page.locator(".edit-actions button").first());
      await page.keyboard.press("Enter");
      await expect(page.locator(".edit-node")).toHaveCount(2);
      const root = page.locator(".learning-path-page");
      await textScale(
        page,
        root,
        [
          ".edit-hint",
          ".edit-order",
          ".edit-node-info strong",
          ".edit-node-meta",
          ".edit-actions button",
          ".add-node-select .el-select__selected-item:not(.is-hidden)",
          ".add-node-row .mini-btn",
        ],
        info,
        "editor",
      );
      await focus(page.locator(".add-node-select").getByRole("combobox"));
      await page.keyboard.press("ArrowDown");
      list = page.locator('[role="listbox"]:visible');
      await expect(list).toBeVisible();
      await textScale(
        page,
        list,
        [".el-select-dropdown__item"],
        info,
        "section-options",
      );
      await page.keyboard.press("ArrowDown");
      await page.keyboard.press("Enter");
      await expect(page.locator(".add-node-row .mini-btn")).toBeEnabled();
      expect(state.calls.every((call) => call.method === "GET")).toBe(true);
    });
  }
