import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test("管理员可以创建、禁用并删除学生账号", async ({ page }) => {
  await seedSession(page, {
    id: 99,
    username: "admin01",
    nickname: "管理员丙",
    role: "ADMIN",
  });

  const users = [
    {
      id: 10,
      username: "student01",
      nickname: "学生甲",
      email: "student01@example.com",
      role: "STUDENT",
      enabled: true,
      createdAt: "2026-03-12T09:00:00",
    },
  ];

  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/admin/users" && request.method() === "GET") {
      const role = url.searchParams.get("role");
      const keyword = (url.searchParams.get("keyword") || "").trim();
      const records = users.filter((item) => {
        const matchRole = !role || item.role === role;
        const matchKeyword =
          !keyword ||
          [item.username, item.nickname, item.email].some((field) =>
            String(field || "").includes(keyword),
          );
        return matchRole && matchKeyword;
      });
      return fulfillApi(route, {
        records,
        total: records.length,
        page: 1,
        size: 10,
      });
    }

    if (pathname === "/api/admin/users" && request.method() === "POST") {
      const body = request.postDataJSON();
      users.push({
        id: 11,
        username: body.username,
        nickname: body.nickname,
        email: body.email,
        role: body.role,
        enabled: true,
        createdAt: "2026-03-13T10:00:00",
      });
      return fulfillApi(route, { id: 11 });
    }

    if (
      pathname === "/api/admin/users/11/status" &&
      request.method() === "PUT"
    ) {
      users[1].enabled = request.postDataJSON().enabled;
      return fulfillApi(route, true);
    }

    if (pathname === "/api/admin/users/11" && request.method() === "DELETE") {
      users.splice(1, 1);
      return fulfillApi(route, true);
    }

    return fulfillApi(route, {});
  });

  await page.goto("/admin/students");

  await expect(
    page
      .getByRole("banner")
      .getByRole("heading", { name: "学生管理", level: 1 }),
  ).toBeVisible();
  await expect(
    page.getByRole("main").getByRole("heading", { name: "学生管理", level: 2 }),
  ).toBeVisible();

  await page
    .getByRole("region", { name: "用户" })
    .getByRole("button", { name: "新增账号" })
    .click();
  const dialog = page.getByRole("dialog", { name: "新增账号" });
  await dialog.getByLabel("用户名").fill("student02");
  await dialog.getByLabel("昵称").fill("学生乙");
  await dialog.getByLabel("邮箱").fill("student02@example.com");
  await dialog.getByLabel("手机号").fill("13800000000");
  await dialog.getByLabel("初始密码").fill("secret12");
  await dialog.getByRole("button", { name: "保存" }).click();

  await expect(
    page.getByText("student02@example.com").filter({ visible: true }),
  ).toBeVisible();

  const row = page.getByRole("row").filter({ hasText: "student02" }).last();
  await row.getByRole("button", { name: "更多操作" }).click();
  await page.getByRole("menuitem", { name: "禁用" }).click();
  const confirmation = page.getByRole("dialog", { name: "确认操作" });
  await confirmation.getByRole("button", { name: "确认" }).click();
  await expect(row.getByText("禁用")).toBeVisible();

  await row.getByRole("button", { name: "更多操作" }).click();
  await page.getByRole("menuitem", { name: "删除" }).click();
  await page
    .getByRole("dialog", { name: "删除" })
    .getByRole("button", { name: "删除" })
    .click();
  await expect(
    page.getByText("student02@example.com").filter({ visible: true }),
  ).toHaveCount(0);
});
