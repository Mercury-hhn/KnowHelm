import { test, expect } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/p3-calendar-browser";
mkdirSync(folder, { recursive: true });
const now = new Date(),
  year = now.getFullYear(),
  month = String(now.getMonth() + 1).padStart(2, "0"),
  date = `${year}-${month}-12`;
const title = "Synthetic personal plan " + "long-title-".repeat(10);
async function setup(page, options = {}) {
  await seedSession(page, {
    id: 9235,
    username: "synthetic-calendar-student",
    role: "STUDENT",
  });
  const state = {
    rows: options.empty
      ? []
      : [
          {
            id: 1,
            title,
            date,
            time: "10:30",
            type: "study",
            note: "Synthetic note",
          },
        ],
    calls: [],
    fail: !!options.fail,
    studyFail: !!options.studyFail,
    unknown: false,
  };
  await page.context().route("**/api/**", async (route) => {
    const req = route.request(),
      u = new URL(req.url()),
      path = u.pathname;
    state.calls.push({
      path,
      method: req.method(),
      params: Object.fromEntries(u.searchParams),
    });
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, {
        id: 9235,
        username: "synthetic-calendar-student",
        role: "STUDENT",
      });
    if (path === "/api/stats/heatmap")
      return fulfillApi(
        route,
        state.studyFail
          ? null
          : {
              data: [
                { date, count: 75 },
                {
                  date: `${year}-${month === "01" ? "02" : "01"}-01`,
                  count: 999,
                },
              ],
            },
        state.studyFail ? 403 : 200,
      );
    if (path === "/api/calendar/events" && req.method() === "GET")
      return fulfillApi(
        route,
        state.fail
          ? null
          : state.rows.filter((row) =>
              row.date.startsWith(
                `${u.searchParams.get("year")}-${String(u.searchParams.get("month")).padStart(2, "0")}-`,
              ),
            ),
        state.fail ? 403 : 200,
      );
    if (path === "/api/calendar/events" && req.method() === "POST") {
      const saved = { ...req.postDataJSON(), id: 2 };
      state.rows.push(saved);
      if (state.unknown) return route.abort("failed");
      return fulfillApi(route, saved);
    }
    if (path === "/api/calendar/events/1" && req.method() === "PUT") {
      const saved = { ...req.postDataJSON(), id: 1 };
      state.rows = state.rows.map((row) => (row.id === 1 ? saved : row));
      return fulfillApi(route, saved);
    }
    if (path.startsWith("/api/calendar/events/") && req.method() === "DELETE") {
      const id = Number(path.split("/").at(-1));
      state.rows = state.rows.filter((row) => row.id !== id);
      return fulfillApi(route, null);
    }
    if (req.method() !== "GET") throw Error(`Unexpected write ${path}`);
    return fulfillApi(route, []);
  });
  return state;
}
async function ready(page) {
  await page.goto("/calendar");
  await expect(page.locator(".month-agenda")).toBeVisible();
}
async function open(page) {
  await page.locator(".calendar-header__actions .btn-primary").click();
  await expect(page.getByRole("dialog")).toBeVisible();
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock calendar ${width} ${theme}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 950 });
      await setup(page);
      await ready(page);
      await page.evaluate(
        (theme) => (document.documentElement.dataset.theme = theme),
        theme,
      );
      await expect(page.locator(".calendar-insights strong").nth(0)).toHaveText(
        "1",
      );
      await expect(page.locator(".calendar-insights strong").nth(1)).toHaveText(
        "1",
      );
      await page.locator(".agenda-event").click();
      await expect(page.locator(".event-title")).toHaveText(title);
      await expect(page.locator(".day-detail")).toHaveCSS("opacity", "1");
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await page.screenshot({
        path: `${folder}/${width}-${theme}.png`,
        fullPage: true,
      });
      await open(page);
      await page.locator("#calendar-event-title").fill(title);
      await expect(page.locator("#calendar-event-title")).toBeFocused();
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await page.screenshot({
        path: `${folder}/${width}-${theme}-dialog.png`,
        fullPage: true,
      });
    });
test("mock calendar complete create edit delete lifecycle", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  await open(page);
  await page.locator("#calendar-event-title").fill("Created synthetic plan");
  await page.locator(".event-form button[type=submit]").click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.locator(".agenda-event")).toHaveCount(2);
  await page.locator(".agenda-event").filter({ hasText: title }).click();
  await page.locator(".edit-btn").click();
  await page.locator("#calendar-event-title").fill("Edited synthetic plan");
  await page.locator(".event-form button[type=submit]").click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page
    .locator(".agenda-event")
    .filter({ hasText: "Edited synthetic plan" })
    .click();
  await page.locator(".delete-btn").click();
  await page.locator(".el-message-box__btns button").last().click();
  await expect(page.locator(".agenda-event")).toHaveCount(1);
  expect(state.calls.filter((c) => c.method === "POST")).toHaveLength(1);
  expect(state.calls.filter((c) => c.method === "PUT")).toHaveLength(1);
  expect(state.calls.filter((c) => c.method === "DELETE")).toHaveLength(1);
});
test("mock calendar unknown create blocks retry and resolves only with explicit readback", async ({
  page,
}) => {
  const state = await setup(page);
  state.unknown = true;
  await ready(page);
  await open(page);
  await page.locator("#calendar-event-title").fill("Unknown synthetic plan");
  await page.locator(".event-form button[type=submit]").click();
  await expect(page.locator(".event-form button[type=submit]")).toBeDisabled();
  await expect(page.getByRole("dialog")).toContainText("操作结果尚未确认");
  await page.locator(".modal-header .close-btn").click();
  await page.locator(".el-message-box__btns button").last().click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.getByRole("button", { name: "回读核对", exact: true }).click();
  await expect(page.locator(".agenda-event")).toHaveCount(2);
  await expect(
    page.getByRole("button", {
      name: "已核对，放弃本地待确认操作",
      exact: true,
    }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "已核对，放弃本地待确认操作", exact: true })
    .click();
  await page.locator(".el-message-box__btns button").last().click();
  await expect(
    page.getByRole("button", { name: "回读核对", exact: true }),
  ).toHaveCount(0);
  expect(state.calls.filter((c) => c.method === "POST")).toHaveLength(1);
});
test("mock calendar full failure recovers, partial failure stays unknown and real empty stays zero", async ({
  page,
}) => {
  const state = await setup(page, { fail: true, studyFail: true, empty: true });
  await page.goto("/calendar");
  await expect(page.locator(".calendar-state--error")).toBeVisible();
  await expect(page.locator(".calendar-insights strong")).toHaveText([
    "—",
    "—",
    "—",
  ]);
  state.fail = false;
  await page.locator(".calendar-state--error button").click();
  await expect(page.locator(".month-agenda")).toBeVisible();
  await expect(page.locator(".calendar-insights strong")).toHaveText([
    "0",
    "—",
    "—",
  ]);
  await expect(page.locator(".month-agenda")).toContainText("本月没有个人计划");
});
test("mock calendar keyboard draft cancellation and 200 percent reflow with reduced motion", async ({
  page,
}) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await setup(page);
  await ready(page);
  await page.evaluate(() => (document.documentElement.style.zoom = "2"));
  await open(page);
  await page.locator("#calendar-event-title").fill("Keep this draft");
  await page.keyboard.press("Escape");
  await page.locator(".el-message-box__btns button").first().click();
  await expect(page.locator(".el-message-box")).toBeHidden();
  await expect(page.locator("#calendar-event-title")).toHaveValue(
    "Keep this draft",
  );
  await page.locator(".event-form button[type=submit]").focus();
  await page.keyboard.press("Tab");
  await expect(page.locator(".modal-header .close-btn")).toBeFocused();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  expect(
    await page
      .locator(".modal-content")
      .evaluate((el) => el.scrollHeight > el.clientHeight),
  ).toBe(true);
  await page.screenshot({
    path: `${folder}/200-percent-reduced.png`,
    fullPage: true,
  });
});
test("mock calendar actual font size 200 percent doubles text without clipping", async ({
  page,
}) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await setup(page);
  await ready(page);
  const heading = page.locator(".month-agenda h2"),
    before = await heading.evaluate((el) =>
      parseFloat(window.getComputedStyle(el).fontSize),
    );
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await heading.evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  expect(after / before).toBeCloseTo(2, 1);
  await expect(page.locator(".agenda-event")).toBeVisible();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await open(page);
  await page.locator("#calendar-event-title").fill("Large text draft");
  const dateFits = await page.locator("#calendar-event-date").evaluate((el) => {
    const canvas = document.createElement("canvas"),
      ctx = canvas.getContext("2d");
    ctx.font = window.getComputedStyle(el).font;
    return ctx.measureText(el.value).width <= el.clientWidth;
  });
  expect(dateFits).toBe(true);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  const modal = page.getByRole("dialog");
  await page
    .locator(".event-form button[type=submit]")
    .scrollIntoViewIfNeeded();
  await expect(
    page.locator(".event-form button[type=submit]"),
  ).toBeInViewport();
  expect(
    await modal.evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
  ).toBe(true);
  await page.screenshot({
    path: `${folder}/font-size-200-percent.png`,
    fullPage: true,
  });
});
