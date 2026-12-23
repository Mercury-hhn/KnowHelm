import { expect, test } from "@playwright/test";
import { Buffer } from "node:buffer";
import { fulfillApi, seedSession } from "./helpers";

const teacherProfile = {
  id: 7,
  username: "teacher01",
  nickname: "教师乙",
  role: "TEACHER",
};

const adminProfile = {
  id: 99,
  username: "admin01",
  nickname: "管理员丙",
  role: "ADMIN",
};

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

const setupTeacherResources = async (page, indexingStatus) => {
  await seedSession(page, teacherProfile);

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/auth/profile" && request.method() === "GET") {
      return fulfillApi(route, teacherProfile);
    }

    if (pathname === "/api/courses/teaching" && request.method() === "GET") {
      return fulfillApi(route, [{ id: 1, title: "数据结构" }]);
    }

    if (pathname === "/api/courses/1/sections" && request.method() === "GET") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/resources" && request.method() === "GET") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/resources/upload" && request.method() === "POST") {
      return fulfillApi(route, {
        id: 501,
        fileName: "index-contract.pdf",
        type: "pdf",
        url: "/uploads/index-contract.pdf",
        size: 1280,
        courseId: 1,
        indexingStatus,
        indexingMessage:
          indexingStatus === "FAILED" ? "索引服务暂时不可用" : null,
      });
    }

    return fulfillApi(route, {});
  });
};

const uploadResourceFile = async (page, file) => {
  const uploadResponse = page.waitForResponse((response) => {
    const request = response.request();
    return (
      new URL(response.url()).pathname === "/api/resources/upload" &&
      request.method() === "POST"
    );
  });
  await page.locator('input[type="file"]').first().setInputFiles(file);
  await uploadResponse;
};

test.describe("教师资源上传索引反馈", () => {
  test("索引失败时展示警告反馈，且不误报纯上传成功", async ({ page }) => {
    await setupTeacherResources(page, "FAILED");
    await page.goto("/teach/resources");

    await expect(page.locator(".course-select").first()).toContainText(
      "数据结构",
    );
    await uploadResourceFile(page, {
      name: "index-contract.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from("%PDF-1.4\n"),
    });

    await expect(page.getByText("知识索引失败")).toBeVisible();
    await expect(page.getByText("资源已上传", { exact: true })).toHaveCount(0);
  });

  test("自动索引关闭时展示可后续重建的成功反馈", async ({ page }) => {
    await setupTeacherResources(page, "DISABLED");
    await page.goto("/teach/resources");

    await expect(page.locator(".course-select").first()).toContainText(
      "数据结构",
    );
    await uploadResourceFile(page, {
      name: "index-contract.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.from("%PDF-1.4\n"),
    });

    await expect(
      page.getByText(
        "资源已上传。当前未启用自动知识索引，可稍后在资源更多菜单中重建知识索引。",
      ),
    ).toBeVisible();
  });

  test("跳过自动索引时展示非误导性的成功反馈", async ({ page }) => {
    await setupTeacherResources(page, "SKIPPED");
    await page.goto("/teach/resources");

    await expect(page.locator(".course-select").first()).toContainText(
      "数据结构",
    );
    await uploadResourceFile(page, {
      name: "index-contract.txt",
      mimeType: "text/plain",
      buffer: Buffer.from("plain text"),
    });

    await expect(
      page.getByText(
        "资源已上传。该文件未触发自动知识索引，如需入库可在资源更多菜单中重建知识索引。",
      ),
    ).toBeVisible();
  });
});

test("管理员总览统计接口 500 后展示错误态并可重试恢复", async ({ page }) => {
  await seedSession(page, adminProfile);
  let statsRequests = 0;

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/auth/profile" && request.method() === "GET") {
      return fulfillApi(route, adminProfile);
    }

    if (pathname === "/api/admin/stats" && request.method() === "GET") {
      statsRequests += 1;
      if (statsRequests === 1) {
        return fulfillApiError(route, 500, "统计服务暂时不可用");
      }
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
        ],
      });
    }

    if (pathname === "/api/admin/logs" && request.method() === "GET") {
      return fulfillApi(route, {
        records: [
          {
            id: 1,
            activityType: "RESOURCE_UPLOADED",
            occurredAt: "2026-08-17T08:00:00",
          },
        ],
      });
    }

    return fulfillApi(route, {});
  });

  await page.goto("/admin");

  await expect(page.getByText("管理员总览暂时不可用")).toBeVisible();
  await expect(
    page.getByText(
      "平台统计接口这次没有成功返回，建议先重新加载，再继续进行账号或资源治理。",
    ),
  ).toBeVisible();

  await page
    .locator(".dashboard-alert")
    .getByRole("button", { name: "重试" })
    .click();

  await expect(page.getByText("管理员总览暂时不可用")).toHaveCount(0);
  await expect(
    page.locator(".queue-stat strong").filter({ hasText: "420" }),
  ).toBeVisible();
  expect(statsRequests).toBe(2);
});
