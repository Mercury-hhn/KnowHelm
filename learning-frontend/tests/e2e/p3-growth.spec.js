import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";

test.use({ serviceWorkers: "block" });
import { seedSession, fulfillApi } from "./helpers";

const folder = "D:/biyesheji/xuexitong/.local/teaching-core/growth-browser";
const courses = [
  {
    id: 1,
    title: "Evidence and learning — long interdisciplinary course title",
    progress: null,
  },
  { id: 2, title: "Practice with recorded zero progress", progress: 0 },
];
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    statsStatus: options.statsStatus || 200,
    achievementStatus: options.achievementStatus || 200,
    heldRadar: null,
    heldRanking: null,
    calls: [],
  };
  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const p = url.pathname;
    if (!p.startsWith("/api/")) return route.continue();
    state.calls.push(`${request.method()} ${p}`);
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (p === "/api/stats/my")
      return fulfillApi(
        route,
        state.statsStatus === 200
          ? {
              enrolled: 2,
              finished: 0,
              hours: 0,
              averageProgress: null,
              cohortAverageProgress: null,
            }
          : null,
        state.statsStatus,
      );
    if (p === "/api/enrollments") return fulfillApi(route, courses);
    if (p === "/api/stats/trends/weekly")
      return fulfillApi(route, {
        dates: ["2026-10-30", "2026-10-31"],
        personalProgress: [null, 0],
        cohortProgress: [null, null],
      });
    if (p === "/api/stats/heatmap") return fulfillApi(route, { data: [] });
    if (p === "/api/stats/knowledge-radar") {
      if (options.holdRadar && url.searchParams.get("courseId") === "1") {
        state.heldRadar = route;
        return;
      }
      return fulfillApi(route, {
        labels: ["Current course knowledge"],
        userData: [0],
        avgData: [null],
      });
    }
    if (p === "/api/leaderboard/global") {
      if (
        options.holdRanking &&
        url.searchParams.get("metric") === "progress"
      ) {
        state.heldRanking = route;
        return;
      }
      return fulfillApi(route, {
        rankings: [
          {
            userId: 9,
            username: "Unranked participant",
            rank: null,
            value: null,
            trend: null,
          },
        ],
        currentUser: { userId: 2, rank: null, value: 0, trend: null },
      });
    }
    if (p === "/api/achievements")
      return fulfillApi(
        route,
        state.achievementStatus === 200
          ? {
              achievements: [],
              unlockedCount: 0,
              totalCount: 0,
              totalPoints: 0,
            }
          : null,
        state.achievementStatus,
      );
    if (p === "/api/achievements/all") return fulfillApi(route, []);
    return fulfillApi(route, []);
  });
  return state;
}
async function noOverflow(page) {
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
}

test("analytics distinguishes unknown and zero; course switch rejects late radar", async ({
  page,
}) => {
  const state = await setup(page, { holdRadar: true });
  await page.goto("/analytics");
  const queue = page.locator(".course-queue__item");
  await expect(queue).toHaveCount(2);
  await expect(queue.first()).toContainText("Progress unavailable");
  await expect(queue.nth(1)).toContainText("Current progress 0%");
  await expect(page.locator(".analytics-page")).not.toContainText("%%");
  await expect(page.locator(".analytics-leaderboard__rank").first()).toHaveText(
    "--",
  );
  await expect.poll(() => !!state.heldRadar).toBe(true);
  await queue.nth(1).focus();
  await expect(queue.nth(1)).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.locator(".mastery-list")).toContainText(
    "Current course knowledge",
  );
  await fulfillApi(state.heldRadar, {
    labels: ["STALE COURSE PRIVATE RADAR"],
    userData: [90],
    avgData: [70],
  });
  await expect(page.locator(".analytics-page")).not.toContainText(
    "STALE COURSE PRIVATE RADAR",
  );
  await expect(page.locator(".student-course-context__name")).toContainText(
    "Practice with recorded zero progress",
  );
  expect(state.calls.every((call) => call.startsWith("GET "))).toBe(true);
});

test("analytics 403 is unavailable and retry recovers the actual zero", async ({
  page,
}) => {
  const state = await setup(page, { statsStatus: 403 });
  await page.goto("/analytics");
  await expect(page.locator(".analytics-page [role=alert]")).toContainText(
    "Failed to load study analytics",
  );
  await expect(page.locator(".student-metric-rail")).toContainText("--");
  state.statsStatus = 200;
  await page
    .locator(".analytics-page [role=alert]")
    .getByRole("button")
    .click();
  await expect(page.locator(".analytics-page [role=alert]")).toHaveCount(0);
  await expect(page.locator(".student-metric-rail")).toContainText("0h");
});

test("achievements failure has no invented points and can recover", async ({
  page,
}) => {
  const state = await setup(page, { achievementStatus: 500 });
  await page.goto("/achievements");
  await expect(page.locator(".achievements-error-state")).toBeVisible();
  await expect(page.locator(".achievement-card")).toHaveCount(0);
  await expect(page.locator(".achievements-status .progress-label")).toHaveText(
    "--",
  );
  state.achievementStatus = 200;
  await page.locator(".achievements-error-state").getByRole("button").click();
  await expect(page.locator(".achievements-error-state")).toHaveCount(0);
  await expect(page.locator(".achievements-page .empty-state")).toBeVisible();
});

test("leaderboard missing rank and value stay unknown; late metric response cannot overwrite", async ({
  page,
}) => {
  const state = await setup(page, { holdRanking: true });
  await page.goto("/leaderboard");
  await expect.poll(() => !!state.heldRanking).toBe(true);
  const duration = page.locator(".leaderboard-shell__chip--metric").first();
  await duration.focus();
  await expect(duration).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.locator(".leaderboard-podium")).toContainText(
    "Unranked participant",
  );
  await expect(page.locator(".leaderboard-podium__copy small")).toHaveText(
    "--",
  );
  await expect(page.locator(".leaderboard-podium__score")).toHaveText("--");
  await expect(
    page.locator(".leaderboard-side-card__metric strong").first(),
  ).toHaveText("--");
  await fulfillApi(state.heldRanking, {
    rankings: [
      { userId: 55, username: "STALE PRIVATE RANKING", rank: 1, value: 99 },
    ],
    currentUser: null,
  });
  await expect(page.locator(".leaderboard-shell")).not.toContainText(
    "STALE PRIVATE RANKING",
  );
});

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    test(`growth representative rendering ${width} ${theme}`, async ({
      page,
    }) => {
      await setup(page);
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.setViewportSize({ width, height: 1000 });
      for (const path of ["analytics", "achievements", "leaderboard"]) {
        await page.goto(`/${path}`);
        await expect(
          page
            .locator(
              `.${path === "analytics" ? "course-queue__item" : path === "achievements" ? "empty-state" : "leaderboard-podium"}`,
            )
            .first(),
        ).toBeVisible();
        await page.evaluate((value) => {
          document.documentElement.dataset.theme = value;
        }, theme);
        await noOverflow(page);
        await page.screenshot({
          path: `${folder}/${path}-${width}-${theme}.png`,
          fullPage: true,
          animations: "disabled",
        });
      }
      expect(errors).toEqual([]);
    });
  }

test("growth 200 percent text and reduced motion preserve keyboard controls", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 768, height: 1100 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  for (const path of ["analytics", "achievements", "leaderboard"]) {
    await page.goto(`/${path}`);
    await expect(page.locator(`.${path}-page`)).toBeVisible();
    await page.evaluate(() => {
      document.documentElement.style.fontSize = "32px";
    });
    await noOverflow(page);
    const button = page.locator(`.${path}-page button`).first();
    await button.focus();
    await expect(button).toBeFocused();
    await page.screenshot({
      path: `${folder}/${path}-english-text200-reduced.png`,
      fullPage: true,
      animations: "disabled",
    });
  }
});

test("growth ordinary text contrast meets 4.5 in both themes", async ({
  page,
}) => {
  test.setTimeout(60_000);
  await setup(page);
  const evidence = [];
  for (const theme of ["light", "dark"])
    for (const path of ["analytics", "achievements", "leaderboard"]) {
      await page.goto(`/${path}`);
      await expect(
        page.locator(".student-metric-rail__label").first(),
      ).toBeVisible();
      await expect(page.locator(".ant-spin-spinning")).toHaveCount(0);
      if (path === "analytics")
        await expect(page.locator(".mastery-item")).toBeVisible();
      if (path === "achievements")
        await expect(page.locator(".empty-state")).toBeVisible();
      if (path === "leaderboard")
        await expect(page.locator(".leaderboard-podium")).toBeVisible();
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await page.waitForTimeout(350);
      const values = await page.evaluate((path) => {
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
              throw new Error("Unsupported ancestor opacity");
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

        const selectors = [
          ".student-metric-rail__label",
          ".student-metric-rail__hint",
          ".student-metric-rail__value",
          ".student-course-context__action--primary",
          ".student-course-context__name",
          ...(path === "analytics"
            ? [
                ".analytics-panel__head h2",
                ".analytics-panel__head p",
                ".analytics-panel__eyebrow",
                ".course-queue__item strong",
                ".course-queue__item span",
                ".analytics-course-select .el-select__selected-item",
                ".analytics-current-course__value",
                ".analytics-current-course__hint",
                ".mastery-item__head strong",
                ".mastery-item__head span",
                ".mastery-item__meta",
                ".time-bar__value",
                ".time-bar__label",
                ".analytics-leaderboard__rank",
                ".analytics-leaderboard__body strong",
                ".analytics-leaderboard__body small",
                ".analytics-leaderboard__score",
              ]
            : path === "achievements"
              ? [".category-chip", ".empty-state h3", ".empty-state p"]
              : [
                  ".leaderboard-shell__title",
                  ".leaderboard-shell__subtitle",
                  ".leaderboard-shell__chip",
                  ".leaderboard-podium__copy strong",
                  ".leaderboard-podium__copy small",
                  ".leaderboard-podium__score",
                  ".leaderboard-side-card__metric strong",
                ]),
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
            throw new Error(
              `Missing visible contrast target: ${path} ${selector}`,
            );
          return elements.map((el) => ({
            selector,
            text: el.textContent.trim(),
            ratio: ratio(
              blend(rgba(window.getComputedStyle(el).color), bg(el)),
              bg(el),
            ),
          }));
        });
      }, path);
      evidence.push({ theme, path, values });
    }
  await test.info().attach("growth-rendered-contrast.json", {
    body: JSON.stringify(evidence, null, 2),
    contentType: "application/json",
  });
  writeFileSync(
    `${folder}/contrast-final.json`,
    JSON.stringify(evidence, null, 2),
  );
  expect(
    evidence.flatMap(({ theme, path, values }) =>
      values
        .filter((item) => item.ratio < 4.5)
        .map((item) => ({ theme, path, ...item })),
    ),
  ).toEqual([]);
});
