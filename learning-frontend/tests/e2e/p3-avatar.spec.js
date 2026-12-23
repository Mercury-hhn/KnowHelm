import { Buffer } from "node:buffer";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const png = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a7z8AAAAASUVORK5CYII=",
  "base64",
);
async function setup(page, mode) {
  const user = {
    id: 2,
    username: "avatar_student",
    nickname: "Avatar learner",
    role: "STUDENT",
    avatar: null,
  };
  await seedSession(page, user);
  await page.addInitScript((theme) => {
    localStorage.setItem("locale", "en-US");
    localStorage.setItem("app-theme", theme);
  }, mode);
  const state = { posts: 0, profileGets: 0, imageGets: 0, fields: [] };
  await page.route("**/*", async (route) => {
    const request = route.request(),
      path = new URL(request.url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path === "/api/auth/profile/avatar") {
      if (request.method() === "GET") {
        state.imageGets++;
        return route.fulfill({
          status: 200,
          contentType: "image/png",
          body: png,
          headers: { "Cache-Control": "private,no-store" },
        });
      }
      state.posts++;
      const body = request.postDataBuffer()?.toString() || "";
      state.fields.push({
        file: body.includes('name="file"'),
        expected: body.includes('name="expectedAvatar"'),
        hasUserId: body.includes('name="userId"'),
      });
      if (state.posts === 1)
        return route.fulfill({
          status: 503,
          contentType: "application/json",
          body: JSON.stringify({
            code: 503,
            msg: "Synthetic unavailable",
            data: null,
          }),
        });
      user.avatar = "/files/avatars/owned.png";
      return fulfillApi(route, { ...user });
    }
    if (path === "/api/auth/profile" || path === "/api/auth/me") {
      state.profileGets++;
      return fulfillApi(route, { ...user });
    }
    if (path === "/api/profile/me")
      return fulfillApi(route, {
        totalStudySeconds: 0,
        streakDays: 0,
        aiSessionCount: 0,
        aiSessionRatio: 0,
        activeDays7d: 0,
        activeDays30d: 0,
      });
    if (path === "/api/stats/student/dashboard")
      return fulfillApi(route, {
        submittedAssignments: 0,
        studyDates: [],
        studyHours: [],
      });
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
for (const width of [390, 768, 1440])
  for (const mode of ["light", "dark"]) {
    test(`private avatar explicit save ${width} ${mode}`, async ({
      page,
    }, testInfo) => {
      const state = await setup(page, mode),
        errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.setViewportSize({ width, height: 1000 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      await page.goto("/me");
      await expect(page.locator(".me-page")).toHaveAttribute(
        "aria-busy",
        "false",
      );
      await expect(page.locator("html")).toHaveAttribute("data-theme", mode);
      const trigger = page.getByRole("button", {
        name: "Change avatar",
        exact: true,
      });
      await trigger.focus();
      await page.keyboard.press("Enter");
      const dialog = page.getByRole("dialog");
      await expect(dialog).toBeVisible();
      await page.locator("#account-avatar-file").setInputFiles({
        name: "portrait.png",
        mimeType: "image/png",
        buffer: png,
      });
      await expect(
        dialog.getByAltText("Selected avatar preview"),
      ).toBeVisible();
      expect(state.posts).toBe(0);
      await dialog.getByRole("button", { name: "Cancel", exact: true }).focus();
      await page.keyboard.press("Enter");
      await expect(dialog).toBeHidden();
      expect(state.posts).toBe(0);
      await trigger.focus();
      await page.keyboard.press("Enter");
      await page.locator("#account-avatar-file").setInputFiles({
        name: "wrong.svg",
        mimeType: "image/svg+xml",
        buffer: Buffer.from("<svg/>"),
      });
      await expect(dialog.getByRole("alert")).toContainText(
        "Choose a PNG or JPEG",
      );
      expect(state.posts).toBe(0);
      await page.locator("#account-avatar-file").setInputFiles({
        name: "portrait.png",
        mimeType: "image/png",
        buffer: png,
      });
      const save = dialog.getByRole("button", {
        name: "Save selected avatar",
        exact: true,
      });
      await save.focus();
      await page.keyboard.press("Enter");
      await expect(dialog.getByRole("alert")).toContainText(
        "could not be confirmed",
      );
      await expect(save).toBeDisabled();
      await expect(
        dialog.getByAltText("Selected avatar preview"),
      ).toBeVisible();
      expect(state.posts).toBe(1);
      const contrast = await dialog.getByRole("alert").evaluate((el) => {
        const canvas = document.createElement("canvas");
        canvas.width = canvas.height = 1;
        const context = canvas.getContext("2d");
        const rgb = (color) => {
          context.fillStyle = color;
          context.fillRect(0, 0, 1, 1);
          return Array.from(context.getImageData(0, 0, 1, 1).data).slice(0, 3);
        };
        const luminance = (values) =>
          values
            .map((v) => {
              v /= 255;
              return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
            })
            .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
        const foreground = luminance(rgb(window.getComputedStyle(el).color));
        const background = luminance(
          rgb(
            window.getComputedStyle(el.closest(".ant-modal-content"))
              .backgroundColor,
          ),
        );
        return (
          (Math.max(foreground, background) + 0.05) /
          (Math.min(foreground, background) + 0.05)
        );
      });
      expect(contrast).toBeGreaterThanOrEqual(4.5);
      const oldSize = await dialog
        .locator("label")
        .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
      const oldTitleSize = await dialog
        .locator(".ant-modal-title")
        .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
      await page.evaluate(
        () => (document.documentElement.style.fontSize = "32px"),
      );
      const newSize = await dialog
        .locator("label")
        .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
      expect(newSize).toBeGreaterThanOrEqual(oldSize * 1.95);
      const titleSize = await dialog
        .locator(".ant-modal-title")
        .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
      expect(titleSize).toBeGreaterThanOrEqual(oldTitleSize * 1.95);
      await noOverflow(page);
      await dialog.getByRole("alert").scrollIntoViewIfNeeded();
      await expect(dialog.getByRole("alert")).toBeInViewport();
      await page.screenshot({
        path: testInfo.outputPath("avatar-uncertain-200-percent.png"),
        fullPage: true,
        animations: "disabled",
      });
      const priorReads = state.profileGets;
      await dialog
        .getByRole("button", { name: "Read current avatar", exact: true })
        .focus();
      await page.keyboard.press("Enter");
      await expect(dialog.getByRole("status")).toContainText(
        "avatar information",
      );
      expect(state.profileGets).toBeGreaterThan(priorReads);
      expect(state.posts).toBe(1);
      await expect(save).toBeEnabled();
      await save.focus();
      await page.keyboard.press("Enter");
      await expect(dialog).toBeHidden();
      await expect(page.locator(".avatar-save-status")).toHaveText(
        "Avatar saved and confirmed.",
      );
      expect(state.posts).toBe(2);
      expect(
        state.fields.every((x) => x.file && x.expected && !x.hasUserId),
      ).toBe(true);
      await expect(page.locator(".me-page .account-avatar img")).toBeVisible();
      await expect(
        page.locator(".role-shell__account .account-avatar img"),
      ).toBeVisible();
      await page.reload();
      await expect(page.locator(".me-page .account-avatar img")).toBeVisible();
      expect(state.posts).toBe(2);
      expect(state.imageGets).toBeGreaterThan(0);
      await noOverflow(page);
      await page.screenshot({
        path: testInfo.outputPath("avatar-confirmed.png"),
        fullPage: true,
        animations: "disabled",
      });
      expect(errors).toEqual([]);
    });
  }
