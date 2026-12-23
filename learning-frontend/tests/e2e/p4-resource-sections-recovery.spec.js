import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block", reducedMotion: "reduce" });

for (const [width, theme] of [
  [390, "light"],
  [1440, "dark"],
]) {
  test(`mock resource section failures recover without writes ${width} ${theme}`, async ({
    page,
  }, info) => {
    await page.setViewportSize({ width, height: 900 });
    const teacher = {
      id: 9472,
      username: "synthetic-section-teacher",
      role: "TEACHER",
    };
    await seedSession(page, teacher);
    await page.addInitScript(
      (value) => localStorage.setItem("app-theme", value),
      theme,
    );
    let sectionMode = "forbidden";
    const writes = [];
    await page.route("**/ws/**", (route) => route.abort());
    await page.route("**/api/**", async (route) => {
      const request = route.request(),
        url = new URL(request.url());
      if (request.method() !== "GET") writes.push(url.pathname);
      if (["/api/auth/me", "/api/auth/profile"].includes(url.pathname))
        return fulfillApi(route, teacher);
      if (url.pathname === "/api/courses/teaching")
        return fulfillApi(route, [{ id: 7, title: "合成课程" }]);
      if (url.pathname.endsWith("/sections")) {
        if (sectionMode === "forbidden")
          return route.fulfill({
            status: 403,
            contentType: "application/json",
            body: JSON.stringify({ code: 403, msg: "合成拒绝", data: null }),
          });
        return fulfillApi(
          route,
          sectionMode === "malformed" ? {} : [{ id: 71, title: "已关联章节" }],
        );
      }
      if (url.pathname === "/api/resources")
        return fulfillApi(route, [
          {
            id: 41,
            courseId: 7,
            sectionId: 71,
            fileName: "合成资料.pdf",
            url: "/files/synthetic.pdf",
            type: "pdf",
            size: 32,
          },
        ]);
      return fulfillApi(route, []);
    });
    await page.goto("/teach/resources");
    const root = page.locator(".teach-resources-page");
    const error = root.locator(".sections-error");
    await expect(error).toBeVisible();
    await expect(
      root.locator(".header-actions button.upload-btn"),
    ).toBeDisabled();
    const retry = error.getByRole("button");
    await retry.focus();
    await expect(retry).toBeFocused();
    await page.screenshot({
      path: info.outputPath("sections-forbidden.png"),
      fullPage: true,
      animations: "disabled",
    });
    sectionMode = "ready";
    await retry.press("Enter");
    await expect(error).toHaveCount(0);
    await expect(
      root.locator(".header-actions button.upload-btn"),
    ).toBeEnabled();
    sectionMode = "malformed";
    await root.locator(".more-btn").click();
    await page.getByRole("menuitem", { name: /编辑/ }).click();
    const dialog = page.getByRole("dialog");
    await expect(dialog.locator(".edit-sections-error")).toBeVisible();
    await expect(dialog.getByRole("button", { name: /^保存/ })).toBeDisabled();
    await page.screenshot({
      path: info.outputPath("edit-sections-malformed.png"),
      fullPage: true,
      animations: "disabled",
    });
    sectionMode = "ready";
    await dialog.locator(".edit-sections-error button").click();
    await expect(dialog.locator(".edit-sections-error")).toHaveCount(0);
    await expect(dialog).toContainText("已关联章节");
    await expect(dialog.getByRole("button", { name: /^保存/ })).toBeEnabled();
    await dialog.getByRole("button", { name: /取消/ }).click();
    expect(writes).toEqual([]);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth + 1,
      ),
    ).toBe(true);
  });
}
