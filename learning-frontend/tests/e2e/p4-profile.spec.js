import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  `../.local/teaching-core/p4-profile-browser-${process.env.PLAYWRIGHT_RUN_ID || Date.now()}`,
);
mkdirSync(output, { recursive: true });
async function setup(page, options = {}) {
  await page.route("**/ws/**", (route) => route.abort());
  await seedSession(page, { id: 7, username: "teacher01", role: "TEACHER" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    settings: { completionThreshold: 80, riskThreshold: 30 },
    posts: [],
    deny: false,
    ...options,
  };
  await page.route("**/api/**", async (route) => {
    const request = route.request(),
      path = new URL(request.url()).pathname;
    if (path === "/api/auth/me")
      return fulfillApi(route, {
        id: 7,
        username: "teacher01",
        role: "TEACHER",
      });
    if (path === "/api/profile/teacher/alerts") {
      if (request.method() === "POST") {
        state.posts.push(request.postDataJSON());
        if (state.writeFailure)
          return route.fulfill({
            status: state.writeFailure,
            contentType: "application/json",
            body: JSON.stringify({ code: state.writeFailure, data: null }),
          });
        state.settings = request.postDataJSON();
      }
      if (state.deny) return fulfillApi(route, null, 403);
      return fulfillApi(route, state.settings);
    }
    if (path === "/api/profile/teacher/refresh") {
      state.posts.push({ refresh: true });
      return fulfillApi(route, null, state.refreshFailure ? 503 : 200);
    }
    if (path === "/api/profile/teacher")
      return fulfillApi(route, {
        userId: 7,
        totalClasses: 0,
        totalLearners: null,
        activeClassrooms30d: 2,
        aiReviewSessions: 3,
        updatedAt: "2026-10-31T12:00:00",
      });
    return fulfillApi(route, []);
  });
  return state;
}
const completion = (page) => page.locator("#completion-threshold");
const save = (page) => page.locator(".alert-form button[type=submit]");
const reload = (page) => page.locator(".form-actions button[type=button]");
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`profile ${width} ${theme} actual fields and keyboard save`, async ({
      page,
    }) => {
      const state = await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/teach/profile");
      await expect(completion(page)).toHaveValue("80");
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await expect(page.locator(".stat-card strong")).toHaveText([
        "0",
        "—",
        "2",
        "3",
      ]);
      await expect(page.locator(".alert-form input")).toHaveCount(2);
      await completion(page).fill("72.5");
      await save(page).focus();
      await expect(save(page)).toBeFocused();
      await page.keyboard.press("Enter");
      await expect(page.locator(".alert-section [role=status]")).toContainText(
        "saved",
      );
      expect(state.posts).toEqual([
        { completionThreshold: 72.5, riskThreshold: 30 },
      ]);
      await expect(save(page)).toBeDisabled();
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await page.screenshot({
        path: resolve(output, `${width}-${theme}.png`),
        fullPage: true,
      });
    });
test("permission denial is distinct from defaults and can retry", async ({
  page,
}) => {
  const state = await setup(page, { deny: true });
  await page.goto("/teach/profile");
  await expect(page.locator(".alert-section [role=alert]")).toContainText(
    "could not be loaded",
  );
  await expect(completion(page)).toHaveCount(0);
  state.deny = false;
  await page.locator(".alert-section [role=alert] button").click();
  await expect(completion(page)).toHaveValue("80");
  expect(state.posts).toHaveLength(0);
});
test("rejected write preserves the draft and cancelled discard does not reload", async ({
  page,
}) => {
  const state = await setup(page, { writeFailure: 403 });
  await page.goto("/teach/profile");
  await completion(page).fill("71");
  await save(page).click();
  await expect(page.locator(".alert-section [role=alert]")).toContainText(
    "not confirmed as saved",
  );
  await expect(completion(page)).toHaveValue("71");
  await expect(save(page)).toBeEnabled();
  await reload(page).click();
  await expect(page.locator(".el-message-box")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(completion(page)).toHaveValue("71");
  expect(state.posts).toHaveLength(1);
});
test("unknown write locks duplicate submission and recovers only by matching GET", async ({
  page,
}) => {
  const state = await setup(page, { writeFailure: 502 });
  await page.goto("/teach/profile");
  await completion(page).fill("73");
  await save(page).click();
  await expect(page.locator(".alert-section")).toContainText(
    "save result is unconfirmed",
  );
  await expect(completion(page)).toHaveValue("73");
  await expect(completion(page)).toBeDisabled();
  await expect(save(page)).toBeDisabled();
  await reload(page).click();
  await expect(save(page)).toBeDisabled();
  state.settings.completionThreshold = 73;
  await reload(page).click();
  await expect(completion(page)).toBeEnabled();
  await expect(save(page)).toBeDisabled();
  await expect(page.locator(".alert-section [role=status]")).toHaveCount(0);
  expect(state.posts).toHaveLength(1);
});
test("snapshot refresh failure permits GET recovery without another mutation", async ({
  page,
}) => {
  const state = await setup(page, { refreshFailure: true });
  await page.goto("/teach/profile");
  await expect(completion(page)).toHaveValue("80");
  await page.locator(".page-header button").click();
  const notice = page.locator(".teach-profile-page > .error-state");
  await expect(notice).toContainText("refresh result is unconfirmed");
  await expect(page.locator(".page-header button")).toBeDisabled();
  await notice.locator("button").click();
  await expect(notice).toHaveCount(0);
  expect(state.posts).toEqual([{ refresh: true }]);
});
test("actual 200 percent text, reduced motion and visible focus", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/teach/profile");
  await expect(completion(page)).toHaveValue("80");
  const before = await completion(page).evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await completion(page).evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  expect(after).toBeGreaterThanOrEqual(before * 1.99);
  await completion(page).focus();
  await page.keyboard.press("Tab");
  await expect(page.locator("#risk-threshold")).toBeFocused();
  expect(
    await page
      .locator("#risk-threshold")
      .evaluate((el) => parseFloat(window.getComputedStyle(el).outlineWidth)),
  ).toBeGreaterThanOrEqual(2);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  const height = await completion(page).evaluate(
    (el) => el.clientHeight >= parseFloat(window.getComputedStyle(el).fontSize),
  );
  expect(height).toBe(true);
  writeFileSync(
    resolve(output, "text200.json"),
    JSON.stringify({ before, after, height }, null, 2),
  );
  await page.screenshot({
    path: resolve(output, "390-text200.png"),
    fullPage: true,
  });
});

test("selected teacher profile text retains contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/teach/profile");
  await expect(page.locator("#completion-threshold")).toHaveValue("80");
  const evidence = [];
  for (const theme of ["light", "dark"]) {
    await page.evaluate(
      (value) => (document.documentElement.dataset.theme = value),
      theme,
    );
    await page.waitForTimeout(350);
    const samples = await page.evaluate(() => {
      const rgba = (value) => {
        if (!/^rgba?\(/.test(value))
          throw new Error(`Unsupported color ${value}`);
        const [r, g, b, a = 1] = value.match(/[\d.]+/g).map(Number);
        return [r, g, b, a];
      };
      const blend = (a, b) => [
        ...a.slice(0, 3).map((v, i) => v * a[3] + b[i] * (1 - a[3])),
        1,
      ];
      const luminance = (rgb) =>
        rgb
          .slice(0, 3)
          .map((v) => v / 255)
          .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
          .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
      return [
        "h1",
        "h2",
        ".page-header p",
        ".stat-card span",
        ".stat-card strong",
        ".alert-section > p",
        ".alert-form label",
        ".alert-form input",
        ".page-header button",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.teach-profile-page ${selector}`),
        ].filter(
          (el) =>
            el.getClientRects().length &&
            (el.textContent.trim() || el.value) &&
            !el.closest('[aria-hidden="true"]'),
        );
        if (!nodes.length)
          throw new Error(`Missing contrast target ${selector}`);
        return nodes.map((el) => {
          let bg = [255, 255, 255, 1],
            images = [];
          const chain = [];
          for (let p = el; p; p = p.parentElement) chain.unshift(p);
          for (const p of chain) {
            const style = window.getComputedStyle(p),
              color = rgba(style.backgroundColor);
            if (style.opacity !== "1")
              throw new Error(`Unsupported opacity ${selector}`);
            if (color[3] === 1) images = [];
            if (style.backgroundImage !== "none")
              images.push(style.backgroundImage);
            bg = blend(color, bg);
          }
          if (images.length)
            throw new Error(`Unsupported gradient ${selector}`);
          const foreground = blend(rgba(window.getComputedStyle(el).color), bg);
          const a = luminance(foreground),
            b = luminance(bg);
          return {
            selector,
            text: el.textContent.trim(),
            ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
          };
        });
      });
    });
    evidence.push({ theme, samples });
    for (const sample of samples)
      expect(
        sample.ratio,
        `${theme} ${sample.selector}`,
      ).toBeGreaterThanOrEqual(4.5);
  }
  writeFileSync(
    resolve(output, "contrast.json"),
    JSON.stringify(evidence, null, 2),
  );
});
