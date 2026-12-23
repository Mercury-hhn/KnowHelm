import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const fulfillApiError = async (route, status, msg) => {
  await route.fulfill({
    status,
    contentType: "application/json",
    body: JSON.stringify({
      code: status,
      msg,
      data: null,
    }),
  });
};

test("未登录访问学生助手时跳转到登录页并保留 returnTo", async ({ page }) => {
  await page.goto("/assistant");

  await expect(page).toHaveURL(/\/login\?returnTo=\/assistant$/);
  await expect(
    page.getByRole("heading", { name: /^(Welcome back|欢迎回来)$/ }),
  ).toBeVisible();
  await expect(page.locator("#login-account")).toBeVisible();
  await expect(page.locator("#login-password")).toBeVisible();
});

test("学生访问管理员页面时回到学生首页", async ({ page }) => {
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });

  await page.route("**/*", async (route) => {
    const pathname = new URL(route.request().url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }
    return fulfillApi(route, {});
  });

  await page.goto("/admin/users");

  await expect(page).toHaveURL("/");
  await expect(page.getByText("学生甲").first()).toBeVisible();
});

test("课程接口返回 500 时展示课程列表错误态", async ({ page }) => {
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/courses" && request.method() === "GET") {
      return fulfillApiError(route, 500, "课程列表服务暂时不可用");
    }

    if (pathname === "/api/enrollments" && request.method() === "GET") {
      return fulfillApi(route, []);
    }

    return fulfillApi(route, {});
  });

  await page.goto("/courses");

  await expect(page.locator(".courses-error-state")).toContainText(
    "课程数据加载失败",
  );
  await expect(page.getByRole("button", { name: "重试" })).toBeVisible();
});
