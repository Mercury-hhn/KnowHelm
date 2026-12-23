import { Buffer } from "node:buffer";
import { writeFileSync } from "node:fs";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = {
  id: 9461,
  username: "synthetic-partial-upload",
  role: "TEACHER",
};
const firstName = "synthetic-saved.pdf";
const failedName = `synthetic-${"retained-file-".repeat(10)}.pdf`;
const files = [firstName, failedName].map((name) => ({
  name,
  mimeType: "application/pdf",
  buffer: Buffer.from(`Synthetic data for ${name}`),
}));

async function setup(page, options = {}) {
  await seedSession(page, account);
  await page.addInitScript((theme) => {
    localStorage.setItem("app-theme", theme);
  }, options.theme || "light");
  const evidence = { uploads: [], calls: [], pageErrors: [] };
  page.on("pageerror", (error) => evidence.pageErrors.push(error.message));
  let heldRetry;
  const resources = options.existing
    ? [
        {
          id: 81,
          courseId: 7,
          sectionId: 71,
          fileName: firstName,
          url: "/files/synthetic-saved.pdf",
          type: "pdf",
          size: 20,
        },
      ]
    : [];
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    evidence.calls.push({ path: url.pathname, method: request.method() });
    if (url.pathname === "/api/auth/me") return fulfillApi(route, account);
    if (url.pathname === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 7, title: "Synthetic course" },
        { id: 8, title: "Synthetic other course" },
      ]);
    if (url.pathname.endsWith("/sections"))
      return fulfillApi(route, [{ id: 71, title: "Synthetic section" }]);
    if (url.pathname === "/api/resources")
      return fulfillApi(
        route,
        resources.filter(
          (resource) =>
            String(resource.courseId) === url.searchParams.get("courseId"),
        ),
      );
    if (url.pathname === "/api/resources/upload") {
      const body = request.postDataBuffer().toString("utf8");
      const filename = body.match(/filename="([^"]+)"/)?.[1];
      const field = (name) =>
        body.match(new RegExp(`name="${name}"\\r\\n\\r\\n([^\\r]+)`))?.[1];
      const item = {
        filename,
        syntheticContent: body.match(/synthetic-content-[AB]/)?.[0] || null,
        courseId: field("courseId"),
        sectionId: field("sectionId") || null,
      };
      evidence.uploads.push(item);
      if (options.unknown && evidence.uploads.length === 1)
        return fulfillApi(route, null, 502);
      if (
        !options.unknown &&
        !options.successAll &&
        evidence.uploads.length === 2
      )
        return fulfillApi(route, null, 422);
      if (evidence.uploads.length === 3 && options.holdRetry) {
        heldRetry = route;
        return;
      }
      const id = options.successAll
        ? 80 + evidence.uploads.length
        : filename === firstName
          ? 81
          : 82;
      resources.push({
        id,
        courseId: Number(item.courseId),
        sectionId: Number(item.sectionId) || null,
        fileName: filename,
        type: "pdf",
        size: 20,
        url: `/files/${id}.pdf`,
      });
      return fulfillApi(route, { id, indexingStatus: "FAILED" });
    }
    if (request.method() !== "GET")
      throw Error(`Unexpected operation: ${request.method()} ${url.pathname}`);
    return fulfillApi(route, []);
  });
  await page.goto("/teach/resources");
  await expect(
    page.locator(".header-actions .el-select").first(),
  ).toContainText("Synthetic course");
  await expect(page.locator(".content-container > [role=status]")).toHaveCount(
    0,
  );
  return {
    evidence,
    releaseRetry: async () => {
      expect(heldRetry).toBeTruthy();
      resources.push({
        id: 82,
        courseId: 7,
        fileName: failedName,
        type: "pdf",
        size: 20,
        url: "/files/82.pdf",
      });
      await fulfillApi(heldRetry, { id: 82, indexingStatus: "SKIPPED" });
    },
  };
}

function save(testInfo, evidence) {
  writeFileSync(
    testInfo.outputPath("evidence.json"),
    JSON.stringify(evidence, null, 2),
  );
}

for (const width of [390, 1440]) {
  test(`distinct file contents with matching metadata require an explicit choice at ${width}`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 900 });
    const { evidence } = await setup(page, { successAll: true });
    const select = async (content) =>
      page
        .locator("input[type=file]")
        .first()
        .evaluate((input, bytes) => {
          const transfer = new window.DataTransfer();
          transfer.items.add(
            new File([bytes], "same.pdf", {
              type: "application/pdf",
              lastModified: 1,
            }),
          );
          input.files = transfer.files;
          input.dispatchEvent(new window.Event("change", { bubbles: true }));
        }, content);
    await select("synthetic-content-A");
    await expect(page.locator(".upload-queue li")).toContainText("文件已保存");
    await select("synthetic-content-B");
    const dialog = page.locator(".el-message-box");
    await expect(dialog).toContainText("无法确认内容相同");
    expect(evidence.uploads).toHaveLength(1);
    await dialog.getByRole("button", { name: "取消", exact: true }).click();
    await expect(dialog).toBeHidden();
    expect(evidence.uploads).toHaveLength(1);
    await select("synthetic-content-B");
    await expect(dialog).toBeVisible();
    const confirm = dialog.getByRole("button", {
      name: "作为新文件上传",
      exact: true,
    });
    for (
      let i = 0;
      i < 10 &&
      !(await confirm.evaluate((node) => node === document.activeElement));
      i++
    ) {
      await page.keyboard.press("Tab");
    }
    await expect(confirm).toBeFocused();
    await page.screenshot({
      path: testInfo.outputPath("duplicate-confirmation.png"),
      fullPage: true,
    });
    await page.keyboard.press("Enter");
    await expect(page.locator(".upload-queue li")).toHaveCount(2);
    await expect(page.locator(".upload-queue li").last()).toContainText(
      "文件已保存",
    );
    await expect(page.locator(".resource-card")).toHaveCount(2);
    expect(evidence.uploads.map((item) => item.syntheticContent)).toEqual([
      "synthetic-content-A",
      "synthetic-content-B",
    ]);
    expect(evidence.pageErrors).toEqual([]);
    save(testInfo, evidence);
  });
}

for (const width of [390, 1440]) {
  for (const theme of ["light", "dark"]) {
    test(`partial upload retries only failure with keyboard at ${width} ${theme}`, async ({
      page,
    }, testInfo) => {
      await page.setViewportSize({ width, height: 900 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const { evidence, releaseRetry } = await setup(page, {
        theme,
        holdRetry: true,
      });
      await page.locator("input[type=file]").first().setInputFiles(files);
      const rows = page.locator(".upload-queue li");
      await expect(rows).toHaveCount(2);
      await expect(rows.nth(0)).toContainText("文件已保存");
      await expect(rows.nth(1)).toContainText("上传失败");
      await expect(rows.nth(0).getByRole("button")).toHaveCount(0);
      await expect(page.locator(".resource-card")).toHaveCount(1);
      const retry = rows
        .nth(1)
        .getByRole("button", { name: `重试：${failedName}`, exact: true });
      const fontBefore = await retry.evaluate((node) =>
        parseFloat(window.getComputedStyle(node).fontSize),
      );
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      const fontAfter = await retry.evaluate((node) =>
        parseFloat(window.getComputedStyle(node).fontSize),
      );
      expect(fontAfter).toBe(fontBefore * 2);
      expect(
        await page
          .locator(".upload-queue")
          .evaluate((node) => node.scrollWidth <= node.clientWidth + 1),
      ).toBe(true);
      await retry.focus();
      await expect(retry).toBeFocused();
      await expect(page.locator(".el-message")).toHaveCount(0);
      await page.screenshot({
        path: testInfo.outputPath("failed-queue-200-text.png"),
        fullPage: true,
      });
      await page.locator(".upload-queue").screenshot({
        path: testInfo.outputPath("failed-queue-detail.png"),
      });
      await page.keyboard.press("Enter");
      await expect.poll(() => evidence.uploads.length).toBe(3);
      await expect(
        page.locator(".header-actions > button").first(),
      ).toBeDisabled();
      await page.keyboard.press("Space");
      expect(evidence.uploads).toHaveLength(3);
      await releaseRetry();
      await expect(rows.nth(1)).toContainText("文件已保存");
      await expect(page.locator(".resource-card")).toHaveCount(2);
      await expect(rows.getByRole("button")).toHaveCount(0);
      expect(evidence.uploads.map((entry) => entry.filename)).toEqual([
        firstName,
        failedName,
        failedName,
      ]);
      expect(evidence.uploads.every((entry) => entry.courseId === "7")).toBe(
        true,
      );
      expect(evidence.pageErrors).toEqual([]);
      save(testInfo, { ...evidence, fontBefore, fontAfter });
    });
  }
}

test("unknown upload stays non-retryable after review while untouched item can continue", async ({
  page,
}, testInfo) => {
  const { evidence } = await setup(page, { unknown: true });
  await page.locator("input[type=file]").first().setInputFiles(files);
  const rows = page.locator(".upload-queue li");
  await expect(rows.nth(0)).toContainText("结果待确认");
  await expect(rows.nth(0).getByRole("button")).toHaveCount(0);
  await expect(rows.nth(1).getByRole("button")).toBeDisabled();
  await page
    .locator(".content-container > [role=alert]")
    .getByRole("button", { name: "刷新" })
    .click();
  await expect(page.locator(".el-message-box")).toBeVisible();
  await page.locator(".el-message-box__btns .el-button--primary").click();
  await expect(rows.nth(1).getByRole("button")).toBeEnabled();
  expect(evidence.uploads).toHaveLength(1);
  await rows.nth(1).getByRole("button").focus();
  await page.keyboard.press("Enter");
  await expect(rows.nth(1)).toContainText("文件已保存");
  await expect(rows.nth(0)).toContainText("结果待确认");
  await expect(rows.nth(0).getByRole("button")).toHaveCount(0);
  expect(evidence.uploads.map((entry) => entry.filename)).toEqual([
    firstName,
    failedName,
  ]);
  expect(evidence.pageErrors).toEqual([]);
  save(testInfo, evidence);
});

test("course selection clears the old failed queue without retrying it", async ({
  page,
}, testInfo) => {
  const { evidence } = await setup(page);
  await page.locator("input[type=file]").first().setInputFiles(files);
  await expect(page.locator(".upload-queue")).toContainText("上传失败");
  await page.locator(".header-actions .el-select").first().click();
  await page
    .getByRole("option", { name: "Synthetic other course", exact: true })
    .click();
  await expect(page.locator(".upload-queue")).toHaveCount(0);
  await expect(page.locator(".resource-card")).toHaveCount(0);
  await expect(page.locator(".header-actions > button").first()).toBeEnabled();
  expect(evidence.uploads).toHaveLength(2);
  expect(evidence.pageErrors).toEqual([]);
  save(testInfo, evidence);
});

for (const forcedColors of ["none", "active"]) {
  test(`edit dialog reaches all three comboboxes by Tab (${forcedColors})`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width: 1440, height: 1100 });
    await page.emulateMedia({ forcedColors, reducedMotion: "reduce" });
    const { evidence } = await setup(page, { existing: true });
    await page.locator(".header-actions > button").first().focus();
    for (const index of [1, 0]) {
      await page.keyboard.press("Shift+Tab");
      const combobox = page
        .locator(".header-actions .el-select")
        .nth(index)
        .getByRole("combobox");
      await expect(combobox).toBeFocused();
      await page.keyboard.press("ArrowDown");
      await expect(combobox).toHaveAttribute("aria-expanded", "true");
      await page.keyboard.press("Escape");
      await expect(combobox).toHaveAttribute("aria-expanded", "false");
    }
    await page.locator(".more-btn").click();
    await page.getByRole("menuitem", { name: /编辑/ }).click();
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    await dialog.locator(".el-dialog__headerbtn").focus();
    const reached = [];
    const operated = [];
    for (let index = 0; index < 8; index++) {
      await page.keyboard.press("Tab");
      const selected = await dialog.evaluate((node) => {
        const selects = [...node.querySelectorAll(".dialog-select")];
        return selects.findIndex((select) =>
          select.contains(document.activeElement),
        );
      });
      reached.push(selected);
      if (selected >= 0 && !operated.includes(selected)) {
        const combobox = dialog
          .locator(".dialog-select")
          .nth(selected)
          .getByRole("combobox");
        await page.keyboard.press("ArrowDown");
        await expect(combobox).toHaveAttribute("aria-expanded", "true");
        await page.keyboard.press("ArrowDown");
        await page.keyboard.press("Enter");
        await expect(combobox).toHaveAttribute("aria-expanded", "false");
        await expect(dialog).toBeVisible();
        operated.push(selected);
      }
    }
    for (const index of [0, 1, 2]) {
      expect(reached).toContain(index);
      expect(operated).toContain(index);
    }
    expect(evidence.calls.filter((call) => call.method !== "GET")).toEqual([]);
    expect(evidence.pageErrors).toEqual([]);
    await page.screenshot({
      path: testInfo.outputPath("dialog-keyboard.png"),
      fullPage: true,
    });
    save(testInfo, {
      ...evidence,
      reached,
      operated,
      headerComboboxesOperated: 2,
    });
  });
}
