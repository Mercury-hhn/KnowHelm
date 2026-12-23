import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

async function setup(page, theme) {
  const profile = {
    id: 9204,
    username: "synthetic-text-student",
    role: "STUDENT",
  };
  await seedSession(page, profile);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  const calls = [];
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    calls.push({ path, method: request.method() });
    if (request.method() !== "GET")
      throw new Error(`Unexpected write: ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, profile);
    if (path === "/api/enrollments")
      return fulfillApi(route, [
        { id: 7, title: "合成课程 Synthetic algorithms" },
      ]);
    if (path === "/api/learn/wrong-questions")
      return fulfillApi(route, [
        {
          id: 41,
          courseId: 7,
          assignmentId: 12,
          mastered: false,
          reviewCount: 2,
          createdAt: "2026-10-30T10:00:00+08:00",
          questionContent:
            "合成题干 Synthetic question " + "longUnbrokenQuestion".repeat(12),
          userAnswer: "错误答案 " + "longUnbrokenAnswer".repeat(8),
          correctAnswer: "正确答案 O(n)",
          explanation:
            "合成解释 **Synthetic explanation** " +
            "longUnbrokenExplanation".repeat(12),
        },
      ]);
    return fulfillApi(route, []);
  });
  await page.goto("/wrong-questions?courseId=7");
  await expect(page.locator(".question-card")).toBeVisible();
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  return calls;
}

async function measure(root, selectors) {
  return root.evaluate(
    (element, values) =>
      values.map((selector) => {
        const node = element.querySelector(selector);
        if (!node) throw new Error(`Missing text sample: ${selector}`);
        return {
          selector,
          size: parseFloat(window.getComputedStyle(node).fontSize),
        };
      }),
    selectors,
  );
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  expect
    .soft(
      await control.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const target = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        return target === element || element.contains(target);
      }),
      "control must receive a pointer at its visible center",
    )
    .toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function noHorizontalScroll(root) {
  const geometry = await root.evaluate((element) => ({
    content: element.scrollWidth,
    column: element.clientWidth,
    page: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
  }));
  expect
    .soft(geometry.content, "content fits its column")
    .toBeLessThanOrEqual(geometry.column + 1);
  expect
    .soft(geometry.page, "page fits viewport")
    .toBeLessThanOrEqual(geometry.viewport + 1);
  return geometry;
}

for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    test(`mock wrong questions actual text 200 percent ${width} ${theme}`, async ({
      page,
    }, testInfo) => {
      await page.setViewportSize({ width, height: 1000 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const calls = await setup(page, theme);
      const root = page.locator(".wrong-questions-page");
      const pageSelectors = [
        ".question-content h3",
        ".question-content p",
        ".answer-box .label",
        ".answer-box .value",
        ".explanation-content",
        ".filter-tabs button",
        ".question-status",
        ".tool-button",
        ".btn-mastery",
      ];
      const dialogSelectors = [
        ".el-dialog__title",
        ".el-form-item__label",
        ".el-input__inner",
        ".el-textarea__inner",
        ".el-input__count",
        ".el-button",
      ];
      const baseline = await measure(root, pageSelectors);
      const open = page.getByRole("button", { name: /手动添加/ }).first();
      await open.click();
      const dialog = page.getByRole("dialog");
      await expect(dialog).toBeVisible();
      const dialogBaseline = await measure(dialog, dialogSelectors);
      await page.keyboard.press("Escape");
      await expect(dialog).not.toBeVisible();
      const rootSize = await page.evaluate(() => {
        const before = parseFloat(
          window.getComputedStyle(document.documentElement).fontSize,
        );
        document.documentElement.style.fontSize = `${before * 2}px`;
        return {
          before,
          after: parseFloat(
            window.getComputedStyle(document.documentElement).fontSize,
          ),
        };
      });
      const enlarged = await measure(root, pageSelectors);
      for (const [index, sample] of enlarged.entries())
        expect
          .soft(sample.size, `page ${sample.selector} doubles`)
          .toBeCloseTo(baseline[index].size * 2, 1);
      const pageGeometry = await noHorizontalScroll(root);
      for (const filter of await page.locator(".filter-tabs button").all())
        await reachable(filter);
      await reachable(page.locator(".btn-mastery"));
      await page.screenshot({
        path: testInfo.outputPath("wrong-text-200-page.png"),
        fullPage: true,
        animations: "disabled",
      });
      await reachable(open);
      await page.keyboard.press("Enter");
      await expect(dialog).toBeVisible();
      const dialogEnlarged = await measure(dialog, dialogSelectors);
      for (const [index, sample] of dialogEnlarged.entries())
        expect
          .soft(sample.size, `dialog ${sample.selector} doubles`)
          .toBeCloseTo(dialogBaseline[index].size * 2, 1);
      const dialogGeometry = await noHorizontalScroll(
        dialog.locator(".el-dialog"),
      );
      const textarea = dialog.locator("textarea").first();
      await reachable(textarea);
      await textarea.fill(
        "合成未保存草稿 Synthetic unsaved draft " + "longDraft".repeat(12),
      );
      const draft = await textarea.inputValue();
      expect(
        await textarea.evaluate((element) => {
          const count = element.parentElement.querySelector(".el-input__count");
          return (
            count.getBoundingClientRect().top >=
            element.getBoundingClientRect().bottom
          );
        }),
        "the enlarged counter must not cover draft text",
      ).toBe(true);
      const cancel = dialog.getByRole("button", { name: "取消", exact: true });
      await reachable(cancel);
      await page.keyboard.press("Tab");
      expect(
        await dialog.evaluate((element) =>
          element.contains(document.activeElement),
        ),
      ).toBe(true);
      await page.screenshot({
        path: testInfo.outputPath("wrong-text-200-draft.png"),
        fullPage: false,
        animations: "disabled",
      });
      await cancel.click();
      await expect(dialog).not.toBeVisible();
      await open.click();
      await expect(dialog.locator("textarea").first()).toHaveValue(draft);
      await page.keyboard.press("Escape");
      await expect(dialog).not.toBeVisible();
      await reachable(page.getByRole("button", { name: /开始复习/ }));
      await page.keyboard.press("Enter");
      const review = page.getByRole("dialog");
      await expect(review).toBeVisible();
      await noHorizontalScroll(review);
      const reveal = review.getByRole("button", { name: /显示答案|查看答案/ });
      await reachable(reveal);
      await page.keyboard.press("Enter");
      await reachable(review.getByRole("button", { name: /掌握了|已掌握/ }));
      await page.keyboard.press("Escape");
      await expect(review).toHaveCount(0);
      writeFileSync(
        testInfo.outputPath("wrong-text-200-measurements.json"),
        JSON.stringify(
          {
            rootSize,
            baseline,
            enlarged,
            dialogBaseline,
            dialogEnlarged,
            pageGeometry,
            dialogGeometry,
          },
          null,
          2,
        ),
      );
      expect(calls.every(({ method }) => method === "GET")).toBe(true);
    });
  }
}
