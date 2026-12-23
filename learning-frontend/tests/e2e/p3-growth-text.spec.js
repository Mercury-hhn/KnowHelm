import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const account = { id: 9452, username: "synthetic-growth", role: "STUDENT" };
const longTitle =
  "合成成长记录 Synthetic interdisciplinary learning evidence ".repeat(3);
const longBody =
  "合成长正文用于检查换行和放大后的信息完整性。 Synthetic progress remains readable at the requested text size. ".repeat(
    3,
  );
const dates = Array.from({ length: 7 }, (_, index) => `2026-11-0${index + 1}`);
const achievements = [
  {
    id: 1,
    code: "synthetic-progress",
    name: longTitle,
    description: longBody,
    rarity: "rare",
    category: "learning",
    threshold: 10,
    progress: 4,
    points: 20,
    unlocked: false,
    icon: "book",
  },
  {
    id: 2,
    code: "synthetic-unlocked",
    name: "合成已获得成就 Synthetic unlocked achievement",
    description: longBody,
    rarity: "common",
    category: "course",
    threshold: 1,
    progress: 1,
    points: 5,
    unlocked: true,
    unlockedAt: "2026-11-06T09:00:00",
    icon: "award",
  },
];
const commonText = [
  ".student-course-context__eyebrow",
  ".student-course-context__title",
  ".student-course-context__description",
  ".student-course-context__name",
  ".student-course-context__hint",
  ".student-course-context__action",
  ".student-metric-rail__label",
  ".student-metric-rail__value",
  ".student-metric-rail__hint",
];
const readyText = {
  analytics: [
    ...commonText,
    ".analytics-export-actions .el-button",
    ".analytics-panel__eyebrow",
    ".analytics-panel__head h2",
    ".analytics-panel__head p",
    ".analytics-panel__context",
    ".analytics-course-select .el-select__selected-item:not(.is-hidden)",
    ".analytics-current-course__label",
    ".analytics-current-course__value",
    ".analytics-current-course__hint",
    ".advice-list li",
    ".decision-link",
    ".analytics-side-callout strong",
    ".analytics-side-callout small",
    ".course-queue__item strong",
    ".course-queue__item div > span",
    ".mastery-item__head strong",
    ".mastery-item__head span",
    ".mastery-item__meta small",
    ".time-bar__value",
    ".time-bar__label",
    ".analytics-insight span",
    ".analytics-heatmap-cell small",
    ".analytics-leaderboard__rank",
    ".analytics-leaderboard__body strong",
    ".analytics-leaderboard__body small",
    ".analytics-leaderboard__score",
  ],
  achievements: [
    ...commonText,
    ".progress-label",
    ".overview-note",
    ".category-chip",
    ".rarity-tag",
    ".achievement-category",
    ".achievement-info h3",
    ".achievement-info p",
    ".progress-text",
    ".status-pill",
    ".achievement-points",
  ],
  leaderboard: [
    ...commonText,
    ".leaderboard-page__intro span",
    ".leaderboard-page__intro strong",
    ".leaderboard-shell__eyebrow",
    ".leaderboard-shell__title",
    ".leaderboard-shell__subtitle",
    ".leaderboard-shell__chip",
    ".leaderboard-podium__copy strong",
    ".leaderboard-podium__copy small",
    ".leaderboard-podium__score",
    ".leaderboard-row__rank",
    ".leaderboard-row__copy strong",
    ".leaderboard-row__copy small",
    ".leaderboard-row__trend span",
    ".leaderboard-row__value",
    ".leaderboard-side-card__eyebrow",
    ".leaderboard-side-card h3",
    ".leaderboard-side-card__metric span",
    ".leaderboard-side-card__metric strong",
    ".leaderboard-side-card__notes li",
  ],
};

async function install(page, target, mode, theme, control = {}) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "en-US");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const requests = [];
  await page.route("**/api/**", async (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname;
    const method = route.request().method();
    requests.push({ path, method, query: url.search });
    if (method !== "GET") {
      await route.abort();
      throw new Error(`Unexpected write ${method} ${path}`);
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    const targetRequest =
      (target === "analytics" && path.startsWith("/api/stats/")) ||
      (target === "achievements" && path === "/api/achievements") ||
      (target === "leaderboard" && path === "/api/leaderboard/global");
    if (targetRequest && control.gate) await control.gate;
    if (targetRequest && control.serverError)
      return fulfillApi(route, null, 500);
    if (
      mode === "failure" &&
      ((target === "analytics" && path.startsWith("/api/stats/")) ||
        (target === "achievements" && path === "/api/achievements") ||
        (target === "leaderboard" && path === "/api/leaderboard/global"))
    )
      return fulfillApi(route, null, 403);
    if (path === "/api/enrollments")
      return fulfillApi(
        route,
        mode === "empty"
          ? []
          : [
              { id: 1, title: longTitle, progress: null },
              { id: 2, title: "合成真实零进度 Recorded zero", progress: 0 },
            ],
      );
    if (path === "/api/stats/my")
      return fulfillApi(route, {
        enrolled: mode === "empty" ? 0 : 2,
        finished: 0,
        hours: 0,
        averageProgress: null,
        cohortAverageProgress: null,
      });
    if (path === "/api/stats/trends/weekly")
      return fulfillApi(route, {
        dates: mode === "empty" ? [] : dates,
        personalProgress: [null, 0, 12, 50, 25, 0, 100],
        cohortProgress: [null, null, null, null, null, null, null],
      });
    if (path === "/api/stats/heatmap")
      return fulfillApi(route, {
        data:
          mode === "empty"
            ? []
            : dates.map((date, index) => ({ date, count: index })),
      });
    if (path === "/api/stats/knowledge-radar")
      return fulfillApi(route, {
        labels: [longTitle],
        userData: [0],
        avgData: [null],
      });
    if (path === "/api/leaderboard/global")
      return fulfillApi(route, {
        rankings:
          mode === "empty"
            ? []
            : Array.from({ length: 5 }, (_, index) => ({
                userId: index + 51,
                username: `${index + 1} ${longTitle}`,
                rank: index === 4 ? null : index + 1,
                value: index === 4 ? null : 100 - 20 * index,
                trend: index === 4 ? null : index,
              })),
        currentUser: { userId: account.id, rank: null, value: 0, trend: null },
      });
    if (path === "/api/achievements")
      return fulfillApi(route, {
        achievements: mode === "empty" ? [] : achievements,
        unlockedCount: mode === "empty" ? 0 : 1,
        totalCount: mode === "empty" ? 0 : 2,
        totalPoints: mode === "empty" ? 0 : 5,
      });
    if (path === "/api/achievements/all")
      return fulfillApi(route, mode === "empty" ? [] : achievements);
    return fulfillApi(route, []);
  });
  return requests;
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["analytics", "achievements", "leaderboard"])
      for (const mode of ["loading", "server-error"])
        test(`mock growth state gap ${target} ${mode} ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          let release;
          const control =
            mode === "loading"
              ? { gate: new Promise((resolve) => (release = resolve)) }
              : { serverError: true };
          const requests = await install(page, target, "ready", theme, control);
          const errors = [];
          const responses = [];
          page.on("pageerror", (error) => errors.push(error.message));
          page.on("response", (response) => {
            const path = new URL(response.url()).pathname;
            if (path.startsWith("/api/"))
              responses.push({ path, status: response.status() });
          });
          const root = page.locator(`.${target}-page`);
          const ready = root.locator(
            target === "analytics"
              ? ".time-bar"
              : target === "achievements"
                ? ".achievement-card"
                : ".leaderboard-podium",
          );
          const failed = root.locator(
            target === "analytics"
              ? ':scope > [role="alert"]'
              : target === "achievements"
                ? ".achievements-error-state"
                : ".leaderboard-empty--error",
          );
          try {
            await page.goto(`/${target}`);
            await expect(root).toBeVisible();
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            if (mode === "loading") {
              await expect(
                root
                  .locator(
                    target === "analytics"
                      ? ".analytics-placeholder-card"
                      : target === "achievements"
                        ? ".achievement-skeleton"
                        : '[role="status"]',
                  )
                  .first(),
              ).toBeVisible();
              await expect(failed).toHaveCount(0);
            } else {
              await expect(failed).toBeVisible();
              await expect(failed).toContainText(/fail|unable|unavailable/i);
              expect(
                responses.some((response) => response.status === 500),
              ).toBe(true);
            }
            await expect(ready).toHaveCount(0);
            if (target !== "leaderboard") {
              const values = await root
                .locator(".student-metric-rail__value")
                .allTextContents();
              expect(values.length).toBeGreaterThan(0);
              expect(values.every((value) => value.trim() === "--")).toBe(true);
            } else {
              await expect(
                root.locator(".leaderboard-empty__cards"),
              ).toHaveCount(0);
              await expect(root.locator(".leaderboard-row")).toHaveCount(0);
            }
            if (target === "achievements")
              await expect(root.locator(".empty-state")).toHaveCount(0);
            await page.screenshot({
              path: info.outputPath(`${mode}.png`),
              fullPage: true,
              animations: "disabled",
            });
            const beforeRecovery = requests.length;
            if (mode === "loading") {
              release();
            } else {
              control.serverError = false;
              const retry = failed.locator("button").first();
              await retry.focus();
              await expect(retry).toBeFocused();
              await page.keyboard.press("Enter");
            }
            await expect(ready.first()).toBeVisible();
            await expect(failed).toHaveCount(0);
            if (mode === "server-error")
              expect(
                requests
                  .slice(beforeRecovery)
                  .some((request) =>
                    target === "analytics"
                      ? request.path === "/api/stats/my"
                      : target === "achievements"
                        ? request.path === "/api/achievements"
                        : request.path === "/api/leaderboard/global",
                  ),
              ).toBe(true);
            await page.screenshot({
              path: info.outputPath("recovered.png"),
              fullPage: true,
              animations: "disabled",
            });
          } finally {
            release?.();
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(requests, null, 2),
            );
            writeFileSync(
              info.outputPath("responses.json"),
              JSON.stringify(responses, null, 2),
            );
          }
          expect(errors).toEqual([]);
          expect(requests.every((request) => request.method === "GET")).toBe(
            true,
          );
        });

async function measure(page, root, selectors, info) {
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "";
  });
  const sizes = async () =>
    Promise.all(
      selectors.map(async (selector) => {
        const element = root.locator(selector).first();
        await expect(element, selector).toBeVisible();
        return element.evaluate((node) =>
          parseFloat(window.getComputedStyle(node).fontSize),
        );
      }),
    );
  const before = await sizes();
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  const after = await sizes();
  const fonts = selectors.map((selector, index) => ({
    selector,
    before: before[index],
    after: after[index],
  }));
  writeFileSync(info.outputPath("fonts.json"), JSON.stringify(fonts, null, 2));
  for (const row of fonts)
    expect
      .soft(row.after, `${row.selector} scales with root text`)
      .toBeGreaterThanOrEqual(row.before * 1.95);

  const geometry = await root.evaluate((element, selectors) => {
    const rootRect = element.getBoundingClientRect();
    const rows = selectors.flatMap((selector) =>
      [...element.querySelectorAll(selector)]
        .filter((node) => node.getClientRects().length)
        .map((node) => {
          const rect = node.getBoundingClientRect();
          return {
            selector,
            text: node.textContent.trim().slice(0, 100),
            left: rect.left,
            right: rect.right,
            width: node.clientWidth,
            scroll: node.scrollWidth,
            height: node.clientHeight,
            scrollHeight: node.scrollHeight,
          };
        }),
    );
    return {
      rootFont: parseFloat(
        window.getComputedStyle(document.documentElement).fontSize,
      ),
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
      left: rootRect.left,
      right: rootRect.right,
      width: element.clientWidth,
      scroll: element.scrollWidth,
      rows,
    };
  }, selectors);
  writeFileSync(
    info.outputPath("geometry.json"),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath("text200.png"),
    fullPage: true,
    animations: "disabled",
  });
  expect.soft(geometry.rootFont).toBe(32);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.scroll).toBeLessThanOrEqual(geometry.width + 1);
  for (const row of geometry.rows) {
    expect
      .soft(row.left, row.selector)
      .toBeGreaterThanOrEqual(geometry.left - 1);
    expect
      .soft(row.right, row.selector)
      .toBeLessThanOrEqual(geometry.right + 1);
    if (row.width > 0)
      expect
        .soft(row.scroll, `${row.selector} text is not horizontally clipped`)
        .toBeLessThanOrEqual(row.width + 1);
    if (row.height > 0)
      expect
        .soft(
          row.scrollHeight,
          `${row.selector} text is not vertically clipped`,
        )
        .toBeLessThanOrEqual(row.height + 1);
  }
}

async function focus(control) {
  // Detail screenshots can leave a control behind the fixed application bar.
  // Center the intended control before testing its keyboard action and hit area.
  await control.evaluate((element) =>
    element.scrollIntoView({ block: "center", behavior: "instant" }),
  );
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

async function chartGeometry(root, info) {
  const values = await root
    .locator(".time-bar, .analytics-heatmap-cell")
    .evaluateAll((elements) =>
      elements.map((element) => {
        const parent = element.getBoundingClientRect();
        const rows = [...element.querySelectorAll("span, small")]
          .filter((node) => node.textContent.trim())
          .map((node) => {
            const box = node.getBoundingClientRect();
            return {
              text: node.textContent,
              left: box.left,
              right: box.right,
              top: box.top,
              bottom: box.bottom,
            };
          });
        return {
          left: parent.left,
          right: parent.right,
          top: parent.top,
          bottom: parent.bottom,
          rows,
        };
      }),
    );
  writeFileSync(
    info.outputPath("chart-geometry.json"),
    JSON.stringify(values, null, 2),
  );
  expect(values).toHaveLength(14);
  for (const cell of values)
    for (const row of cell.rows) {
      expect.soft(row.left, row.text).toBeGreaterThanOrEqual(cell.left);
      expect.soft(row.right, row.text).toBeLessThanOrEqual(cell.right);
      expect.soft(row.top, row.text).toBeGreaterThanOrEqual(cell.top);
      expect.soft(row.bottom, row.text).toBeLessThanOrEqual(cell.bottom);
    }
}

async function achievementContrast(root, info) {
  const rows = await root
    .locator(
      ".achievement-info h3, .achievement-info p, .progress-text, .rarity-tag, .achievement-category, .achievement-points, .status-pill",
    )
    .evaluateAll((elements) => {
      const rgba = (value) => {
        const values = value.match(/[\d.]+/g).map(Number);
        return [...values.slice(0, 3), values[3] ?? 1];
      };
      const blend = (a, b) => [
        ...a
          .slice(0, 3)
          .map((value, index) => value * a[3] + b[index] * (1 - a[3])),
        1,
      ];
      const luminance = (color) =>
        color
          .slice(0, 3)
          .map((value) => {
            value /= 255;
            return value <= 0.04045
              ? value / 12.92
              : ((value + 0.055) / 1.055) ** 2.4;
          })
          .reduce(
            (sum, value, index) =>
              sum + value * [0.2126, 0.7152, 0.0722][index],
            0,
          );
      return elements.map((element) => {
        const card = element.closest(".achievement-card");
        const surface = window.getComputedStyle(card);
        const base = rgba(
          window.getComputedStyle(document.body).backgroundColor,
        );
        const stops =
          surface.backgroundImage === "none"
            ? [surface.backgroundColor]
            : surface.backgroundImage.match(/rgba?\([^)]*\)/g);
        if (!stops?.length) throw new Error("Unsupported achievement surface");
        const foreground = rgba(window.getComputedStyle(element).color);
        const layers = [];
        for (
          let node = element;
          node && node !== card;
          node = node.parentElement
        )
          layers.unshift(rgba(window.getComputedStyle(node).backgroundColor));
        const ratios = stops.map((stop) => {
          const background = layers.reduce(
            (under, over) => blend(over, under),
            blend(rgba(stop), base),
          );
          const a = luminance(blend(foreground, background));
          const b = luminance(background);
          return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        });
        return {
          text: element.textContent.slice(0, 80),
          ratio: Math.min(...ratios),
          foreground,
          stops,
        };
      });
    });
  writeFileSync(
    info.outputPath("achievement-contrast.json"),
    JSON.stringify(rows, null, 2),
  );
  for (const row of rows)
    expect.soft(row.ratio, row.text).toBeGreaterThanOrEqual(4.5);
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["analytics", "achievements", "leaderboard"])
      for (const mode of ["ready", "empty", "failure"])
        test(`mock ${target} ${mode} actual text200 ${width} ${theme}`, async ({
          page,
        }, info) => {
          test.setTimeout(60_000);
          await page.setViewportSize({ width, height: 1000 });
          const requests = await install(page, target, mode, theme);
          const errors = [];
          page.on("pageerror", (error) => errors.push(error.message));
          try {
            await page.goto(`/${target}`);
            const root = page.locator(`.${target}-page`);
            await expect(root).toBeVisible();
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            if (mode === "ready") {
              await measure(page, root, readyText[target], info);
              const detailSelectors =
                target === "analytics"
                  ? [
                      ".analytics-course-select",
                      ".time-chart",
                      ".analytics-heatmap-grid",
                    ]
                  : target === "achievements"
                    ? [".achievement-card"]
                    : [".leaderboard-row", ".leaderboard-side-card"];
              for (const [index, selector] of detailSelectors.entries())
                await root
                  .locator(selector)
                  .first()
                  .screenshot({
                    path: info.outputPath(`detail-${index + 1}.png`),
                    animations: "disabled",
                  });
              if (target === "analytics") {
                await chartGeometry(root, info);
                const course = root.locator(".course-queue__item").nth(1);
                await focus(course);
                await page.keyboard.press("Enter");
                await expect(course).toHaveClass(/is-active/);
                await expect(
                  root.locator(".analytics-current-course__value"),
                ).toContainText("0%");
              } else if (target === "achievements") {
                await achievementContrast(root, info);
                const social = root.locator(".category-chip").last();
                await focus(social);
                await page.keyboard.press("Enter");
                await expect(root.locator(".empty-state")).toBeVisible();
                await focus(root.locator(".category-chip").first());
                await page.keyboard.press("Enter");
                await expect(root.locator(".achievement-card")).toHaveCount(2);
              } else {
                const metric = root
                  .locator(".leaderboard-shell__chip--metric")
                  .nth(1);
                await focus(metric);
                await page.keyboard.press("Enter");
                await expect(metric).toHaveAttribute("aria-pressed", "true");
                await expect(root.locator(".leaderboard-podium")).toBeVisible();
              }
            } else {
              const state =
                target === "analytics"
                  ? mode === "failure"
                    ? '[role="alert"]'
                    : ".analytics-empty"
                  : target === "achievements"
                    ? mode === "failure"
                      ? ".achievements-error-state"
                      : ".empty-state"
                    : ".leaderboard-empty";
              await expect(root.locator(state).first()).toBeVisible();
              const stateText =
                target === "analytics"
                  ? mode === "failure"
                    ? ['[role="alert"]', '[role="alert"] button']
                    : [
                        ".analytics-empty strong",
                        ".analytics-empty p",
                        ".analytics-empty__link",
                      ]
                  : target === "achievements"
                    ? mode === "failure"
                      ? [
                          ".task-state-panel__copy strong",
                          ".task-state-panel__copy p",
                          ".task-state-panel__btn",
                        ]
                      : [
                          ".empty-state h3",
                          ".empty-state p",
                          ".empty-state__action",
                        ]
                    : [
                        ".leaderboard-empty__copy strong",
                        ".leaderboard-empty__copy p",
                        ".leaderboard-empty__meta .leaderboard-shell__chip",
                      ];
              await measure(
                page,
                root,
                [
                  ...commonText.filter(
                    (selector) => !selector.includes("__name"),
                  ),
                  ...stateText,
                ],
                info,
              );
              const control = root
                .locator(`${state} button, ${state} a`)
                .first();
              if (await control.count()) await focus(control);
            }
          } finally {
            writeFileSync(
              info.outputPath("requests.json"),
              JSON.stringify(requests, null, 2),
            );
          }
          expect(errors).toEqual([]);
          expect(requests.every((request) => request.method === "GET")).toBe(
            true,
          );
        });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock analytics popup actual text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      await install(page, "analytics", "ready", theme);
      await page.goto("/analytics");
      const select = page.locator(".analytics-course-select");
      await expect(select).toContainText(longTitle.trim());
      const combobox = select.getByRole("combobox");
      await combobox.focus();
      await expect(combobox).toBeFocused();
      await page.keyboard.press("Enter");
      const popup = page.locator(".el-select__popper:visible");
      const option = popup.locator(".el-select-dropdown__item").first();
      await expect(option).toBeVisible();
      const before = await option.evaluate((node) => ({
        font: parseFloat(window.getComputedStyle(node).fontSize),
        attributes: node.getAttributeNames(),
      }));
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      const after = await option.evaluate((node) => ({
        font: parseFloat(window.getComputedStyle(node).fontSize),
        width: node.clientWidth,
        scroll: node.scrollWidth,
      }));
      writeFileSync(
        info.outputPath("popup-fonts.json"),
        JSON.stringify({ before, after }, null, 2),
      );
      await popup.screenshot({
        path: info.outputPath("popup-text200.png"),
        animations: "disabled",
      });
      const bounds = await popup.boundingBox();
      expect.soft(bounds.x).toBeGreaterThanOrEqual(0);
      expect.soft(bounds.x + bounds.width).toBeLessThanOrEqual(width);
      expect.soft(after.font).toBeGreaterThanOrEqual(before.font * 1.95);
      expect.soft(after.scroll).toBeLessThanOrEqual(after.width + 1);
      await page.keyboard.press("ArrowDown");
      await page.keyboard.press("Enter");
      await expect(popup).toBeHidden();
      await expect(
        page.locator(".analytics-current-course__value"),
      ).toContainText("0%");
      await page.keyboard.press("Enter");
      await expect(popup).toBeVisible();
      await page.keyboard.press("Escape");
      await expect(popup).toBeHidden();
      await expect(combobox).toBeFocused();
    });
