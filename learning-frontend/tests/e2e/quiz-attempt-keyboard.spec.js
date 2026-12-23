import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const QUIZ_ID = 42;

const mockQuizAttemptApis = async (page, options = {}) => {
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

    if (pathname === `/api/quizzes/${QUIZ_ID}` && request.method() === "GET") {
      return fulfillApi(route, {
        quiz: {
          id: QUIZ_ID,
          title: "键盘可访问性测验",
          durationMinutes: 15,
        },
        questions: [
          {
            id: 1001,
            type: "SINGLE",
            content: "第一题：以下哪个结构适合先进先出？",
            options: ["栈", "队列", "树", "图"],
          },
          {
            id: 1002,
            type: "MULTI",
            content: "第二题：出现过拟合时，可以优先采取哪些处理方式？",
            options: [
              "增加验证集观察",
              "降低模型复杂度",
              "只提高训练轮数",
              "补充正则化",
            ],
          },
          {
            id: 1003,
            type: "SHORT",
            content: "第三题：为什么只看准确率可能误判模型效果？",
            options: [],
          },
        ],
      });
    }

    if (
      pathname === `/api/quizzes/${QUIZ_ID}/start` &&
      request.method() === "POST"
    ) {
      return fulfillApi(route, {
        id: 9001,
        status: "IN_PROGRESS",
        remainingSeconds: 900,
      });
    }

    if (
      pathname === `/api/quizzes/${QUIZ_ID}/submit` &&
      request.method() === "PUT"
    ) {
      if (options.submitHandler) {
        return options.submitHandler(route, request);
      }
      return fulfillApi(route, {
        id: 9001,
        status: "SUBMITTED",
        score: 88,
      });
    }

    return fulfillApi(route, {});
  });
};

const openMockedQuizAttempt = async (page, options) => {
  await mockQuizAttemptApis(page, options);
  await page.goto(`/quiz/${QUIZ_ID}/attempt`);
  await expect(
    page.getByRole("heading", { name: "第一题：以下哪个结构适合先进先出？" }),
  ).toBeVisible();
};

test("测验题干可聚焦并通过 Tab 进入单选题唯一 roving tab stop", async ({
  page,
}) => {
  await openMockedQuizAttempt(page);

  const heading = page.getByRole("heading", {
    name: "第一题：以下哪个结构适合先进先出？",
  });
  await heading.focus();
  await expect(heading).toBeFocused();

  const radios = page.getByRole("radio");
  await expect(radios).toHaveCount(4);
  await expect(radios.filter({ hasText: "栈" })).toHaveAttribute(
    "tabindex",
    "0",
  );
  await expect(radios.filter({ hasText: "队列" })).toHaveAttribute(
    "tabindex",
    "-1",
  );

  await page.keyboard.press("Tab");

  await expect(radios.filter({ hasText: "栈" })).toBeFocused();
});

test("单选题方向键会改变 aria-checked 并移动焦点", async ({ page }) => {
  await openMockedQuizAttempt(page);

  const firstRadio = page.getByRole("radio", { name: /栈/ });
  const secondRadio = page.getByRole("radio", { name: /队列/ });
  await firstRadio.focus();

  await page.keyboard.press("ArrowRight");

  await expect(firstRadio).toHaveAttribute("aria-checked", "false");
  await expect(secondRadio).toHaveAttribute("aria-checked", "true");
  await expect(secondRadio).toBeFocused();
});

test("键盘触发下一题后焦点落到新题题干", async ({ page }) => {
  await openMockedQuizAttempt(page);

  await page.getByRole("button", { name: "下一题" }).focus();
  await page.keyboard.press("Enter");

  await expect(
    page.getByRole("heading", {
      name: "第二题：出现过拟合时，可以优先采取哪些处理方式？",
    }),
  ).toBeFocused();
});

test("题号按钮可键盘触发并更新 aria-current", async ({ page }) => {
  await openMockedQuizAttempt(page);

  const firstDot = page.getByRole("button", { name: "第 1 题" });
  const secondDot = page.getByRole("button", { name: "第 2 题" });
  await expect(firstDot).toHaveAttribute("aria-current", "step");

  await secondDot.focus();
  await page.keyboard.press("Enter");

  await expect(secondDot).toHaveAttribute("aria-current", "step");
  await expect(
    page.getByRole("heading", {
      name: "第二题：出现过拟合时，可以优先采取哪些处理方式？",
    }),
  ).toBeFocused();
});

test("多选题可通过 Tab 聚焦并用 Space 切换复选状态", async ({ page }) => {
  await openMockedQuizAttempt(page);

  await page.getByRole("button", { name: "下一题" }).click();
  await expect(
    page.getByRole("heading", {
      name: "第二题：出现过拟合时，可以优先采取哪些处理方式？",
    }),
  ).toBeFocused();

  await page.keyboard.press("Tab");
  const validationOption = page.getByRole("checkbox", {
    name: /增加验证集观察/,
  });
  await expect(validationOption).toBeFocused();
  await page.keyboard.press("Space");
  await expect(validationOption).toHaveAttribute("aria-checked", "true");

  await page.keyboard.press("Tab");
  const simplifyOption = page.getByRole("checkbox", {
    name: /降低模型复杂度/,
  });
  await expect(simplifyOption).toBeFocused();
  await page.keyboard.press("Space");
  await expect(simplifyOption).toHaveAttribute("aria-checked", "true");
});

test("简答题保持输入焦点并在提交等待期间锁定提交入口", async ({ page }) => {
  let releaseSubmit;
  let markSubmitReceived;
  let submittedAnswers;
  const submitReceived = new Promise((resolve) => {
    markSubmitReceived = resolve;
  });

  await openMockedQuizAttempt(page, {
    submitHandler: async (route, request) => {
      submittedAnswers = request.postDataJSON();
      markSubmitReceived();
      await new Promise((resolve) => {
        releaseSubmit = resolve;
      });
      return fulfillApi(route, {
        id: 9001,
        status: "SUBMITTED",
        score: 91,
      });
    },
  });

  const firstRadio = page.getByRole("radio", { name: /栈/ });
  const secondRadio = page.getByRole("radio", { name: /队列/ });
  await firstRadio.focus();
  await page.keyboard.press("ArrowRight");
  await expect(secondRadio).toBeFocused();

  await page.getByRole("button", { name: "下一题" }).click();
  await page.keyboard.press("Tab");
  await page.keyboard.press("Space");
  await page.keyboard.press("Tab");
  await page.keyboard.press("Space");

  await page.getByRole("button", { name: "下一题" }).click();
  const shortInput = page.getByPlaceholder("请输入你的答案...");
  await shortInput.fill("准确率会掩盖类别不均衡下的召回缺口。");
  await expect(shortInput).toBeFocused();

  const headerSubmit = page.locator(".submit-btn");
  const footerSubmit = page.locator(".nav-footer .nav-btn.primary");
  await footerSubmit.click();
  await page
    .getByRole("dialog", { name: "提交答卷" })
    .getByRole("button", { name: "提交" })
    .click();
  await submitReceived;

  await expect(headerSubmit).toBeDisabled();
  await expect(footerSubmit).toBeDisabled();
  await expect(headerSubmit).toHaveAttribute("aria-busy", "true");
  await expect(footerSubmit).toHaveAttribute("aria-busy", "true");
  await expect(headerSubmit).toContainText("提交答卷...");
  await expect(footerSubmit).toContainText("提交答卷...");

  releaseSubmit();

  await expect(page.getByRole("heading", { name: "提交成功" })).toBeVisible();
  expect(submittedAnswers).toEqual({
    1001: "B",
    1002: ["A", "B"],
    1003: "准确率会掩盖类别不均衡下的召回缺口。",
  });
});
