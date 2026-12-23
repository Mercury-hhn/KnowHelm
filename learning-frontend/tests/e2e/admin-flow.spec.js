import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test("管理员可以进入总览并查看基础数据", async ({ page }) => {
  await seedSession(page, {
    id: 99,
    username: "admin01",
    nickname: "管理员丙",
    role: "ADMIN",
  });

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/admin/stats" && request.method() === "GET") {
      return fulfillApi(route, {
        users: 128,
        courses: 36,
        classes: 12,
        resources: 420,
      });
    }

    if (pathname === "/api/admin/users" && request.method() === "GET") {
      return fulfillApi(route, {
        records: [
          {
            id: 1,
            username: "alice",
            nickname: "Alice",
            email: "alice@example.com",
            role: "STUDENT",
          },
          {
            id: 2,
            username: "bob",
            nickname: "Bob",
            email: "bob@example.com",
            role: "TEACHER",
          },
        ],
      });
    }

    if (pathname === "/api/admin/logs" && request.method() === "GET") {
      return fulfillApi(route, {
        records: [
          { action: "发布系统公告", createdAt: "2026-03-11T08:00:00" },
          { action: "更新课程封面", createdAt: "2026-03-11T09:00:00" },
        ],
      });
    }

    return fulfillApi(route, {});
  });

  await page.goto("/admin");

  await expect(page.getByRole("heading", { name: "系统概览" })).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "最近加入的账号" }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "最近治理动作" }),
  ).toBeVisible();
  await expect(page.getByText("用户与角色")).toBeVisible();
  await expect(page.getByText("128")).toBeVisible();
  await expect(page.getByRole("link", { name: "打开用户管理" })).toBeVisible();
  await expect(page.getByRole("link", { name: "处理账号队列" })).toBeVisible();
  await expect(page.getByText("alice@example.com").first()).toBeVisible();
});
