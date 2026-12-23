import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const folder = resolve(
  process.cwd(),
  "../.local/teaching-core/notices-browser",
);
mkdirSync(folder, { recursive: true });
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    status: options.status || 200,
    metaStatus: options.metaStatus || 200,
    writes: [],
    count: 2,
    history: [
      {
        id: 11,
        type: "ASSIGNMENT",
        title: "A learning task requiring attention",
        content: "Long synthetic notification ".repeat(12),
        read: false,
        createdAt: "2026-10-31T10:00:00",
      },
    ],
  };
  await page.route("**/api/**", async (route) => {
    const { pathname: p } = new URL(route.request().url());
    const method = route.request().method();
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (method !== "GET") {
      state.writes.push(`${method} ${p}`);
      if (options.denyWrite) return fulfillApi(route, null, 403);
      if (p.endsWith("/read")) {
        state.count = 1;
        state.history[0].read = true;
      }
      return fulfillApi(route, null);
    }
    if (p.endsWith("/history"))
      return fulfillApi(route, state.history, state.status);
    if (p.endsWith("/unread-count"))
      return fulfillApi(route, { count: state.count }, state.metaStatus);
    if (p.endsWith("/missed")) return fulfillApi(route, [], state.metaStatus);
    if (p === "/api/notices")
      return fulfillApi(route, [
        {
          id: 1,
          title: "Synthetic course announcement",
          content: "A readable long announcement. ".repeat(12),
          createdAt: "2026-10-31T10:00:00",
          creatorName: "Synthetic teacher",
          priority: "NORMAL",
        },
      ]);
    return fulfillApi(route, []);
  });
  return state;
}
const noOverflow = async (page) =>
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);

test("selected notice text and controls retain contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/notices");
  await expect(page.locator(".notice-card")).toHaveCount(1);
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
        ".system-title",
        ".system-subtitle",
        ".system-stat-copy small",
        ".system-stat-copy strong",
        ".system-stat-copy span",
        ".notices-tabs button",
        ".action-link",
        ".notice-title",
        ".notice-content",
        ".side-card-desc",
        ".side-btn",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.notices-page ${selector}`),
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
  writeFileSync(`${folder}/contrast.json`, JSON.stringify(evidence, null, 2));
});

test("denied inbox and metadata remain unavailable until explicit retry", async ({
  page,
}) => {
  const state = await setup(page, { status: 403, metaStatus: 500 });
  await page.goto("/notices");
  await expect(page.locator(".tab-content [role=alert]")).toContainText(
    "permission",
  );
  await expect(page.locator(".system-stat-copy strong").first()).toHaveText(
    "--",
  );
  await expect(page.locator(".tab-content .empty-state")).toHaveCount(0);
  state.status = 200;
  state.metaStatus = 200;
  await page
    .locator(".tab-content")
    .getByRole("button", { name: "Retry" })
    .click();
  await expect(page.locator(".notice-card")).toHaveCount(1);
  await page
    .locator(".section-error")
    .getByRole("button", { name: "Retry" })
    .click();
  await expect(page.locator(".system-stat-copy strong").first()).toHaveText(
    "2",
  );
});

test("keyboard read uses confirmed server counts and denied deletion remains visible", async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto("/notices");
  const card = page.locator(".notice-card");
  await card.focus();
  await page.keyboard.press("Enter");
  await expect(page.locator(".system-stat-copy strong").first()).toHaveText(
    "1",
  );
  await expect(card).not.toHaveClass(/unread/);
  expect(state.writes).toEqual(["PUT /api/notifications/11/read"]);
});

test("denied writes keep notification truth", async ({ page }) => {
  const state = await setup(page, { denyWrite: true });
  await page.goto("/notices");
  await page.locator(".delete-btn").click();
  await expect(page.locator(".notice-card")).toHaveCount(1);
  await expect(page.locator(".system-stat-copy strong").first()).toHaveText(
    "2",
  );
  expect(state.writes).toEqual(["DELETE /api/notifications/11"]);
});

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    test(`notices ${width} ${theme} and announcement detail`, async ({
      page,
    }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/notices");
      await expect(page.locator(".notice-card")).toHaveCount(1);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/notices-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await page.locator(".notices-tabs button").nth(1).click();
      await page.locator(".announcement-card").click();
      await expect(page.locator(".el-dialog")).toBeVisible();
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/detail-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
    });
  }

test("notices remains navigable with 200 percent text and reduced motion", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 768, height: 1000 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/notices");
  await expect(page.locator(".notice-card")).toHaveCount(1);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "32px";
  });
  await noOverflow(page);
  const tab = page.locator(".notices-tabs button").nth(1);
  await tab.focus();
  await page.keyboard.press("Enter");
  await expect(tab).toHaveAttribute("aria-pressed", "true");
  await page.screenshot({
    path: `${folder}/notices-text200-reduced.png`,
    fullPage: true,
    animations: "disabled",
  });
});
