import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  "../.local/teaching-core/p4-generator-browser",
);
mkdirSync(output, { recursive: true });
async function setup(page, options = {}) {
  await seedSession(page, { id: 7, username: "teacher01", role: "TEACHER" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = { posts: [], deny: false, ...options };
  await page.route("**/api/**", async (route) => {
    const request = route.request(),
      path = new URL(request.url()).pathname;
    if (path === "/api/auth/me")
      return fulfillApi(route, {
        id: 7,
        username: "teacher01",
        role: "TEACHER",
      });
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [{ id: 10, title: "Synthetic course" }]);
    if (path === "/api/sections")
      return state.deny
        ? fulfillApi(route, null, 403)
        : fulfillApi(route, {
            records: [{ id: 77, courseId: 10, title: "Synthetic section" }],
          });
    if (path === "/api/ai/quiz/generate") {
      state.posts.push(path);
      if (state.wait) await state.wait;
      return fulfillApi(route, {
        mock: false,
        requested: 1,
        generated: 1,
        validated: true,
        passRate: null,
        questions: [
          {
            type: "choice",
            stem: "A long synthetic question for manual review. ".repeat(6),
            options: ["Option A", "Option B"],
            answer: 1,
          },
        ],
      });
    }
    if (path === "/api/quizzes/drafts") {
      state.posts.push(path);
      state.body = request.postDataJSON();
      if (state.writeFailure)
        return route.fulfill({
          status: state.writeFailure,
          contentType: "application/json",
          body: JSON.stringify({ code: state.writeFailure, data: null }),
        });
      return fulfillApi(route, { id: 44, status: "DRAFT" });
    }
    if (path === "/api/quizzes/44")
      return fulfillApi(route, {
        quiz: {
          ...state.body.quiz,
          id: 44,
          status: state.mismatch ? "PUBLISHED" : "DRAFT",
        },
        questions: state.body.questions.map((q) => ({
          ...q,
          options: JSON.stringify(q.options),
        })),
      });
    if (path === "/api/quizzes/course/10")
      return fulfillApi(route, [
        { id: 45, title: "Synthetic section", status: "DRAFT" },
      ]);
    return fulfillApi(route, []);
  });
  return state;
}
const generateButton = (page) => page.locator(".primary-action").first();
const saveButton = (page) => page.locator(".draft-handoff__form .el-button");
async function generate(page) {
  await page.locator(".section-select").click();
  await page
    .getByRole("option", { name: "Synthetic section", exact: true })
    .click();
  await generateButton(page).click();
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`generator ${width} ${theme} review before unpublished save`, async ({
      page,
    }) => {
      const state = await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/teach/questions");
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await generate(page);
      await expect(page.locator(".question-item")).toHaveCount(1);
      await expect(page.locator(".results-stats")).toContainText("—");
      await saveButton(page).focus();
      await expect(saveButton(page)).toBeFocused();
      await page.keyboard.press("Enter");
      await expect(page.locator(".draft-handoff__saved")).toBeVisible();
      expect(
        state.posts.filter((path) => path.endsWith("/drafts")),
      ).toHaveLength(1);
      expect(state.posts.some((path) => path.endsWith("/publish"))).toBe(false);
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await expect(page.locator(".el-message")).toHaveCount(0);
      await page.screenshot({
        path: resolve(output, `${width}-${theme}.png`),
        fullPage: true,
      });
    });
test("unknown save checks server but never claims a same-title result", async ({
  page,
}) => {
  const state = await setup(page, { writeFailure: 502 });
  await page.goto("/teach/questions");
  await generate(page);
  await saveButton(page).click();
  await expect(page.locator(".draft-recovery")).toContainText("unconfirmed");
  await expect(saveButton(page)).toBeDisabled();
  await expect(page.locator(".draft-handoff__saved")).toHaveCount(0);
  await page.locator(".draft-recovery button").first().click();
  await expect(saveButton(page)).toBeDisabled();
  expect(state.posts.filter((path) => path.endsWith("/drafts"))).toHaveLength(
    1,
  );
  await page.screenshot({
    path: resolve(output, "unknown-write.png"),
    fullPage: true,
  });
});
test("known ID with mismatching server contents is not reported saved", async ({
  page,
}) => {
  await setup(page, { mismatch: true });
  await page.goto("/teach/questions");
  await generate(page);
  await saveButton(page).click();
  await expect(page.locator(".draft-recovery")).toBeVisible();
  await expect(saveButton(page)).toBeDisabled();
  await expect(page.locator(".draft-handoff__saved")).toHaveCount(0);
});
test("denied sections show an error and retry without fabricating empty scope", async ({
  page,
}) => {
  const state = await setup(page, { deny: true });
  await page.goto("/teach/questions");
  await expect(page.locator(".scope-error")).toContainText(
    "could not be loaded",
  );
  await expect(page.locator(".metric-card strong").first()).toHaveText("—");
  state.deny = false;
  await page.locator(".scope-error button").click();
  await expect(page.locator(".scope-error")).toHaveCount(0);
  await expect(page.locator(".metric-card strong").first()).toHaveText("1");
});
test("stopping generation ignores its late response and preserves manual control", async ({
  page,
}) => {
  let release;
  const wait = new Promise((resolveWait) => (release = resolveWait));
  await setup(page, { wait });
  await page.goto("/teach/questions");
  await generate(page);
  await page.locator(".stop-generation").click();
  release();
  await expect(page.locator(".stop-generation")).toHaveCount(0);
  await expect(generateButton(page)).toBeEnabled();
  await expect(page.locator(".question-item")).toHaveCount(0);
});
test("actual text doubling and reduced motion remain operable", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/teach/questions");
  await generate(page);
  await expect(page.locator(".question-item")).toHaveCount(1);
  const sizes = async () =>
    page
      .locator(".q-text, .hero-copy p")
      .evaluateAll((nodes) =>
        nodes.map((el) => parseFloat(window.getComputedStyle(el).fontSize)),
      );
  const before = await sizes();
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await sizes();
  expect(before.length).toBeGreaterThanOrEqual(2);
  before.forEach((size, i) =>
    expect(after[i]).toBeGreaterThanOrEqual(size * 1.99),
  );
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await saveButton(page).focus();
  await expect(saveButton(page)).toBeFocused();
  writeFileSync(
    resolve(output, "text200.json"),
    JSON.stringify({ before, after }, null, 2),
  );
  await page.screenshot({
    path: resolve(output, "390-text200.png"),
    fullPage: true,
  });
});

test("selected question generator text retains contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/teach/questions");
  await generate(page);
  await expect(page.locator(".question-item")).toHaveCount(1);
  await expect(page.locator(".el-message")).toHaveCount(0);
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
        ".hero-copy h2",
        ".hero-copy p",
        ".panel-kicker",
        ".mode-card strong",
        ".mode-card small",
        ".q-text",
        ".draft-handoff h4",
        ".draft-handoff p",
        ".el-form-item__label",
        ".el-select__selected-item",
        ".el-tag",
        ".el-radio-button__inner",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.question-generator ${selector}`),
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
