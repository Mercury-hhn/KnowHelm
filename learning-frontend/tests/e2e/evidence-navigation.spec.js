import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test("resourceId-only assistant evidence falls back to course detail without opening a fake resource", async ({
  page,
}) => {
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });

  const requestedPaths = [];

  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    requestedPaths.push(`${request.method()} ${pathname}`);

    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/enrollments" && request.method() === "GET") {
      return fulfillApi(route, [
        {
          id: 501,
          title: "证据跳转课程",
          description: "resourceId-only evidence navigation contract",
        },
      ]);
    }

    if (
      pathname === "/api/ai/assistant/sessions" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, []);
    }

    if (
      pathname === "/api/ai/assistant/sessions" &&
      request.method() === "POST"
    ) {
      const body = request.postDataJSON();
      return fulfillApi(route, {
        id: 9001,
        courseId: body.courseId,
        title: body.title,
        messages: body.messages || [],
        createdAt: "2026-08-19T08:00:00Z",
        updatedAt: "2026-08-19T08:00:00Z",
      });
    }

    if (
      pathname === "/api/ai/assistant/sessions/9001" &&
      request.method() === "PUT"
    ) {
      const body = request.postDataJSON();
      return fulfillApi(route, {
        id: 9001,
        courseId: body.courseId,
        title: body.title,
        messages: body.messages || [],
      });
    }

    if (pathname === "/api/ai/assistant/chat" && request.method() === "POST") {
      return fulfillApi(route, {
        answer: "证据已返回，但只有 resourceId。",
        evidence: [
          {
            resourceId: 77,
            courseId: 501,
            sectionId: 9,
            title: "只有资源编号的证据",
            snippet: "这条证据没有可解析的 sourceUrl。",
          },
        ],
      });
    }

    if (
      pathname === "/api/ai/assistant/saved-assets" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, []);
    }

    if (
      pathname === "/api/ai/assistant/memories" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, []);
    }

    return fulfillApi(route, {});
  });

  await page.goto("/assistant");
  await expect(
    page.getByRole("heading", { name: "证据跳转课程" }),
  ).toBeVisible();

  await page.getByPlaceholder("输入你的问题...").fill("解释这节课的重点");
  await page.getByRole("button", { name: "输入你的问题..." }).click();
  await expect(page.getByText("只有资源编号的证据")).toBeVisible();

  await page.getByRole("button", { name: /只有资源编号的证据/ }).click();

  await expect(page).toHaveURL(/\/course\/501(\?|$)/);
  expect(page.url()).not.toContain("/resources/77");
  expect(requestedPaths).not.toContain("HEAD /resources/77");
  expect(requestedPaths).not.toContain("GET /api/resources/77");
});
