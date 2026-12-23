import { test, expect } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
const folder = "D:/biyesheji/xuexitong/.local/teaching-core/p3-wrong-questions";
mkdirSync(folder, { recursive: true });
test.use({ serviceWorkers: "block" });
async function setup(page, options = {}) {
  await page.route("**/ws/**", (route) => route.abort());
  await seedSession(page, { id: 2, username: "synthetic-student", role: "STUDENT" });
  let mastered = false;
  const calls = [];
  await page.route("**/api/**", async (route) => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname;
    calls.push({ method: request.method(), path, courseId: url.searchParams.get("courseId") });
    if (path === "/api/auth/me") return fulfillApi(route, { id: 2, username: "synthetic-student", role: "STUDENT" });
    if (path === "/api/enrollments") return fulfillApi(route, [{ id: 7, title: "Synthetic algorithms" }]);
    if (path === "/api/learn/wrong-questions" && request.method() === "GET") {
      if (options.denied) return fulfillApi(route, null, 403);
      return fulfillApi(route, options.empty ? [] : [{ id: 41, courseId: 7, assignmentId: 12, questionContent: "Synthetic <script>alert(1)</script> question", correctAnswer: "O(n)", userAnswer: "O(1)", mastered, reviewCount: 0 }]);
    }
    if (path === "/api/learn/wrong-questions/41" && request.method() === "PUT") {
      if (options.updateFailed) return fulfillApi(route, null, 403);
      mastered = request.postDataJSON().mastered;
      if (options.lostWrite) return fulfillApi(route, null, 502);
      return fulfillApi(route, null);
    }
    if (path.startsWith("/api/learn/wrong-questions") && request.method() !== "GET") throw new Error(`Unexpected write / AI request: ${path}`);
    return fulfillApi(route, []);
  });
  await page.goto("/wrong-questions?courseId=7");
  return calls;
}
for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    test(`mock wrong questions ${width} ${theme}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 900 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const calls = await setup(page);
      await expect(page.locator(".question-card")).toHaveCount(1);
      await page.evaluate((value) => { document.documentElement.dataset.theme = value; }, theme);
      expect(calls.find((call) => call.path === "/api/learn/wrong-questions").courseId).toBe("7");
      await expect(page.locator(".question-content")).toContainText("<script>alert(1)</script>");
      expect(await page.locator(".wrong-questions-page").evaluate((node) => node.scrollWidth <= node.clientWidth + 1)).toBe(true);
      const contrast = await page.locator(".filter-tabs .active").evaluate((node) => {
        const style = window.getComputedStyle(node);
        const luminance = (rgb) => {
          const components = rgb.match(/[\d.]+/g).slice(0, 3).map(Number).map((value) => { value /= 255; return value <= .04045 ? value / 12.92 : ((value + .055) / 1.055) ** 2.4; });
          return .2126 * components[0] + .7152 * components[1] + .0722 * components[2];
        };
        const a = luminance(style.color), b = luminance(style.backgroundColor);
        return (Math.max(a,b) + .05) / (Math.min(a,b) + .05);
      });
      expect(contrast).toBeGreaterThanOrEqual(4.5);
      await page.screenshot({ path: `${folder}/${width}-${theme}.png`, fullPage: true });
      await page.getByRole("button", { name: /开始复习/ }).click();
      await expect(page.getByRole("dialog")).toBeVisible();
      await page.keyboard.press("Tab");
      expect(await page.getByRole("dialog").evaluate((node) => node.contains(document.activeElement))).toBe(true);
      await page.keyboard.press("Escape");
      await expect(page.getByRole("dialog")).toHaveCount(0);
      await page.getByRole("button", { name: /手动/ }).click();
      await expect(page.getByRole("dialog")).toBeVisible();
      expect(await page.getByRole("dialog").evaluate((node) => node.getBoundingClientRect().width <= window.innerWidth)).toBe(true);
    });
  }
}
test("mock failure is not empty; failed review write does not advance; original assignment uses persisted ID", async ({ page }) => {
  await setup(page, { updateFailed: true });
  await page.getByRole("button", { name: /开始复习/ }).click();
  await page.getByRole("button", { name: /显示答案|查看答案/ }).click();
  const failedWrite = page.waitForResponse((response) => response.url().endsWith("/api/learn/wrong-questions/41") && response.request().method() === "PUT");
  await page.getByRole("button", { name: /已掌握|掌握了/ }).last().click();
  await failedWrite;
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.getByRole("button", { name: /查看原作业/ }).click();
  await expect(page).toHaveURL(/\/assignments\?assignmentId=12/);
});
test("mock 403 has unknown metrics and recoverable error", async ({ page }) => {
  await setup(page, { denied: true });
  await expect(page.locator(".content-panel [role=alert]")).toBeVisible();
  await expect(page.locator(".student-metric-rail__value").first()).toHaveText("--");
  await expect(page.locator(".content-panel")).not.toContainText("暂无错题");
});
test("mock 200% layout remains usable", async ({ page }) => {
  await page.setViewportSize({ width: 768, height: 900 }); await setup(page);
  await page.evaluate(() => { document.documentElement.style.zoom = "2"; });
  await expect(page.locator(".question-card")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBe(true);
  await page.screenshot({ path: `${folder}/200-percent.png`, fullPage: true });
});


test("mock empty is calculated zero and cancelled dialog retains its draft", async ({ page }) => {
  await setup(page, { empty: true });
  await expect(page.locator(".student-metric-rail__value").first()).toHaveText("0");
  await expect(page.locator(".question-card")).toHaveCount(0);
  await page.getByRole("button", { name: /手动添加/ }).first().click();
  const dialog = page.getByRole("dialog");
  await dialog.locator("textarea").first().fill("Synthetic retained draft");
  await dialog.getByRole("button", { name: /取消/ }).click();
  await page.getByRole("button", { name: /手动添加/ }).first().click();
  await expect(page.getByRole("dialog").locator("textarea").first()).toHaveValue("Synthetic retained draft");
});


test("mock 502 after persisted mastery locks repeat writes until authorized reread", async ({ page }) => {
  const calls = await setup(page, { lostWrite: true });
  await page.locator(".question-card .btn-mastery").click();
  const alert = page.locator(".content-panel [role=alert]");
  await expect(alert).toBeVisible();
  await expect(page.locator(".question-card")).toHaveCount(0);
  expect(calls.filter((call) => call.method === "PUT")).toHaveLength(1);
  await alert.getByRole("button").click();
  await expect(page.locator(".question-card .question-status")).toHaveText("已掌握");
  expect(calls.filter((call) => call.method === "PUT")).toHaveLength(1);
  expect(calls.filter((call) => call.path === "/api/learn/wrong-questions").length).toBeGreaterThan(1);
});
