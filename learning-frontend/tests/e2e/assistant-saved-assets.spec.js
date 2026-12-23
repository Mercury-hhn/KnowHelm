import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const COURSE_ID = 501;
const SESSION_ID = 801;
const SERVER_TURN_ID = 7001;
const ANSWER_TEXT =
  "服务端已持久化回答：动态规划需要定义状态、转移方程和边界。";

const textHash = (value) => {
  let hash = 0;
  const input = String(value || "");
  for (let index = 0; index < input.length; index += 1) {
    hash = (hash * 31 + input.charCodeAt(index)) >>> 0;
  }
  return hash.toString(36);
};

const mockAssistantApis = async (page, options = {}) => {
  const state = {
    chatTurnId: "",
    savedAssetPostCount: 0,
    savedAssetPayload: null,
    savedAssetIdempotencyKey: "",
    turnsRequested: false,
    staleLatestTurn: Boolean(options.staleLatestTurn),
  };

  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/enrollments" && request.method() === "GET") {
      return fulfillApi(
        route,
        options.courses || [
          {
            id: COURSE_ID,
            title: "算法设计",
            description: "用于 Assistant saved-assets E2E 的课程",
          },
        ],
      );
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
        id: SESSION_ID,
        courseId: body.courseId,
        title: body.title,
        messages: body.messages || [],
        createdAt: "2026-08-16T10:00:00Z",
        updatedAt: "2026-08-16T10:00:00Z",
      });
    }

    if (
      pathname === `/api/ai/assistant/sessions/${SESSION_ID}` &&
      request.method() === "PUT"
    ) {
      const body = request.postDataJSON();
      return fulfillApi(route, {
        id: SESSION_ID,
        courseId: body.courseId,
        title: body.title,
        messages: body.messages || [],
        createdAt: "2026-08-16T10:00:00Z",
        updatedAt: "2026-08-16T10:00:01Z",
      });
    }

    if (pathname === "/api/ai/assistant/chat" && request.method() === "POST") {
      const body = request.postDataJSON();
      state.chatTurnId = body.turnId;
      return fulfillApi(route, {
        answer: ANSWER_TEXT,
        evidence: [
          {
            title: "动态规划课程资料",
            snippet: "状态定义、状态转移和边界条件是动态规划的核心证据。",
          },
        ],
      });
    }

    if (
      pathname === `/api/ai/assistant/sessions/${SESSION_ID}/turns` &&
      request.method() === "GET"
    ) {
      state.turnsRequested = true;
      const latestRequestId = state.staleLatestTurn
        ? "server-newer-but-not-current"
        : state.chatTurnId;
      return fulfillApi(route, [
        {
          id: 6001,
          requestId: "older-persisted-turn",
          status: "PERSISTED",
          answer: "旧回答不应被保存。",
          completedAt: "2026-08-16T09:59:00Z",
        },
        {
          id: SERVER_TURN_ID,
          requestId: latestRequestId,
          status: "PERSISTED",
          answer: ANSWER_TEXT,
          completedAt: "2026-08-16T10:00:05Z",
        },
      ]);
    }

    if (
      pathname === `/api/ai/assistant/sessions/${SESSION_ID}/saved-assets` &&
      request.method() === "POST"
    ) {
      state.savedAssetPostCount += 1;
      state.savedAssetPayload = request.postDataJSON();
      state.savedAssetIdempotencyKey = request.headers()["idempotency-key"];
      return fulfillApi(route, {
        id: 9001,
        courseId: COURSE_ID,
        sourceSessionId: SESSION_ID,
        sourceTurnId: state.savedAssetPayload.sourceTurnId,
        sourceRequestId: state.chatTurnId,
        sourceCapability: "CHAT",
        kind: state.savedAssetPayload.kind,
        status: "SAVED",
        title: state.savedAssetPayload.title,
        selectedText: state.savedAssetPayload.selectedText,
        createdAt: "2026-08-16T10:00:06Z",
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

  return state;
};

const openAssistantAndAsk = async (page) => {
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });

  await page.goto("/assistant");
  await expect(page.getByRole("heading", { name: "算法设计" })).toBeVisible();

  await page.getByPlaceholder("输入你的问题...").fill("请解释动态规划。");
  const chatResponse = page.waitForResponse(
    (response) =>
      response.url().includes("/api/ai/assistant/chat") &&
      response.request().method() === "POST",
  );
  await page.getByRole("button", { name: "输入你的问题..." }).click();
  await chatResponse;
  await expect(
    page.locator(".assistant-messages").getByText(ANSWER_TEXT),
  ).toBeVisible();
};

test("学生发送问题后可以只保存服务端最新 PERSISTED turn 对应的回答", async ({
  page,
}) => {
  const state = await mockAssistantApis(page);
  await openAssistantAndAsk(page);

  await page.getByRole("button", { name: "保存回答" }).click();

  await expect.poll(() => state.turnsRequested).toBe(true);
  await expect.poll(() => state.savedAssetPostCount).toBe(1);
  expect(state.savedAssetPayload).toEqual({
    sourceTurnId: SERVER_TURN_ID,
    kind: "NOTEBOOK",
    title: "请解释动态规划。",
    selectedText: ANSWER_TEXT,
  });
  expect(state.savedAssetIdempotencyKey).toBe(
    [
      "assistant-saved-asset",
      String(SESSION_ID),
      state.chatTurnId,
      "NOTEBOOK",
      textHash(ANSWER_TEXT),
    ].join(":"),
  );

  const savedAssetsPanel = page.locator(".assistant-saved-assets");
  await expect(savedAssetsPanel.getByText("内容已保存")).toBeVisible();
  await expect(savedAssetsPanel.getByText("请解释动态规划。")).toBeVisible();
  await expect(savedAssetsPanel.getByText(ANSWER_TEXT)).toBeVisible();
  await expect(
    savedAssetsPanel.getByText(`请求 ${state.chatTurnId}`),
  ).toBeVisible();
});

test("服务端最新 PERSISTED turn 不匹配当前 requestId 时不会从消息内容推断 turnId 保存", async ({
  page,
}) => {
  const state = await mockAssistantApis(page, { staleLatestTurn: true });
  await openAssistantAndAsk(page);

  await page.getByRole("button", { name: "保存回答" }).click();

  await expect.poll(() => state.turnsRequested).toBe(true);
  await expect.poll(() => state.savedAssetPostCount, { timeout: 1000 }).toBe(0);
  await expect(
    page.getByText("无法确认最新回答已持久化，请刷新对话后再试。"),
  ).toBeVisible();
});

test("课程选择器支持方向键、Escape 和关闭后的焦点恢复", async ({ page }) => {
  await mockAssistantApis(page, {
    courses: [
      { id: COURSE_ID, title: "算法设计" },
      { id: COURSE_ID + 1, title: "数据库系统" },
    ],
  });
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });
  await page.goto("/assistant");

  const trigger = page.locator(".dropdown-trigger");
  await expect(trigger).toHaveAttribute("aria-haspopup", "listbox");
  await expect(trigger).toHaveAttribute("aria-expanded", "false");
  await trigger.focus();
  await page.keyboard.press("ArrowDown");

  const listbox = page.getByRole("listbox", { name: "当前课程" });
  const options = listbox.getByRole("option");
  await expect(listbox).toBeVisible();
  await expect(options).toHaveCount(2);
  await expect(options.nth(0)).toBeFocused();

  await page.keyboard.press("ArrowDown");
  await expect(options.nth(1)).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(trigger).toHaveAttribute("aria-expanded", "false");
  await expect(trigger).toBeFocused();
  await expect(trigger).toContainText("数据库系统");

  await page.keyboard.press("ArrowDown");
  await expect(options.nth(1)).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(trigger).toHaveAttribute("aria-expanded", "false");
  await expect(trigger).toBeFocused();
});
