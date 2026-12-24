import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const initialSettings = {
  platformName: "学习平台",
  description: "课程与教学管理",
  contactEmail: "admin@example.test",
  allowRegistration: true,
  enableAI: true,
  maintenanceMode: false,
};

const setup = async (page, handler) => {
  await seedSession(page, {
    id: 99,
    role: "ADMIN",
    username: "settings_admin",
  });
  await page.route("**/api/**", async (route) => {
    if (new URL(route.request().url()).pathname === "/api/admin/settings") {
      return handler(route);
    }
    return fulfillApi(route, {});
  });
};

const businessFailure = (route) =>
  route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify({
      code: 503,
      msg: "Settings are unavailable",
      data: null,
    }),
  });

const expectNoOverflow = async (page) => {
  expect(
    await page.evaluate(
      () =>
        Math.max(
          document.documentElement.scrollWidth,
          document.body.scrollWidth,
        ) - window.innerWidth,
    ),
  ).toBeLessThanOrEqual(3);
};

const expectReadableLabels = async (page) => {
  await expect(page.locator(".el-form-item__label")).toHaveCount(4);
  await expect
    .poll(() =>
      page.locator(".el-form-item__label").evaluateAll((nodes) => {
        const rgba = (value) => value.match(/[\d.]+/g).map(Number);
        const blend = (front, back) =>
          front
            .slice(0, 3)
            .map(
              (value, i) =>
                value * (front[3] ?? 1) + back[i] * (1 - (front[3] ?? 1)),
            );
        const luminance = (color) =>
          color.reduce((sum, value, i) => {
            const channel = value / 255;
            return (
              sum +
              [0.2126, 0.7152, 0.0722][i] *
                (channel <= 0.04045
                  ? channel / 12.92
                  : ((channel + 0.055) / 1.055) ** 2.4)
            );
          }, 0);
        return nodes
          .map((node) => {
            const ancestors = [];
            for (let parent = node; parent; parent = parent.parentElement)
              ancestors.unshift(parent);
            const background = ancestors.reduce(
              (color, parent) =>
                blend(
                  rgba(window.getComputedStyle(parent).backgroundColor),
                  color,
                ),
              [255, 255, 255],
            );
            const levels = [
              luminance(background),
              luminance(
                blend(rgba(window.getComputedStyle(node).color), background),
              ),
            ].sort((a, b) => b - a);
            return (levels[0] + 0.05) / (levels[1] + 0.05);
          })
          .filter((ratio) => ratio < 4.5);
      }),
    )
    .toEqual([]);
};

for (const width of [390, 768, 1440]) {
  test(`settings recovers load/save failures and submits only edits at ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: width === 768 ? 1024 : 900 });
    await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "light" });
    let reads = 0;
    const writes = [];
    let releaseWrite;
    await setup(page, async (route) => {
      if (route.request().method() === "GET") {
        reads += 1;
        return reads === 1
          ? businessFailure(route)
          : fulfillApi(route, initialSettings);
      }
      writes.push(route.request().postDataJSON());
      if (writes.length === 1) return businessFailure(route);
      await new Promise((resolve) => {
        releaseWrite = resolve;
      });
      // An unrelated switch was changed by another administrator after our read.
      return fulfillApi(route, {
        ...initialSettings,
        ...writes.at(-1),
        enableAI: false,
      });
    });
    await page.goto("/admin/settings");
    const name = page.getByLabel("平台名称", { exact: true });
    const save = page.getByRole("button", { name: "保存设置" });
    const ai = page.getByRole("switch", { name: "启用 AI 功能" });
    await expect(page.getByRole("alert")).toContainText("设置加载失败");
    await expect(name).toBeDisabled();
    await expect(save).toBeDisabled();
    await expect(ai).toBeDisabled();
    expect(writes).toEqual([]);
    await expectNoOverflow(page);
    await page.screenshot({
      path: testInfo.outputPath(`settings-${width}-light-load-error.png`),
      fullPage: true,
      animations: "disabled",
    });

    await page.getByRole("button", { name: "重试", exact: true }).click();
    await expect(name).toHaveValue(initialSettings.platformName);
    await expectReadableLabels(page);
    await expect(save).toBeDisabled();
    await name.fill("新平台名称");
    await save.click();
    await expect(page.getByRole("alert")).toContainText("保存失败");
    await expect(name).toHaveValue("新平台名称");
    await expect(name).toBeEnabled();
    expect(writes).toEqual([{ platformName: "新平台名称" }]);

    await page.emulateMedia({ colorScheme: "dark" });
    await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
    await expectReadableLabels(page);
    await page.screenshot({
      path: testInfo.outputPath(`settings-${width}-dark-save-error.png`),
      fullPage: true,
      animations: "disabled",
    });
    await save.click();
    await expect.poll(() => writes.length).toBe(2);
    await expect(name).toBeDisabled();
    await expect(ai).toBeDisabled();
    await expect(page.getByLabel("平台描述", { exact: true })).toBeDisabled();
    await expect(page.getByLabel("联系邮箱", { exact: true })).toBeDisabled();
    expect(writes[1]).toEqual({ platformName: "新平台名称" });
    releaseWrite();
    await expect(page.getByText("设置已保存", { exact: true })).toBeVisible();
    await expect(ai).not.toBeChecked();
    await expect(save).toBeDisabled();
    await expect(page.getByRole("alert")).toHaveCount(0);
    await expectNoOverflow(page);
    const box = await save.boundingBox();
    expect(box.height).toBeGreaterThanOrEqual(44);
    await page.screenshot({
      path: testInfo.outputPath(`settings-${width}-dark-saved.png`),
      fullPage: true,
      animations: "disabled",
    });
    // The returned snapshot becomes the next baseline, including concurrent edits.
    await page.locator('label[for="settings-ai"]').click();
    await expect(save).toBeEnabled();
    await page.locator('label[for="settings-ai"]').click();
    await expect(save).toBeDisabled();
  });
}

test("invalid settings cannot enable editing and invalid saved response preserves draft", async ({
  page,
}) => {
  let reads = 0;
  const writes = [];
  await setup(page, async (route) => {
    if (route.request().method() === "GET") {
      reads += 1;
      return fulfillApi(
        route,
        reads === 1 ? { ...initialSettings, enableAI: null } : initialSettings,
      );
    }
    writes.push(route.request().postDataJSON());
    return fulfillApi(route, null);
  });
  await page.goto("/admin/settings");
  const name = page.getByLabel("平台名称", { exact: true });
  await expect(page.getByRole("alert")).toContainText("设置加载失败");
  await expect(name).toBeDisabled();
  await page.getByRole("button", { name: "重试", exact: true }).click();
  await expect(name).toBeEnabled();
  await name.fill("保留未确认草稿");
  await page.getByRole("button", { name: "保存设置" }).click();
  await expect(page.getByRole("alert")).toContainText("保存失败");
  await expect(name).toHaveValue("保留未确认草稿");
  await expect(page.getByText("设置已保存", { exact: true })).toHaveCount(0);
  expect(writes).toEqual([{ platformName: "保留未确认草稿" }]);
});

test("late settings save does not notify a different page", async ({
  page,
}) => {
  let releaseWrite;
  let saving = false;
  await setup(page, async (route) => {
    if (route.request().method() === "GET")
      return fulfillApi(route, initialSettings);
    saving = true;
    await new Promise((resolve) => {
      releaseWrite = resolve;
    });
    return fulfillApi(route, {
      ...initialSettings,
      platformName: "旧页面保存",
    });
  });
  await page.goto("/admin/settings");
  const name = page.getByLabel("平台名称", { exact: true });
  await expect(name).toBeEnabled();
  await name.fill("旧页面保存");
  await page.getByRole("button", { name: "保存设置" }).click();
  await expect.poll(() => saving).toBe(true);
  await page.evaluate(() => {
    window.history.pushState({}, "", "/admin/logs");
    window.dispatchEvent(new window.PopStateEvent("popstate"));
  });
  await expect(page.locator(".admin-settings-page")).toHaveCount(0);
  const response = page.waitForResponse(
    (result) =>
      result.url().endsWith("/admin/settings") &&
      result.request().method() === "PUT",
  );
  releaseWrite();
  await response;
  await page.waitForTimeout(150);
  await expect(page.getByText("设置已保存", { exact: true })).toHaveCount(0);
});
