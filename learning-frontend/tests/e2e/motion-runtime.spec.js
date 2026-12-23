import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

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

const animationSnapshot = async (page) =>
  page.evaluate(() =>
    document.getAnimations({ subtree: true }).map((animation) => {
      const timing = animation.effect?.getTiming?.() || {};
      const keyframes = animation.effect?.getKeyframes?.() || [];
      return {
        currentTime: animation.currentTime,
        playState: animation.playState,
        duration: timing.duration,
        iterations: timing.iterations,
        properties: keyframes.flatMap((frame) => Object.keys(frame)),
      };
    }),
  );

const expectReducedMotionRuntime = async (page) => {
  await expect
    .poll(() =>
      page.evaluate(
        () => window.matchMedia("(prefers-reduced-motion: reduce)").matches,
      ),
    )
    .toBe(true);

  await expect
    .poll(
      async () => {
        const animations = await animationSnapshot(page);
        return animations.filter(
          (animation) =>
            animation.playState === "running" &&
            (animation.iterations === Infinity ||
              animation.properties.some((property) =>
                /transform|translate|scale/i.test(property),
              )),
        ).length;
      },
      { timeout: 1500 },
    )
    .toBe(0);
};

const expectStableBox = async (locator) => {
  await expect(locator).toBeVisible();
  const before = await locator.boundingBox();
  expect(before).not.toBeNull();

  await locator.page().waitForTimeout(250);

  const after = await locator.boundingBox();
  expect(after).not.toBeNull();
  expect(Math.abs(after.x - before.x)).toBeLessThanOrEqual(0.5);
  expect(Math.abs(after.y - before.y)).toBeLessThanOrEqual(0.5);
};

const mockAssistantApis = async (page) => {
  const state = {
    chatTurnId: "",
    savedAssetPostCount: 0,
    savedAssetIdempotencyKey: "",
    savedAssetPayload: null,
  };

  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname === "/api/enrollments" && request.method() === "GET") {
      return fulfillApi(route, [
        {
          id: COURSE_ID,
          title: "算法设计",
          description: "用于 Assistant motion E2E 的课程",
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
        id: SESSION_ID,
        courseId: body.courseId,
        title: body.title,
        messages: body.messages || [],
        createdAt: "2026-08-17T10:00:00Z",
        updatedAt: "2026-08-17T10:00:00Z",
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
        createdAt: "2026-08-17T10:00:00Z",
        updatedAt: "2026-08-17T10:00:01Z",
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
      return fulfillApi(route, [
        {
          id: SERVER_TURN_ID,
          requestId: state.chatTurnId,
          status: "PERSISTED",
          answer: ANSWER_TEXT,
          completedAt: "2026-08-17T10:00:05Z",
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
        createdAt: "2026-08-17T10:00:06Z",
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

test.use({
  reducedMotion: "reduce",
});

test("AI Assistant 在减少动态效果下发送和保存回答不会产生持续动画或位移", async ({
  page,
}) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
  await seedSession(page, {
    id: 2,
    username: "student01",
    nickname: "学生甲",
    role: "STUDENT",
  });
  const state = await mockAssistantApis(page);

  await page.goto("/assistant");
  await expect(page.getByRole("heading", { name: "算法设计" })).toBeVisible();
  await expectReducedMotionRuntime(page);

  await page.getByPlaceholder("输入你的问题...").fill("请解释动态规划。");
  const chatResponse = page.waitForResponse(
    (response) =>
      response.url().includes("/api/ai/assistant/chat") &&
      response.request().method() === "POST",
  );
  await page.getByRole("button", { name: "输入你的问题..." }).click();
  await chatResponse;

  const answer = page.locator(".assistant-messages").getByText(ANSWER_TEXT);
  await expect(answer).toBeVisible();
  await expectStableBox(answer);
  await expectReducedMotionRuntime(page);

  await page.getByRole("button", { name: "保存回答" }).click();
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

  await expect(
    page.locator(".assistant-saved-assets").getByText("内容已保存"),
  ).toBeVisible();
  await expectStableBox(answer);
  await expectReducedMotionRuntime(page);
});

test("学习日历新增计划弹窗在 reduced-motion 下支持 Esc 关闭、焦点恢复且保持视口内可见", async ({
  page,
}) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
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
    if (pathname === "/api/calendar/events" && request.method() === "GET") {
      return fulfillApi(route, []);
    }
    if (pathname === "/api/stats/heatmap" && request.method() === "GET") {
      return fulfillApi(route, { data: [] });
    }
    return fulfillApi(route, {});
  });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/calendar");
  await expect(page.locator(".calendar-page")).toBeVisible();
  await expectReducedMotionRuntime(page);

  const addPlanButton = page.getByRole("button", { name: "添加计划" });
  await addPlanButton.focus();
  await expect(addPlanButton).toBeFocused();
  await addPlanButton.click();

  const dialog = page.getByRole("dialog", { name: "添加学习计划" });
  await expect(dialog).toBeVisible();
  await expect(page.getByLabel("标题")).toBeFocused();

  const box = await dialog.boundingBox();
  expect(box).not.toBeNull();
  expect(box.x).toBeGreaterThanOrEqual(0);
  expect(box.y).toBeGreaterThanOrEqual(0);
  expect(box.x + box.width).toBeLessThanOrEqual(390);
  expect(box.y + box.height).toBeLessThanOrEqual(844);
  await expectReducedMotionRuntime(page);

  await page.keyboard.press("Escape");
  await expect(dialog).toHaveCount(0);
  await expect(addPlanButton).toBeFocused();
  await expectReducedMotionRuntime(page);
});
