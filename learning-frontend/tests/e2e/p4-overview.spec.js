import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  `../.local/teaching-core/p4-overview-browser-${process.env.PLAYWRIGHT_RUN_ID || Date.now()}`,
);
mkdirSync(output, { recursive: true });
async function setup(page, { failure = false, empty = false } = {}) {
  await seedSession(page, { id: 7, username: "teacher01", role: "TEACHER" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = { failure };
  await page.route("**/ws/**", (route) => route.abort());
  await page.route("**/api/**", async (route) => {
    const p = new URL(route.request().url()).pathname;
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 7,
        username: "teacher01",
        role: "TEACHER",
      });
    if (state.failure) return fulfillApi(route, null, 403);
    if (p === "/api/courses/teaching")
      return fulfillApi(
        route,
        empty
          ? []
          : [
              {
                id: 11,
                title: "A long synthetic course title ".repeat(5),
                enrollCount: null,
              },
              { id: 12, title: "Second course", enrollCount: 0 },
            ],
      );
    if (p === "/api/submissions/pending")
      return fulfillApi(
        route,
        empty
          ? []
          : [
              {
                id: 21,
                assignmentId: 31,
                assignmentTitle: "Synthetic review item",
                studentName: "Synthetic student",
                courseName: "Course",
                submittedAt: "2026-10-31T12:00:00",
              },
            ],
      );
    if (p === "/api/stats/teacher/alerts")
      return fulfillApi(route, {
        alerts: empty
          ? []
          : [
              {
                type: "CUSTOM",
                title: "Review participation",
                summary: "Synthetic teacher alert text",
                occurredAt: "2026-10-31T12:00:00",
              },
            ],
      });
    if (p === "/api/teach/activity")
      return fulfillApi(
        route,
        empty
          ? []
          : [
              {
                id: 1,
                title: "Assignment published",
                summary: "Recent synthetic activity",
                timestamp: "2026-10-31T12:00:00",
              },
            ],
      );
    return fulfillApi(route, []);
  });
  return state;
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`overview ${width} ${theme} with real-shaped data`, async ({
      page,
    }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/teach/overview");
      await expect(page.locator(".context-card")).toHaveCount(2);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await expect(page.locator(".priority-task strong").nth(2)).toHaveText(
        "2",
      );
      await expect(
        page.locator(".context-card__copy span").first(),
      ).toContainText("—");
      await expect(
        page.locator(".context-card__copy span").nth(1),
      ).toContainText("0");
      await expect(
        page.getByRole("link", { name: "Open this assignment" }),
      ).toHaveAttribute("href", "/teach/assignments/31");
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
test("errors remain errors and a keyboard retry loads authorized data", async ({
  page,
}) => {
  const state = await setup(page, { failure: true });
  await page.goto("/teach/overview");
  await expect(page.locator(".hero-alert")).toBeVisible();
  await expect(page.locator(".guided-empty--error")).toHaveCount(4);
  await expect(page.locator(".hero-summary")).not.toContainText(
    "No pending items",
  );
  state.failure = false;
  await page.locator(".hero-alert__action").focus();
  await page.keyboard.press("Enter");
  await expect(page.locator(".context-card")).toHaveCount(2);
});
test("true empty lists do not show an error", async ({ page }) => {
  await setup(page, { empty: true });
  await page.goto("/teach/overview");
  await expect(page.locator(".hero-summary")).toContainText("No pending items");
  await expect(page.locator(".guided-empty--error")).toHaveCount(0);
});
test("actual doubled text and reduced motion fit mobile", async ({ page }) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/teach/overview");
  await expect(page.locator(".context-card")).toHaveCount(2);
  const target = page.locator(".page-subtitle");
  const before = await target.evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  expect(
    await target.evaluate((el) =>
      parseFloat(window.getComputedStyle(el).fontSize),
    ),
  ).toBeCloseTo(before * 2, 1);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await page.screenshot({
    path: resolve(output, "390-text200.png"),
    fullPage: true,
  });
});

test("selected teacher overview text retains contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/teach/overview");
  await expect(page.locator(".context-card")).toHaveCount(2);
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
        ".page-title",
        ".page-subtitle",
        ".hero-summary__title",
        ".hero-summary__description",
        ".priority-task strong",
        ".priority-task small",
        ".context-card__copy strong",
        ".context-card__copy span",
        ".alert-item p",
        ".timeline-text",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.teach-overview ${selector}`),
        ].filter(
          (el) =>
            el.getClientRects().length &&
            el.textContent.trim() &&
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
