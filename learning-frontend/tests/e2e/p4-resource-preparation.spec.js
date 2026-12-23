import { Buffer } from "node:buffer";
import { test, expect } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const folder = `D:/biyesheji/xuexitong/.local/teaching-core/p4-resource-browser-${process.env.PLAYWRIGHT_RUN_ID || Date.now()}`;
mkdirSync(folder, { recursive: true });
const title = "Synthetic resource " + "long-filename-".repeat(18) + ".pdf";
async function setup(page, options = {}) {
  await seedSession(page, {
    id: 9103,
    username: "synthetic-resource-teacher",
    role: "TEACHER",
  });
  const calls = [];
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const req = route.request(),
      path = new URL(req.url()).pathname;
    calls.push({ method: req.method(), path });
    if (path === "/api/auth/me")
      return fulfillApi(route, {
        id: 9103,
        username: "synthetic-resource-teacher",
        role: "TEACHER",
      });
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 7, title: "Synthetic course" },
        { id: 8, title: "Synthetic other course" },
      ]);
    if (path.endsWith("/sections"))
      return fulfillApi(route, [{ id: 71, title: "Synthetic section" }]);
    if (path === "/api/resources" && req.method() === "GET")
      return fulfillApi(
        route,
        options.denied
          ? null
          : [
              {
                id: 41,
                courseId: 7,
                sectionId: 71,
                url: "/files/synthetic.pdf",
                fileName: title,
                type: "pdf",
                size: null,
                knowledgeStatus: "FAILED",
              },
            ],
        options.denied ? 403 : 200,
      );
    if (path === "/api/resources/upload")
      return fulfillApi(
        route,
        options.lost ? null : { id: 42, indexingStatus: "FAILED" },
        options.lost ? 502 : 200,
      );
    if (path === "/api/knowledge-assets")
      return fulfillApi(route, [
        {
          id: 51,
          courseId: 7,
          resourceId: 41,
          title,
          assetKind: "RESOURCE_FILE",
          chunkCount: null,
          status: "FAILED",
          textPreview: "Synthetic preview",
        },
      ]);
    if (path.endsWith("/ai-profile") && req.method() === "GET")
      return fulfillApi(
        route,
        options.aiDenied
          ? null
          : {
              enabled: false,
              personaName: "Synthetic assistant",
              tone: "friendly",
            },
        options.aiDenied ? 403 : 200,
      );
    if (path.endsWith("/ai-profile") && req.method() === "PUT")
      return fulfillApi(route, null, 502);
    if (req.method() !== "GET")
      throw Error(`Unexpected external operation ${path}`);
    return fulfillApi(route, []);
  });
  await page.goto("/teach/resources");
  return calls;
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock resource preparation ${width} ${theme}`, async ({ page }) => {
      await page.setViewportSize({ width, height: 900 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const calls = await setup(page);
      await expect(page.locator(".resource-card")).toHaveCount(1);
      await page.evaluate((theme) => {
        document.documentElement.dataset.theme = theme;
        localStorage.setItem("app-theme", theme);
      }, theme);
      await expect(page.locator(".resource-name")).toHaveText(title);
      await expect(page.locator(".resource-meta")).toContainText("--");
      expect(
        await page
          .locator(".teach-resources-page")
          .evaluate((n) => n.scrollWidth <= n.clientWidth + 1),
      ).toBe(true);
      await page.locator(".more-btn").click();
      await page.getByRole("menuitem", { name: /编辑/ }).click();
      await expect(page.getByRole("dialog")).toBeVisible();
      await page.keyboard.press("Tab");
      expect(
        await page
          .getByRole("dialog")
          .evaluate((n) => n.contains(document.activeElement)),
      ).toBe(true);
      expect(
        await page
          .getByRole("dialog")
          .locator(".el-select__wrapper")
          .first()
          .evaluate((node) => {
            const text = node.querySelector(".el-select__selected-item");
            const luminance = (rgb) => {
              const c = rgb
                .match(/[\d.]+/g)
                .slice(0, 3)
                .map(Number)
                .map((v) => {
                  v /= 255;
                  return v <= 0.04045
                    ? v / 12.92
                    : ((v + 0.055) / 1.055) ** 2.4;
                });
              return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
            };
            const a = luminance(window.getComputedStyle(text).color),
              b = luminance(window.getComputedStyle(node).backgroundColor);
            return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
          }),
      ).toBeGreaterThanOrEqual(4.5);
      await page.screenshot({
        path: `${folder}/resources-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await page.keyboard.press("Escape");
      await expect(page.getByRole("dialog")).not.toBeVisible();
      expect(calls.filter((c) => c.method !== "GET")).toHaveLength(0);
      await page.goto("/teach/knowledge-assets");
      await expect(page.locator(".asset-card")).toHaveCount(1);
      await expect(
        page.locator(".asset-stats .asset-stat").last(),
      ).toContainText("--");
      expect(
        await page
          .locator(".knowledge-assets-page")
          .evaluate((n) => n.scrollWidth <= n.clientWidth + 1),
      ).toBe(true);
      await page.screenshot({
        path: `${folder}/assets-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await page.locator(".asset-source").click();
      await expect(page).toHaveURL(/resources\?courseId=7&resourceId=41/);
      await page.goto("/teach/courses/7/assistant");
      await expect(page.locator(".provider-state")).toBeVisible();
      await expect(page.locator(".el-form-item__label").first()).toHaveCSS(
        "color",
        theme === "dark" ? "rgb(180, 194, 207)" : "rgb(68, 85, 102)",
      );
      expect(
        await page
          .locator(".teach-course-workspace")
          .evaluate((n) => n.scrollWidth <= n.clientWidth + 1),
      ).toBe(true);
      await page.screenshot({
        path: `${folder}/assistant-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
    });
test("mock resource 403 is unknown not empty", async ({ page }) => {
  await setup(page, { denied: true });
  await expect(page.locator(".content-container [role=alert]")).toBeVisible();
  await expect(page.locator(".metric-chip strong").first()).toHaveText("--");
  await expect(page.locator(".empty-state")).toHaveCount(0);
});
test("mock lost upload locks duplicate", async ({ page }) => {
  const calls = await setup(page, { lost: true });
  await expect(page.locator(".resource-card")).toHaveCount(1);
  await page
    .locator("input[type=file]")
    .first()
    .setInputFiles({
      name: "synthetic.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from("synthetic"),
    });
  await expect(page.locator(".upload-queue")).toContainText(/未知|确认/);
  await expect(page.locator(".header-actions button").first()).toBeDisabled();
  expect(calls.filter((c) => c.path === "/api/resources/upload")).toHaveLength(
    1,
  );
  await expect(page.locator(".resource-card")).toHaveCount(1);
});
test("mock invalid file and saved file failed indexing", async ({ page }) => {
  const calls = await setup(page);
  await expect(page.locator(".resource-card")).toHaveCount(1);
  const input = page.locator("input[type=file]").first();
  await input.setInputFiles({
    name: "synthetic.exe",
    mimeType: "application/octet-stream",
    buffer: Buffer.from("synthetic"),
  });
  await expect(page.locator(".upload-queue")).toContainText(/失败/);
  expect(calls.filter((c) => c.path === "/api/resources/upload")).toHaveLength(
    0,
  );
  await input.setInputFiles({
    name: "synthetic.pdf",
    mimeType: "application/pdf",
    buffer: Buffer.from("synthetic"),
  });
  await expect(page.locator(".upload-queue")).toContainText(/已保存/);
  await expect(page.locator(".resource-tags")).toContainText(/失败/);
  expect(calls.filter((c) => c.path === "/api/resources/upload")).toHaveLength(
    1,
  );
});
test("mock 200 percent resources", async ({ page }) => {
  await page.setViewportSize({ width: 768, height: 900 });
  await setup(page);
  await expect(page.locator(".resource-card")).toHaveCount(1);
  await page.evaluate(() => {
    document.documentElement.style.zoom = "2";
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  await page.screenshot({
    path: `${folder}/resources-200-percent.png`,
    fullPage: true,
    animations: "disabled",
  });
});

test("mock AI permission refusal has no editable defaults", async ({
  page,
}) => {
  await setup(page, { aiDenied: true });
  await page.goto("/teach/courses/7/assistant");
  await expect(page.locator(".ai-edit-boundary")).toHaveCount(0);
  await expect(page.locator(".hero-summary")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "刷新" }).last()).toBeVisible();
});
test("mock AI unknown save retains draft and blocks repeat write", async ({
  page,
}) => {
  const calls = await setup(page);
  await page.goto("/teach/courses/7/assistant");
  const name = page.locator(".ai-edit-boundary input.el-input__inner").first();
  await expect(name).toHaveValue("Synthetic assistant");
  await name.fill("Synthetic retained draft");
  await page.getByRole("button", { name: "保存配置", exact: true }).click();
  await expect(page.locator(".workspace-panel > [role=alert]")).toContainText(
    /未知|确认/,
  );
  await expect(name).toHaveValue("Synthetic retained draft");
  await expect(page.locator(".ai-edit-boundary")).toHaveAttribute(
    "disabled",
    "",
  );
  await expect(name).toBeDisabled();
  await expect(
    page.getByRole("button", { name: "保存配置", exact: true }),
  ).toBeDisabled();
  expect(calls.filter((c) => c.method === "PUT")).toHaveLength(1);
  await expect(
    page.locator(".workspace-panel > [role=alert]").locator("pre"),
  ).toContainText("Synthetic assistant");
});
