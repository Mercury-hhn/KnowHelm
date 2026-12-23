import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const profile = {
  id: 9103,
  username: "synthetic-resource-text-teacher",
  role: "TEACHER",
};
const asset = {
  id: 51,
  courseId: 7,
  resourceId: 41,
  title: "合成资料 Synthetic resource " + "long-filename-".repeat(18) + ".pdf",
  assetKind: "RESOURCE_FILE",
  chunkCount: null,
  status: "FAILED",
  textPreview:
    "合成长内容，供教师核对。 Synthetic evidence for manual review. ".repeat(8),
};

async function setup(
  page,
  {
    theme = "light",
    assetsStatus = 200,
    holdAssets = false,
    empty = false,
  } = {},
) {
  await seedSession(page, profile);
  await page.addInitScript((mode) => {
    localStorage.setItem("app-theme", mode);
  }, theme);
  const calls = [];
  let release;
  const pendingAssets = new Promise((resolve) => {
    release = resolve;
  });
  const state = {
    assetsStatus,
    assets: empty ? [] : [asset],
    releaseAssets: release,
  };
  // This suite verifies local UI with HTTP fixtures; realtime delivery is separate.
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    calls.push({ path, method: request.method() });
    if (request.method() !== "GET")
      throw new Error(`Unexpected write in read-only mock: ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, profile);
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [{ id: 7, title: "合成课程 Synthetic course" }]);
    if (path.endsWith("/sections"))
      return fulfillApi(route, [
        { id: 71, title: "合成章节 Synthetic section" },
      ]);
    if (path === "/api/resources")
      return fulfillApi(route, [
        {
          id: 41,
          courseId: 7,
          sectionId: 71,
          url: "/files/synthetic.pdf",
          fileName: asset.title,
          type: "pdf",
          size: null,
          knowledgeStatus: "FAILED",
        },
      ]);
    if (path === "/api/knowledge-assets") {
      if (holdAssets) await pendingAssets;
      if (state.assetsStatus !== 200)
        return route.fulfill({
          status: state.assetsStatus,
          contentType: "application/json",
          body: JSON.stringify({
            code: state.assetsStatus,
            msg: "Synthetic read failure",
            data: null,
          }),
        });
      return fulfillApi(route, state.assets);
    }
    if (path.endsWith("/ai-profile"))
      return fulfillApi(route, {
        courseId: 7,
        enabled: false,
        personaName: "合成助手 Synthetic assistant",
        tone: "friendly",
      });
    return fulfillApi(route, []);
  });
  return { calls, state };
}

const pages = [
  {
    name: "resources",
    path: "/teach/resources",
    root: ".teach-resources-page",
    ready: ".resource-card",
    text: [
      ".page-title",
      ".page-subtitle",
      ".resource-name",
      ".resource-meta",
      ".upload-btn",
    ],
  },
  {
    name: "knowledge-assets",
    path: "/teach/knowledge-assets",
    root: ".knowledge-assets-page",
    ready: ".asset-card",
    text: [
      ".page-title",
      ".page-subtitle",
      ".asset-card__preview",
      ".asset-card__meta",
      ".asset-source",
    ],
  },
  {
    name: "course-ai",
    path: "/teach/courses/7/assistant",
    root: ".teach-course-workspace",
    ready: ".provider-state",
    text: [
      ".hero-title",
      ".hero-subtitle",
      ".panel-head h2",
      ".ai-form-group__head p",
      ".el-form-item__label",
      ".el-input__inner",
      ".el-textarea__inner",
    ],
  },
];

async function assertControlReachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  expect
    .soft(
      await control.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const target = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        return target === element || element.contains(target);
      }),
      "control center must receive a pointer hit",
    )
    .toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    for (const target of pages) {
      test(`mock ${target.name} actual text 200 percent ${width} ${theme}`, async ({
        page,
      }, testInfo) => {
        await page.setViewportSize({ width, height: 1000 });
        await page.emulateMedia({ reducedMotion: "reduce" });
        const { calls } = await setup(page, { theme });
        await page.goto(target.path);
        await expect(page.locator(target.ready)).toBeVisible();
        await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
        let dialogSamples = [];
        if (target.name === "resources") {
          await page.locator(".more-btn").click();
          await page.getByRole("menuitem", { name: /编辑/ }).click();
          await expect(page.getByRole("dialog")).toBeVisible();
          dialogSamples = await page.getByRole("dialog").evaluate((root) =>
            [
              ".dialog-banner strong",
              ".dialog-banner p",
              ".el-form-item__label",
              ".el-select__wrapper",
              ".el-button",
            ].map((selector) => ({
              selector,
              before: parseFloat(
                window.getComputedStyle(root.querySelector(selector)).fontSize,
              ),
            })),
          );
          await page.keyboard.press("Escape");
          await expect(page.getByRole("dialog")).not.toBeVisible();
        }
        const samples = await page
          .locator(target.root)
          .evaluate((root, selectors) => {
            const nodes = selectors.map((selector) => {
              const element = root.querySelector(selector);
              if (!element) throw new Error(`Missing text sample: ${selector}`);
              return {
                selector,
                element,
                before: parseFloat(window.getComputedStyle(element).fontSize),
              };
            });
            const initialRootSize = parseFloat(
              window.getComputedStyle(document.documentElement).fontSize,
            );
            document.documentElement.style.fontSize = `${initialRootSize * 2}px`;
            return nodes.map(({ selector, element, before }) => ({
              selector,
              before,
              after: parseFloat(window.getComputedStyle(element).fontSize),
              rootBefore: initialRootSize,
              rootAfter: parseFloat(
                window.getComputedStyle(document.documentElement).fontSize,
              ),
            }));
          }, target.text);
        const measurementsPath = testInfo.outputPath(
          "font-size-measurements.json",
        );
        writeFileSync(measurementsPath, JSON.stringify(samples, null, 2));
        await testInfo.attach("actual-font-size-measurements", {
          path: measurementsPath,
          contentType: "application/json",
        });
        for (const sample of samples) {
          expect
            .soft(
              sample.after,
              `${target.name} ${sample.selector} must double with user root text size`,
            )
            .toBeCloseTo(sample.before * 2, 1);
        }
        const geometry = await page.locator(target.root).evaluate((root) => ({
          pageWidth: document.documentElement.scrollWidth,
          viewportWidth: window.innerWidth,
          rootWidth: root.clientWidth,
          contentWidth: root.scrollWidth,
        }));
        const geometryPath = testInfo.outputPath("text-200-geometry.json");
        writeFileSync(geometryPath, JSON.stringify(geometry, null, 2));
        await testInfo.attach("text-200-geometry", {
          path: geometryPath,
          contentType: "application/json",
        });
        expect
          .soft(
            geometry.pageWidth,
            "page should not require horizontal scrolling",
          )
          .toBeLessThanOrEqual(geometry.viewportWidth + 1);
        expect
          .soft(
            geometry.contentWidth,
            "page content should not overflow its column",
          )
          .toBeLessThanOrEqual(geometry.rootWidth + 1);
        await testInfo.attach("actual-text-200-page", {
          body: await page.screenshot({
            path: testInfo.outputPath("actual-text-200-page.png"),
            fullPage: true,
            animations: "disabled",
          }),
          contentType: "image/png",
        });

        if (target.name === "resources") {
          await assertControlReachable(page.locator(".more-btn"));
          await page.keyboard.press("Enter");
          await page.getByRole("menuitem", { name: /编辑/ }).click();
          const dialog = page.getByRole("dialog");
          await expect(dialog).toBeVisible();
          const measuredDialog = await dialog.evaluate(
            (root, baseline) =>
              baseline.map((sample) => ({
                ...sample,
                after: parseFloat(
                  window.getComputedStyle(root.querySelector(sample.selector))
                    .fontSize,
                ),
              })),
            dialogSamples,
          );
          writeFileSync(
            testInfo.outputPath("dialog-font-size-measurements.json"),
            JSON.stringify(measuredDialog, null, 2),
          );
          for (const sample of measuredDialog) {
            expect
              .soft(
                sample.after,
                `resource dialog ${sample.selector} must double`,
              )
              .toBeCloseTo(sample.before * 2, 1);
          }
          await page.keyboard.press("Tab");
          expect(
            await dialog.evaluate((element) =>
              element.contains(document.activeElement),
            ),
          ).toBe(true);
          // Non-filterable Element Select hides its internal text input; the
          // focusable wrapper is the actual pointer/keyboard control.
          const courseInput = dialog.locator(".el-select__wrapper").first();
          await assertControlReachable(courseInput);
          await assertControlReachable(
            dialog.getByRole("button", { name: "取消", exact: true }),
          );
          await testInfo.attach("text-200-edit-dialog", {
            body: await page.screenshot({
              path: testInfo.outputPath("text-200-edit-dialog.png"),
              fullPage: true,
              animations: "disabled",
            }),
            contentType: "image/png",
          });
          await page.keyboard.press("Escape");
          await expect(dialog).not.toBeVisible();
        } else if (target.name === "knowledge-assets") {
          await assertControlReachable(page.locator(".asset-source"));
          await page.keyboard.press("Enter");
          await expect(page).toHaveURL(
            /\/teach\/resources\?courseId=7&resourceId=41/,
          );
        } else {
          const input = page
            .locator(".ai-edit-boundary input.el-input__inner")
            .first();
          await assertControlReachable(input);
          await expect(input).toHaveValue("合成助手 Synthetic assistant");
          await page.keyboard.press("Tab");
          expect(
            await page
              .locator(".ai-edit-boundary")
              .evaluate((element) => element.contains(document.activeElement)),
          ).toBe(true);
        }
        expect(
          calls.every((call) => call.method === "GET"),
          "text and keyboard inspection must not save or call a Provider",
        ).toBe(true);
      });
    }
  }
}

test("mock knowledge assets loading never renders empty or calculated zero", async ({
  page,
}) => {
  const { state, calls } = await setup(page, { holdAssets: true });
  try {
    await page.goto("/teach/knowledge-assets");
    await expect(
      page.locator(".knowledge-assets-page [role=status]"),
    ).toBeVisible();
    await expect(
      page.locator(".knowledge-assets-page .empty-state"),
    ).toHaveCount(0);
    await expect(page.locator(".asset-stat strong")).toHaveText([
      "--",
      "--",
      "--",
    ]);
    state.releaseAssets();
    await expect(page.locator(".asset-card")).toHaveCount(1);
    await expect(
      page.locator(".knowledge-assets-page [role=status]"),
    ).toHaveCount(0);
    await expect(page.locator(".asset-stat strong")).toHaveText([
      "1",
      "0",
      "--",
    ]);
    expect(
      calls.filter((call) => call.path === "/api/knowledge-assets"),
    ).toHaveLength(1);
  } finally {
    state.releaseAssets();
  }
});

for (const status of [403, 500]) {
  test(`mock knowledge assets ${status} retains unknown and retries by GET`, async ({
    page,
  }) => {
    const { state, calls } = await setup(page, { assetsStatus: status });
    await page.goto("/teach/knowledge-assets");
    const alert = page.locator(".knowledge-assets-page [role=alert]");
    await expect(alert).toBeVisible();
    await expect(alert).toContainText(status === 403 ? /权限|访问/ : /失败/);
    await expect(page.locator(".asset-stat strong")).toHaveText([
      "--",
      "--",
      "--",
    ]);
    await expect(
      page.locator(".asset-card, .knowledge-assets-page .empty-state"),
    ).toHaveCount(0);
    state.assetsStatus = 200;
    const retry = alert.getByRole("button", { name: /重试/ });
    await assertControlReachable(retry);
    await page.keyboard.press("Enter");
    await expect(page.locator(".asset-card")).toHaveCount(1);
    await expect(alert).toHaveCount(0);
    await expect(page.locator(".asset-stat strong")).toHaveText([
      "1",
      "0",
      "--",
    ]);
    expect(
      calls.filter((call) => call.path === "/api/knowledge-assets"),
    ).toHaveLength(2);
    expect(calls.every((call) => call.method === "GET")).toBe(true);
  });
}

// Keep the state matrix explicit: dimensions and theme must not turn an
// authorization/server failure into an empty or zero-valued knowledge view.
for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    for (const status of ["loading", "empty", 403, 500]) {
      test(`mock knowledge assets ${status} state at ${width} ${theme}`, async ({
        page,
      }, testInfo) => {
        await page.setViewportSize({ width, height: 1000 });
        const { state, calls } = await setup(page, {
          theme,
          assetsStatus: typeof status === "number" ? status : 200,
          holdAssets: status === "loading",
          empty: status === "empty",
        });
        try {
          await page.goto("/teach/knowledge-assets");
          await expect(page.locator("html")).toHaveAttribute(
            "data-theme",
            theme,
          );
          const root = page.locator(".knowledge-assets-page");
          if (status === "loading") {
            await expect(root.locator("[role=status]")).toBeVisible();
            await expect(
              root.locator("[role=alert], .empty-state, .asset-card"),
            ).toHaveCount(0);
          } else if (status === "empty") {
            await expect(root.locator(".empty-state")).toBeVisible();
            await expect(
              root.locator("[role=status], [role=alert], .asset-card"),
            ).toHaveCount(0);
          } else {
            await expect(root.locator("[role=alert]")).toContainText(
              status === 403 ? /权限|访问/ : /失败/,
            );
            await expect(
              root.locator("[role=status], .empty-state, .asset-card"),
            ).toHaveCount(0);
          }
          await expect(root.locator(".asset-stat strong")).toHaveText(
            status === "empty" ? ["0", "0", "0"] : ["--", "--", "--"],
          );
          const geometry = await root.evaluate((element) => ({
            content: element.scrollWidth,
            column: element.clientWidth,
            page: document.documentElement.scrollWidth,
            viewport: window.innerWidth,
          }));
          expect(geometry.content).toBeLessThanOrEqual(geometry.column + 1);
          expect(geometry.page).toBeLessThanOrEqual(geometry.viewport + 1);
          await page.screenshot({
            path: testInfo.outputPath("initial-state.png"),
            fullPage: true,
            animations: "disabled",
          });
          writeFileSync(
            testInfo.outputPath("state-geometry.json"),
            JSON.stringify({ width, theme, status, geometry }, null, 2),
          );
          if (status === "empty") {
            await assertControlReachable(
              root.locator(".empty-state .empty-action"),
            );
            await page.keyboard.press("Enter");
            await expect(page).toHaveURL(/\/teach\/resources$/);
          } else {
            if (status === "loading") {
              state.releaseAssets();
            } else {
              state.assetsStatus = 200;
              const retry = root
                .locator("[role=alert]")
                .getByRole("button", { name: /重试/ });
              await assertControlReachable(retry);
              await page.keyboard.press("Enter");
            }
            await expect(root.locator(".asset-card")).toHaveCount(1);
            await expect(
              root.locator("[role=status], [role=alert], .empty-state"),
            ).toHaveCount(0);
            await expect(root.locator(".asset-stat strong")).toHaveText([
              "1",
              "0",
              "--",
            ]);
            await page.screenshot({
              path: testInfo.outputPath("resolved-state.png"),
              fullPage: true,
              animations: "disabled",
            });
          }
          expect(
            calls.filter((call) => call.path === "/api/knowledge-assets"),
          ).toHaveLength(typeof status === "number" ? 2 : 1);
          expect(calls.every((call) => call.method === "GET")).toBe(true);
        } finally {
          state.releaseAssets();
        }
      });
    }
  }
}

test("mock knowledge assets empty response gives real zero and working resource action", async ({
  page,
}) => {
  const { calls } = await setup(page, { empty: true });
  await page.goto("/teach/knowledge-assets");
  await expect(
    page.locator(".knowledge-assets-page .empty-state"),
  ).toBeVisible();
  await expect(page.locator(".asset-stat strong")).toHaveText(["0", "0", "0"]);
  await expect(page.locator(".knowledge-assets-page [role=alert]")).toHaveCount(
    0,
  );
  await assertControlReachable(page.locator(".empty-state .empty-action"));
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/\/teach\/resources$/);
  expect(calls.every((call) => call.method === "GET")).toBe(true);
});
