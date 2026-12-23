import { test, expect } from "@playwright/test";
import { Buffer } from "node:buffer";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({
  viewport: { width: 390, height: 950 },
  forcedColors: "active",
  reducedMotion: "reduce",
  serviceWorkers: "block",
});

const profile = { id: 3, role: "STUDENT", nickname: "合成学生" };
const focusChecks = new WeakMap();
const fail = (route, status, message) =>
  route.fulfill({
    status,
    contentType: "application/json",
    body: JSON.stringify({ code: status, msg: message }),
  });

async function install(page, handler) {
  await page.emulateMedia({ forcedColors: "active", reducedMotion: "reduce" });
  focusChecks.set(page, []);
  await seedSession(page, profile);
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (await handler(route, path)) return;
    return fulfillApi(route, path === "/api/auth/profile" ? profile : []);
  });
}

const sampleFocus = (element) => {
  let current = element;
  const ancestors = [];
  for (
    let index = 0;
    current && index < 3;
    index++, current = current.parentElement
  ) {
    const css = window.getComputedStyle(current);
    ancestors.push({
      tag: current.tagName,
      className: current.className,
      outline: css.outlineStyle,
      outlineWidth: parseFloat(css.outlineWidth),
      boxShadow: css.boxShadow,
      border: [css.borderTopWidth, css.borderTopStyle, css.borderTopColor],
    });
  }
  return { visible: element.matches(":focus-visible"), ancestors };
};

async function keyboardFocus(page, target) {
  const before = await target.evaluate(sampleFocus);
  for (let index = 0; index < 70; index++) {
    await page.keyboard.press("Tab");
    if (
      await target.evaluate((element) => element === document.activeElement)
    ) {
      await expect(target).toBeFocused();
      const focus = await target.evaluate(sampleFocus);
      focus.before = before.ancestors;
      focus.indicator = focus.ancestors.some(
        (css, index) =>
          (css.outline !== "none" && css.outlineWidth > 0) ||
          css.boxShadow !== "none" ||
          JSON.stringify(css.border) !==
            JSON.stringify(before.ancestors[index]?.border),
      );
      focusChecks.get(page).push(focus);
      return focus;
    }
  }
  throw new Error("Target is not reachable by Tab within 70 controls");
}

async function evidence(page, info, name, details = {}) {
  const geometry = await page.evaluate(() => ({
    forcedColors: window.matchMedia("(forced-colors: active)").matches,
    viewportWidth: window.innerWidth,
    documentWidth: document.documentElement.scrollWidth,
    bodyWidth: document.body.scrollWidth,
  }));
  writeFileSync(
    info.outputPath(`${name}.json`),
    JSON.stringify(
      {
        evidence: "Mock API Chromium forced-colors",
        ...geometry,
        focusChecks: focusChecks.get(page),
        ...details,
      },
      null,
      2,
    ),
  );
  await page.screenshot({
    path: info.outputPath(`${name}.png`),
    animations: "disabled",
    fullPage: true,
  });
  expect(geometry.forcedColors).toBe(true);
  expect(geometry.documentWidth).toBeLessThanOrEqual(
    geometry.viewportWidth + 1,
  );
  expect(geometry.bodyWidth).toBeLessThanOrEqual(geometry.viewportWidth + 1);
}

function assertFocus(page) {
  expect(
    focusChecks.get(page).filter((focus) => !focus.visible || !focus.indicator),
    "Keyboard focus needs a visible indicator in forced-colors",
  ).toEqual([]);
}

test("forced colors assignment unknown result keeps draft and keyboard readback", async ({
  page,
}, info) => {
  let writes = 0;
  let reads = 0;
  await install(page, async (route, path) => {
    if (path === "/api/assignments/learning") {
      reads++;
      await fulfillApi(route, [
        {
          id: 1,
          title: "合成作业",
          courseId: 10,
          courseTitle: "合成课程",
          submitted: false,
          graded: false,
        },
      ]);
      return true;
    }
    if (path === "/api/submissions") {
      writes++;
      await fail(route, 503, "Synthetic unavailable submission");
      return true;
    }
    return false;
  });
  await page.goto("/assignments?assignmentId=1");
  const open = page
    .locator(".assignment-row")
    .getByRole("button", { name: "打开提交流程", exact: true });
  await keyboardFocus(page, open);
  await page.keyboard.press("Enter");
  const dialog = page.getByRole("dialog", {
    name: "提交作业 · 合成作业",
    exact: true,
  });
  const input = dialog.locator("textarea");
  await keyboardFocus(page, input);
  await page.keyboard.type("A retained synthetic answer");
  await dialog.locator('input[type="file"]').setInputFiles({
    name: "answer.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("Synthetic answer"),
  });
  const submit = dialog.getByRole("button", { name: "提交作业", exact: true });
  await keyboardFocus(page, submit);
  await page.keyboard.press("Enter");
  await expect(dialog.getByRole("alert")).toContainText("提交结果未知");
  await expect(input).toHaveValue("A retained synthetic answer");
  await expect(dialog).toContainText("answer.txt");
  await expect(submit).toBeDisabled();
  const check = dialog.getByRole("button", {
    name: "核对提交状态",
    exact: true,
  });
  const focus = await keyboardFocus(page, check);
  const before = reads;
  await page.keyboard.press("Enter");
  await expect.poll(() => reads).toBeGreaterThan(before);
  await expect(submit).toBeDisabled();
  await expect(input).toHaveValue("A retained synthetic answer");
  expect(writes).toBe(1);
  await evidence(page, info, "assignment-unknown-retained", {
    focus,
    writes,
    reads,
  });
  assertFocus(page);
});

test("forced colors quiz selection is visible and unknown submit only reads result", async ({
  page,
}, info) => {
  let writes = 0;
  let starts = 0;
  let reads = 0;
  let canReadResult = false;
  await install(page, async (route, path) => {
    if (path === "/api/quizzes/10") {
      await fulfillApi(route, {
        quiz: { id: 10, title: "强制配色测验", durationMinutes: 60 },
        questions: [
          {
            id: 1,
            type: "SINGLE",
            content: "选择一种明确的答案",
            options: '["第一项","第二项"]',
          },
        ],
      });
      return true;
    }
    if (path.endsWith("/start")) {
      starts++;
      await fulfillApi(route, {
        status: "IN_PROGRESS",
        remainingSeconds: 3600,
      });
      return true;
    }
    if (path.endsWith("/attempt")) {
      reads++;
      await fulfillApi(
        route,
        canReadResult
          ? { status: "SUBMITTED", score: 8, remainingSeconds: 0 }
          : null,
      );
      return true;
    }
    if (path.endsWith("/submit")) {
      writes++;
      await fail(route, 503, "Synthetic lost submit response");
      return true;
    }
    return false;
  });
  await page.goto("/quiz/10/attempt");
  const first = page.getByRole("radio").first();
  const second = page.getByRole("radio").nth(1);
  const focus = await keyboardFocus(page, first);
  await page.keyboard.press("ArrowRight");
  await expect(second).toBeFocused();
  await expect(second).toHaveAttribute("aria-checked", "true");
  await expect(first).toHaveAttribute("aria-checked", "false");
  // Move focus away so a focus ring cannot masquerade as a selected-state cue.
  await page.keyboard.press("Tab");
  const styles = await page.getByRole("radio").evaluateAll((elements) =>
    elements.map((element) => {
      const css = window.getComputedStyle(element);
      const before = window.getComputedStyle(element, "::before");
      const after = window.getComputedStyle(element, "::after");
      return {
        checked: element.getAttribute("aria-checked"),
        border: [
          css.borderTopWidth,
          css.borderTopStyle,
          css.borderRightWidth,
          css.borderRightStyle,
        ],
        outline: [css.outlineStyle, css.outlineWidth],
        marker: [before.content, after.content],
        text: element.textContent.trim(),
      };
    }),
  );
  await evidence(page, info, "quiz-selected", { focus, styles });
  const structuralCue =
    JSON.stringify(styles[0].border) !== JSON.stringify(styles[1].border) ||
    JSON.stringify(styles[0].outline) !== JSON.stringify(styles[1].outline) ||
    JSON.stringify(styles[0].marker) !== JSON.stringify(styles[1].marker) ||
    /✓|✔|☑|已选|selected/i.test(styles[1].text);
  await keyboardFocus(page, page.locator(".submit-btn"));
  await page.keyboard.press("Enter");
  const confirm = page
    .locator(".el-message-box")
    .getByRole("button", { name: "提交", exact: true });
  await keyboardFocus(page, confirm);
  await page.keyboard.press("Enter");
  const alert = page.locator(".quiz-state-detail[role=alert]");
  await expect(alert).toContainText("未知");
  await expect(second).toHaveAttribute("aria-checked", "true");
  await expect(second).toBeDisabled();
  const retry = alert.getByRole("button");
  await keyboardFocus(page, retry);
  canReadResult = true;
  await page.keyboard.press("Enter");
  await expect(page.locator(".result-score strong")).toHaveText("8");
  expect(writes).toBe(1);
  expect(starts).toBe(1);
  await evidence(page, info, "quiz-read-only-recovered", {
    writes,
    starts,
    reads,
  });
  expect(
    structuralCue,
    "Selected radio needs a visible cue beyond color after focus moves away",
  ).toBe(true);
  assertFocus(page);
});

test("forced colors peer closed task retains comment and textual read-only status", async ({
  page,
}, info) => {
  let closed = false;
  let writes = 0;
  await install(page, async (route, path) => {
    if (path === "/api/peer-review/my-tasks") {
      await fulfillApi(route, [
        {
          taskId: 5,
          submissionId: 9,
          assignmentId: 10,
          assignmentTitle: "合成互评",
          content: "请评价正文与论据，并给出具体改进建议。",
          maxScore: 100,
          taskStatus: closed ? "CLOSED" : "OPEN",
          submitted: false,
          status: "PENDING",
        },
      ]);
      return true;
    }
    if (path === "/api/peer-review/5/submit") {
      closed = true;
      writes++;
      await fail(route, 409, "Synthetic closed review task");
      return true;
    }
    return false;
  });
  await page.goto("/peer-reviews/5/submit?submissionId=9");
  const input = page.locator("textarea");
  await keyboardFocus(page, input);
  await page.keyboard.type("Retain this detailed unpublished review.");
  const submit = page.getByRole("button", { name: "提交互评", exact: true });
  const focus = await keyboardFocus(page, submit);
  await page.keyboard.press("Enter");
  const confirm = page.getByRole("button", { name: "确认", exact: true });
  await keyboardFocus(page, confirm);
  await page.keyboard.press("Enter");
  const status = page.getByTestId("peer-review-submit-closed");
  await expect(status).toBeVisible();
  await expect(status).toContainText("关闭");
  await expect(status).toHaveAttribute("role", "status");
  await expect(input).toHaveValue("Retain this detailed unpublished review.");
  await expect(input).toBeDisabled();
  await expect(submit).toBeDisabled();
  expect(writes).toBe(1);
  await keyboardFocus(
    page,
    page
      .locator(".review-form")
      .getByRole("button", { name: "取消", exact: true }),
  );
  await evidence(page, info, "peer-closed-retained", { focus, writes });
  assertFocus(page);
});

test("forced colors assistant preserves unsent draft and reports denied generation in text", async ({
  page,
}, info) => {
  let writes = 0;
  const session = {
    id: 801,
    courseId: 501,
    title: "合成学习会话",
    messages: [
      {
        role: "assistant",
        content: "Use recorded evidence before conclusions.",
        evidence: [],
      },
    ],
  };
  await install(page, async (route, path) => {
    if (path === "/api/enrollments") {
      await fulfillApi(route, [{ id: 501, title: "合成课程" }]);
      return true;
    }
    if (path === "/api/ai/assistant/sessions") {
      await fulfillApi(route, [session]);
      return true;
    }
    if (path === "/api/ai/assistant/sessions/801") {
      await fulfillApi(route, session);
      return true;
    }
    if (path === "/api/ai/assistant/chat") {
      writes++;
      await fail(route, 403, "Synthetic assistant capability denied");
      return true;
    }
    return false;
  });
  await page.goto("/assistant?session=801");
  await expect(page.locator(".message-text")).toContainText(
    "Use recorded evidence",
  );
  const input = page.locator(".composer-input textarea");
  const focus = await keyboardFocus(page, input);
  await page.keyboard.type("Retain this unsent draft before sending.");
  const mode = page.locator(".assistant-draft-controls button");
  await keyboardFocus(page, mode);
  await page.keyboard.press("Enter");
  await expect(mode).toHaveAttribute("aria-pressed", "true");
  await expect(input).toHaveValue("Retain this unsent draft before sending.");
  await page.keyboard.press("Enter");
  await expect(mode).toHaveAttribute("aria-pressed", "false");
  await expect(input).toHaveValue("Retain this unsent draft before sending.");
  await evidence(page, info, "assistant-unsent-draft", { focus, writes });
  await keyboardFocus(page, page.locator(".composer-send"));
  await page.keyboard.press("Enter");
  await expect(page.locator(".message-text").last()).toContainText(
    "Synthetic assistant capability denied",
  );
  await expect(page.locator(".assistant-messages")).toContainText(
    "Retain this unsent draft before sending.",
  );
  await expect(page.locator("[data-save-asset-trigger]")).toHaveCount(0);
  await expect(page.locator(".composer-stop")).toHaveCount(0);
  expect(writes).toBe(1);
  await keyboardFocus(page, input);
  await evidence(page, info, "assistant-denied-text", { writes });
  assertFocus(page);
});
