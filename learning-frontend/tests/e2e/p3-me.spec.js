import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";
import { mkdirSync, writeFileSync } from "node:fs";
test.use({ serviceWorkers: "block" });
const folder = "D:/biyesheji/xuexitong/.local/teaching-core/me-browser";
mkdirSync(folder, { recursive: true });
async function setup(page, options = {}) {
  const account = {
    id: 2,
    username: "student01",
    nickname: "Interdisciplinary learner",
    role: "STUDENT",
  };
  await seedSession(page, account);
  await page.addInitScript(() => {
    localStorage.setItem("locale", "en-US");
    if (!localStorage.getItem("app-theme"))
      localStorage.setItem("app-theme", "light");
  });
  const state = {
    profileStatus: options.profileStatus || 200,
    refreshStatus: options.refreshStatus || 200,
    posts: 0,
    profileGets: 0,
  };
  await page.route("**/*", async (route) => {
    const request = route.request(),
      p = new URL(request.url()).pathname;
    if (!p.startsWith("/api/")) return route.continue();
    if (p === "/api/auth/me") return fulfillApi(route, account);
    if (p === "/api/profile/me/refresh") {
      state.posts++;
      return fulfillApi(route, null, state.refreshStatus);
    }
    if (p === "/api/profile/me") {
      state.profileGets++;
      return fulfillApi(
        route,
        {
          totalStudySeconds: 7200,
          streakDays: 0,
          aiSessionCount: 0,
          aiSessionRatio: 0,
          activeDays7d: 2,
          activeDays30d: 5,
          topCourseTags: ["Evidence-based interdisciplinary practice"],
          weakTopics: ["Reasoning from observational evidence"],
          learningStyle: "visual",
        },
        state.profileStatus,
      );
    }
    if (p === "/api/enrollments")
      return fulfillApi(route, [{ id: 1, title: "Evidence-based course" }]);
    if (p === "/api/stats/student/dashboard")
      return fulfillApi(route, {
        submittedAssignments: 0,
        studyDates: [
          "2026-10-25",
          "2026-10-26",
          "2026-10-27",
          "2026-10-28",
          "2026-10-29",
          "2026-10-30",
          "2026-10-31",
        ],
        studyHours: [0, 1, 0, null, 0.5, 0, 0],
      });
    if (p === "/api/assignments/learning")
      return fulfillApi(route, [
        {
          id: 1,
          title:
            "Critically evaluate cross-disciplinary evidence — a long assignment title",
          courseTitle: "Evidence-based interdisciplinary practice",
          submitted: false,
          deadline: "2026-11-02",
        },
        {
          id: 2,
          title: "Submitted short response",
          courseTitle: "Evidence-based course",
          submitted: true,
          score: 0,
        },
      ]);
    return fulfillApi(route, []);
  });
  return state;
}
async function ready(page) {
  await page.goto("/me");
  await expect(page.locator(".profile-content")).toBeVisible();
  await expect(page.locator(".me-page")).toHaveAttribute("aria-busy", "false");
}
async function noOverflow(page) {
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
}
async function theme(page, value) {
  await page.evaluate((value) => {
    localStorage.setItem("app-theme", value);
    window.dispatchEvent(
      new window.StorageEvent("storage", { key: "app-theme", newValue: value }),
    );
  }, value);
  await expect(page.locator("html")).toHaveAttribute("data-theme", value);
}
for (const width of [390, 768, 1440])
  for (const mode of ["light", "dark"])
    test(`Me rendering ${width} ${mode}`, async ({ page }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 1000 });
      const errors = [];
      page.on("pageerror", (e) => errors.push(e.message));
      await ready(page);
      await theme(page, mode);
      await noOverflow(page);
      await expect(page.locator(".chart-label").first()).toHaveText("10/25");
      await expect(page.locator(".summary-value")).toHaveText("--");
      expect(
        await page
          .locator(".chart-bar")
          .nth(1)
          .evaluate((el) => el.getBoundingClientRect().height),
      ).toBeGreaterThan(40);
      await expect(page.locator(".card-value").nth(2)).toHaveText("0");
      await page.screenshot({
        path: `${folder}/me-${width}-${mode}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await page.locator(".me-page .action-btn").click();
      await expect(page.getByRole("dialog")).toBeVisible();
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/me-settings-${width}-${mode}.png`,
        fullPage: true,
        animations: "disabled",
      });
      expect(errors).toEqual([]);
    });
test("Me profile permission error retries without invented zeros", async ({
  page,
}) => {
  const state = await setup(page, { profileStatus: 403 });
  await page.goto("/me");
  await expect(page.locator(".me-page .page-alert").first()).toBeVisible();
  await expect(page.locator(".card-value").first()).toHaveText("--h");
  state.profileStatus = 200;
  await page.locator(".page-alert__action").first().click();
  await expect(page.locator(".profile-content")).toBeVisible();
  await expect(page.locator(".card-value").first()).toHaveText("2h");
});
test("Me uncertain refresh reconciles only with GET before another write", async ({
  page,
}) => {
  const state = await setup(page, { refreshStatus: 500 });
  await ready(page);
  await page.locator(".refresh-btn").click();
  await expect(page.locator(".refresh-btn")).toBeDisabled();
  expect(state.posts).toBe(1);
  const before = state.profileGets;
  await page.locator(".page-alert__action").click();
  await expect(page.locator(".refresh-btn")).toBeEnabled();
  expect(state.profileGets).toBeGreaterThan(before);
  expect(state.posts).toBe(1);
});
test("Me immediate theme uses canonical storage and persists across reload", async ({
  page,
}) => {
  await setup(page);
  await ready(page);
  await page.locator(".me-page .action-btn").focus();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog")).toBeVisible();
  const toggle = page.getByRole("switch");
  await toggle.focus();
  await page.keyboard.press("Space");
  await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
  expect(await page.evaluate(() => localStorage.getItem("app-theme"))).toBe(
    "dark",
  );
  await page.keyboard.press("Escape");
  await page.reload();
  await expect(page.locator(".profile-content")).toBeVisible();
  await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
  await expect(page.locator("html")).toHaveClass(/dark/);
});
test("Me English 200 percent text, reduced motion and keyboard settings remain usable", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 768, height: 1100 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await ready(page);
  await page.evaluate(() => (document.documentElement.style.fontSize = "32px"));
  await noOverflow(page);
  await page.locator(".me-page .action-btn").focus();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("dialog")).toBeVisible();
  await noOverflow(page);
  await page.screenshot({
    path: `${folder}/me-english-text200-reduced.png`,
    fullPage: true,
    animations: "disabled",
  });
});

test("Me selected ordinary text contrast reaches 4.5 in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await ready(page);
  const evidence = [];
  for (const mode of ["light", "dark"]) {
    await theme(page, mode);
    for (const modal of [false, true]) {
      if (modal) {
        await page.locator(".me-page .action-btn").click();
        await expect(page.getByRole("dialog")).toBeVisible();
      }
      await page.waitForTimeout(400);
      const values = await page.evaluate((modal) => {
        const rgba = (value) => {
          if (!/^rgba?\(/.test(value))
            throw new Error(`Unsupported contrast color: ${value}`);
          const numbers = value.match(/[\d.]+/g)?.map(Number) || [0, 0, 0];
          return [numbers[0], numbers[1], numbers[2], numbers[3] ?? 1];
        };
        const blend = (a, b) => [
          ...a.slice(0, 3).map((v, i) => v * a[3] + b[i] * (1 - a[3])),
          1,
        ];
        const bg = (element) => {
          let result = [255, 255, 255, 1];
          let unresolvedImages = [];
          const parents = [];
          for (let el = element; el; el = el.parentElement) parents.unshift(el);
          for (const el of parents) {
            const style = window.getComputedStyle(el);
            const color = rgba(style.backgroundColor);
            if (color[3] === 1) unresolvedImages = [];
            if (style.backgroundImage !== "none")
              unresolvedImages.push(style.backgroundImage);
            if (style.opacity !== "1")
              throw new Error(
                `Unsupported ancestor opacity ${el.className} ${style.opacity}`,
              );
            result = blend(color, result);
          }
          if (unresolvedImages.length)
            throw new Error(
              `Contrast target has image/gradient background: ${element.className}`,
            );
          return result;
        };
        const lum = (color) =>
          color
            .slice(0, 3)
            .map((v) => {
              v /= 255;
              return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
            })
            .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
        const ratio = (a, b) => {
          const x = lum(a),
            y = lum(b);
          return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
        };

        const selectors = modal
          ? [".settings-note", ".setting-label"]
          : [
              ".card-label",
              ".card-hint",
              ".item-label",
              ".item-value",
              ".activity-title",
              ".activity-course",
              ".tag--soft",
              ".view-all",
              ".deadline",
              ".chart-label",
              ".chart-value",
              ".quick-link",
            ];
        return selectors.flatMap((selector) => {
          const elements = [...document.querySelectorAll(selector)].filter(
            (el) =>
              el.getClientRects().length &&
              el.textContent.trim() &&
              !el.closest('[aria-hidden="true"]') &&
              window.getComputedStyle(el).visibility !== "hidden",
          );
          if (!elements.length)
            throw new Error(`Missing visible contrast target: ${selector}`);
          return elements.map((el) => ({
            selector,
            text: el.textContent.trim(),
            ratio: ratio(
              blend(rgba(window.getComputedStyle(el).color), bg(el)),
              bg(el),
            ),
          }));
        });
      }, modal);
      evidence.push({ theme: mode, modal, values });
      if (modal) {
        await page.keyboard.press("Escape");
        await expect(page.getByRole("dialog")).not.toBeVisible();
      }
    }
  }
  writeFileSync(
    `${folder}/contrast-final.json`,
    JSON.stringify(evidence, null, 2),
  );
  expect(
    evidence.flatMap(({ theme, values }) =>
      values.filter((x) => x.ratio < 4.5).map((x) => ({ theme, ...x })),
    ),
  ).toEqual([]);
});
