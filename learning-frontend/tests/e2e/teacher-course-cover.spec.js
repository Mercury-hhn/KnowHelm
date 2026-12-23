import { expect, test } from "@playwright/test";
import { Buffer } from "node:buffer";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const png = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jN1sAAAAASUVORK5CYII=",
  "base64",
);

for (const width of [390, 768, 1440]) {
  test(`course cover retains failed draft and saves with course at ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 1000 });
    await page.emulateMedia({
      reducedMotion: "reduce",
      colorScheme: width === 768 ? "dark" : "light",
    });
    await seedSession(page, {
      id: 2,
      role: "TEACHER",
      username: "cover_teacher",
    });
    await page.addInitScript(
      (theme) => localStorage.setItem("app-theme", theme),
      width === 768 ? "dark" : "light",
    );
    let courses = [];
    let writes = 0;
    let releaseSave;
    const writeMethods = [];
    await page.route("**/files/**", async (route) => {
      expect(route.request().headers().authorization).toBe(
        "Bearer playwright-token",
      );
      await route.fulfill({ contentType: "image/png", body: png });
    });
    await page.route("**/api/**", async (route) => {
      const path = new URL(route.request().url()).pathname;
      if (path === "/api/auth/profile")
        return fulfillApi(route, {
          id: 2,
          role: "TEACHER",
          username: "cover_teacher",
        });
      if (path === "/api/courses/teaching") return fulfillApi(route, courses);
      if (path !== "/api/courses/with-cover") return fulfillApi(route, {});
      writes++;
      writeMethods.push(route.request().method());
      const body = route.request().postDataBuffer().toString();
      expect(body).toContain('name="course"');
      expect(body).toContain("application/json");
      expect(body).toContain('"tags":"计算机科学"');
      expect(body).toContain('name="file"');
      expect(body).not.toContain('"category"');
      if (writes === 1)
        return route.fulfill({
          contentType: "application/json",
          body: JSON.stringify({
            code: 422,
            msg: "保存暂不可用，请重试",
            data: null,
          }),
        });
      if (writes === 2)
        await new Promise((resolve) => {
          releaseSave = resolve;
        });
      const saved = {
        id: 31,
        teacherId: 2,
        title: "向量检索课程",
        tags: "计算机科学",
        cover: "/files/covers/saved.png",
        status: 0,
      };
      courses = [saved];
      return fulfillApi(route, saved);
    });
    await page.goto("/teach/courses");
    await page
      .getByRole("button", { name: "创建课程", exact: true })
      .first()
      .click();
    const dialog = page.getByRole("dialog", { name: "创建课程", exact: true });
    await dialog.getByPlaceholder("请输入课程名称").fill("向量检索课程");
    await dialog.getByPlaceholder("如：计算机科学").fill("计算机科学");
    await dialog.locator("input[type=file]").setInputFiles({
      name: "课程封面.png",
      mimeType: "image/png",
      buffer: png,
    });
    await expect(dialog.locator(".cover-picker__preview img")).toHaveAttribute(
      "src",
      /^blob:/,
    );
    await expect(dialog.getByText("保存后生效")).toBeVisible();
    expect(writes).toBe(0);
    await dialog.getByRole("button", { name: "保存", exact: true }).click();
    await expect(dialog.locator(".course-save-error")).toContainText(
      "保存暂不可用",
    );
    await expect(dialog.getByPlaceholder("请输入课程名称")).toHaveValue(
      "向量检索课程",
    );
    await expect(dialog.locator(".cover-picker__preview img")).toBeVisible();
    await dialog.getByRole("button", { name: "保存", exact: true }).click();
    await expect.poll(() => Boolean(releaseSave)).toBe(true);
    await expect(
      dialog.getByRole("button", { name: "取消", exact: true }),
    ).toBeDisabled();
    await expect(dialog.getByPlaceholder("请输入课程名称")).toBeDisabled();
    await expect(
      dialog.getByRole("button", { name: "保存", exact: true }),
    ).toBeDisabled();
    releaseSave();
    await expect(dialog).not.toBeVisible();
    await expect(page.locator(".course-row__title")).toHaveText("向量检索课程");
    await page.locator(".more-btn").click();
    await page.getByRole("menuitem", { name: "编辑课程", exact: true }).click();
    const edit = page.getByRole("dialog", { name: "编辑课程", exact: true });
    await expect(edit.getByPlaceholder("如：计算机科学")).toHaveValue(
      "计算机科学",
    );
    await expect(edit.locator(".cover-picker__preview img")).toBeVisible();
    await edit.locator("input[type=file]").setInputFiles({
      name: "cover.txt",
      mimeType: "text/plain",
      buffer: Buffer.from("bad file"),
    });
    await expect(edit.locator(".cover-picker__error")).toContainText(
      "PNG或JPEG",
    );
    await expect(edit.locator(".cover-picker__preview img")).toBeVisible();
    await edit.locator("input[type=file]").setInputFiles({
      name: "replacement.png",
      mimeType: "image/png",
      buffer: png,
    });
    await expect(edit.getByText("保存后生效")).toBeVisible();
    await expect(edit.locator(".cover-picker__error")).not.toBeVisible();
    const bounds = await edit.boundingBox();
    expect(bounds.x).toBeGreaterThanOrEqual(0);
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(width);
    await page.screenshot({
      path: testInfo.outputPath(`course-cover-${width}.png`),
      animations: "disabled",
    });
    await edit.getByRole("button", { name: "保存", exact: true }).click();
    await expect(edit).not.toBeVisible();
    expect(writeMethods).toEqual(["POST", "POST", "PUT"]);
  });
}
