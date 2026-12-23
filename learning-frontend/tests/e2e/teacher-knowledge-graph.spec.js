import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
test.use({ serviceWorkers: "block" });

test("教师端在 mock 抽取结果下不会进入知识图谱保存流程", async ({ page }) => {
  await seedSession(page, {
    id: 7,
    username: "teacher01",
    nickname: "教师乙",
    role: "TEACHER",
  });

  let saveCalled = false;

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (
      !pathname.startsWith("/api/") &&
      pathname !== "/sections" &&
      pathname !== "/resources"
    ) {
      return route.continue();
    }

    if (pathname === "/api/auth/me")
      return fulfillApi(route, {
        id: 7,
        username: "teacher01",
        role: "TEACHER",
      });
    if (pathname === "/api/courses/teaching" && request.method() === "GET") {
      return fulfillApi(route, { records: [{ id: 1, title: "数据结构" }] });
    }

    if (
      pathname === "/api/knowledge-graph/data" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, { nodes: [], links: [], mock: false });
    }

    if (
      pathname === "/api/knowledge-graph/search" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/sections" && request.method() === "GET") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/resources" && request.method() === "GET") {
      return fulfillApi(route, []);
    }

    if (
      pathname === "/api/knowledge-graph/extract" &&
      request.method() === "POST"
    ) {
      return fulfillApi(route, {
        entities: [{ name: "链表", type: "CONCEPT" }],
        relations: [],
        mock: true,
        message: "当前环境未接入真实 AI 抽取能力，禁止保存模拟知识图谱。",
      });
    }

    if (
      pathname === "/api/knowledge-graph/save" &&
      request.method() === "POST"
    ) {
      saveCalled = true;
      return fulfillApi(route, {});
    }

    return fulfillApi(route, {});
  });

  await page.goto("/teach/knowledge-graph");

  await page.getByTestId("knowledge-course-select").click();
  await page.getByRole("option", { name: "数据结构" }).click();
  await page.getByTestId("knowledge-extract-button").click();

  const dialog = page.getByRole("dialog", { name: "提取知识点" });
  await dialog
    .getByPlaceholder("粘贴课程内容文本，系统将自动提取知识实体...")
    .fill("链表、栈与队列的关系。");
  await dialog.getByRole("button", { name: "开始提取" }).click();

  await expect(
    page.getByText("当前环境未接入真实 AI 抽取能力，禁止保存模拟知识图谱。"),
  ).toBeVisible();
  await expect(page.getByRole("dialog", { name: "提取结果预览" })).toHaveCount(
    0,
  );
  expect(saveCalled).toBe(false);
});
