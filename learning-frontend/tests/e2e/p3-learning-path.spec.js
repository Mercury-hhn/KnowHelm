import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  "../.local/teaching-core/p3-path-browser",
);
mkdirSync(output, { recursive: true });
async function setup(page, options = {}) {
  const profile = { id: 7, username: "student01", role: "STUDENT" };
  await seedSession(page, profile);
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    nodes: [
      {
        sectionId: 71,
        knowledgePointId: null,
        title: "Foundations — " + "long learning title ".repeat(6),
        type: "section",
        difficulty: 3,
        estimatedMinutes: 27,
        completed: false,
      },
      {
        sectionId: 72,
        knowledgePointId: null,
        title: "Practice",
        type: "section",
        difficulty: 4,
        estimatedMinutes: 0,
        completed: false,
      },
    ],
    patches: [],
    ...options,
  };
  await page.route("**/api/**", async (route) => {
    const req = route.request(),
      path = new URL(req.url()).pathname;
    if (path === "/api/auth/me") return fulfillApi(route, profile);
    if (path === "/api/enrollments")
      return fulfillApi(
        route,
        state.empty
          ? []
          : [
              { id: 7, title: "Structures" },
              { id: 8, title: "Algorithms" },
            ],
      );
    if (path === "/api/learning-paths/my") return fulfillApi(route, []);
    if (path.startsWith("/api/learn/mastery/"))
      return fulfillApi(route, null, state.masteryFailure ? 502 : 200);
    if (path.startsWith("/api/learning-paths/course/")) {
      const id = Number(path.split("/").pop());
      return fulfillApi(
        route,
        {
          id: id + 10,
          courseId: id,
          progressPercent: id === 7 ? 0 : null,
          pathType: "DEFAULT",
          status: "ACTIVE",
          path:
            id === 7
              ? state.nodes.map((n, i) => ({
                  id: n.sectionId,
                  order: i + 1,
                  name: n.title,
                  type: n.type,
                  status: n.completed ? "mastered" : "pending",
                  description: `预计 ${n.estimatedMinutes} 分钟`,
                  prerequisites: [],
                }))
              : [
                  {
                    id: 81,
                    name: "Other course node",
                    order: 1,
                    type: "section",
                    status: "pending",
                  },
                ],
        },
        state.deny ? 403 : 200,
      );
    }
    if (path === "/api/learning-paths/17/nodes") {
      const body = req.postDataJSON();
      state.patches.push(body);
      if (!state.failure || state.persistDespiteFailure)
        state.nodes = body.nodes;
      return fulfillApi(
        route,
        state.emptySave ? null : { id: 17, courseId: 7 },
        state.failure || 200,
      );
    }
    if (path === "/api/learning-paths/17")
      return fulfillApi(route, {
        path: { id: 17, courseId: 7, pathData: JSON.stringify(state.nodes) },
        progress: [],
      });
    if (path === "/api/courses/7")
      return fulfillApi(route, {
        id: 7,
        sections: [
          { id: 71, title: "Foundations" },
          { id: 72, title: "Practice" },
          { id: 73, title: "Review" },
        ],
      });
    return fulfillApi(route, []);
  });
  return state;
}
const edit = (page) => page.locator(".edit-actions button").first();
const save = (page) => page.locator(".edit-actions .mini-btn--primary");
const reorder = (page) =>
  page.locator(".edit-node").first().locator(".icon-btn").nth(1).click();
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`path ${width} ${theme} real node metadata and keyboard save`, async ({
      page,
    }) => {
      const state = await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/learning-path");
      await expect(page.locator(".path-node")).toHaveCount(2);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await expect(
        page.locator(".path-summary__progress-meta strong"),
      ).toHaveText("0%");
      await edit(page).focus();
      await page.keyboard.press("Enter");
      await expect(page.locator(".edit-node")).toHaveCount(2);
      await reorder(page);
      await save(page).focus();
      await page.keyboard.press("Enter");
      await expect(page.locator(".editor-notice[role=status]")).toContainText(
        "saved and verified",
      );
      expect(state.patches).toHaveLength(1);
      expect(state.patches[0].nodes.map((n) => n.estimatedMinutes)).toEqual([
        0, 27,
      ]);
      expect(state.patches[0].nodes.every((n) => !n.completed)).toBe(true);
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
test("403 path failure is distinct from empty and recovers", async ({
  page,
}) => {
  const state = await setup(page, { deny: true });
  await page.goto("/learning-path");
  await expect(page.locator(".path-error-state")).toBeVisible();
  await expect(page.locator(".empty-state")).toHaveCount(0);
  state.deny = false;
  await page.locator(".path-error-state button").click();
  await expect(page.locator(".path-node")).toHaveCount(2);
  expect(state.patches).toHaveLength(0);
});
test("empty enrollment creates no path and makes no writes", async ({
  page,
}) => {
  const state = await setup(page, { empty: true });
  const requests = [];
  page.on("request", (r) => requests.push(new URL(r.url()).pathname));
  await page.goto("/learning-path");
  await expect(page.locator(".empty-state")).toBeVisible();
  expect(
    requests.filter((p) => p.startsWith("/api/learning-paths/course/")),
  ).toHaveLength(0);
  expect(state.patches).toHaveLength(0);
});
test("unknown save locks duplicates and recovers only through matching GET", async ({
  page,
}) => {
  const state = await setup(page, {
    failure: 502,
    persistDespiteFailure: true,
  });
  await page.goto("/learning-path");
  await edit(page).click();
  await reorder(page);
  await save(page).click();
  await expect(page.locator(".editor-notice[role=alert]")).toContainText(
    "unconfirmed",
  );
  await expect(save(page)).toBeDisabled();
  await page.getByRole("button", { name: "Read back", exact: true }).click();
  await expect(page.locator(".editor-notice[role=status]")).toContainText(
    "matches the draft",
  );
  expect(state.patches).toHaveLength(1);
});
test("403 save keeps draft and cancelled leave preserves it", async ({
  page,
}) => {
  const state = await setup(page, { failure: 403 });
  await page.goto("/learning-path");
  await edit(page).click();
  await reorder(page);
  await save(page).click();
  await expect(page.locator(".editor-notice[role=alert]")).toBeVisible();
  await expect(save(page)).toBeEnabled();
  await page.locator(".edit-actions button").first().click();
  await expect(page.locator(".el-message-box")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.locator(".edit-node")).toHaveCount(2);
  expect(state.patches).toHaveLength(1);
});
test("course selector uses the selected course and partial mastery failure is explicit", async ({
  page,
}) => {
  await setup(page, { masteryFailure: true });
  await page.goto("/learning-path");
  await expect(
    page.locator(".mastery-summary-card [role=alert]"),
  ).toBeVisible();
  await page.locator(".course-selector__control").click();
  await page.getByRole("option").filter({ hasText: "Algorithms" }).click();
  await expect(page.locator(".node-name")).toHaveText("Other course node");
  await expect(
    page.locator(".path-summary__progress-meta strong"),
  ).not.toHaveText("0%");
});
test("200 percent text and reduced motion preserve editor layout and keyboard", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/learning-path");
  await edit(page).click();
  const label = page.locator(".edit-node-info strong").first();
  const before = await label.evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await label.evaluate((el) =>
    parseFloat(window.getComputedStyle(el).fontSize),
  );
  expect(after).toBeGreaterThanOrEqual(before * 1.99);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await page.locator(".edit-node").first().locator(".icon-btn").nth(1).focus();
  await page.keyboard.press("Enter");
  await expect(label).toHaveText("Practice");
  expect(
    await label.evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
  ).toBe(true);
  writeFileSync(
    resolve(output, "text200.json"),
    JSON.stringify({ before, after }, null, 2),
  );
  await page.screenshot({
    path: resolve(output, "390-text200.png"),
    fullPage: true,
  });
});

test("selected learning path text retains contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/learning-path");
  await expect(page.locator(".path-node")).toHaveCount(2);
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
        ".course-selector__label",
        ".course-selector__control .el-select__selected-item",
        ".path-summary__course",
        ".path-summary__hint",
        ".status-pill",
        ".node-name",
        ".node-desc",
        ".node-action",
        ".node-meta-chip",
        ".mastery-summary-card__title",
        ".mastery-summary-card__headline",
        ".mastery-summary-card__hint",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.learning-path-page ${selector}`),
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
