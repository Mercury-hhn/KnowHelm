import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
for (const width of [390, 1440]) {
  test(`generated questions save as an unpublished draft at ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 1000 });
    await page.emulateMedia({ reducedMotion: "reduce" });
    await seedSession(page, {
      id: 2,
      role: "TEACHER",
      username: "draft_teacher",
    });
    await page.addInitScript(
      (theme) => localStorage.setItem("app-theme", theme),
      width === 1440 ? "dark" : "light",
    );
    let saves = 0;
    let mockResult = width === 390;
    let savedQuestions = [];
    const quiz = {
      id: 44,
      courseId: 10,
      sectionId: 77,
      title: "检索练习",
      status: "DRAFT",
      durationMinutes: 30,
    };
    const publish = [];
    await page.route("**/api/**", async (route) => {
      const request = route.request();
      const path = new URL(request.url()).pathname;
      if (path === "/api/auth/profile")
        return fulfillApi(route, {
          id: 2,
          role: "TEACHER",
          username: "draft_teacher",
        });
      if (path === "/api/courses/teaching")
        return fulfillApi(route, [{ id: 10, title: "信息检索" }]);
      if (path === "/api/sections")
        return fulfillApi(route, {
          records: [{ id: 77, courseId: 10, title: "向量检索" }],
        });
      if (path === "/api/ai/quiz/generate")
        return fulfillApi(route, {
          generated: 3,
          mock: mockResult,
          requested: 3,
          durationMs: 80,
          questions: [
            {
              type: "choice",
              stem: "哪项是检索方法？",
              options: ["排序", "向量检索"],
              answer: 1,
            },
            {
              type: "truefalse",
              stem: "检索结果总是可信。",
              options: ["正确", "错误"],
              answer: false,
            },
            { type: "blank", stem: "检索需要检查______。", answer: "来源" },
          ],
        });
      if (path === "/api/ai/quiz/validate") {
        const body = request.postDataJSON();
        expect(body.stem).toBe("哪项是检索方法？");
        expect(body).not.toHaveProperty("text");
        expect(body.answer).toBe("1");
        return fulfillApi(route, { valid: true, message: "答案与材料一致" });
      }
      if (path === "/api/quizzes/drafts") {
        saves++;
        const body = request.postDataJSON();
        expect(body.quiz).toEqual({
          courseId: 10,
          title: "检索练习",
          durationMinutes: 30,
          sectionId: 77,
        });
        expect(
          body.questions.map(({ type, answer }) => ({ type, answer })),
        ).toEqual([
          { type: "SINGLE", answer: '"B"' },
          { type: "SINGLE", answer: '"B"' },
          { type: "SHORT", answer: '"来源"' },
        ]);
        if (saves === 1)
          return route.fulfill({
            contentType: "application/json",
            body: JSON.stringify({
              code: 400,
              msg: "暂时无法保存草稿",
              data: null,
            }),
          });
        savedQuestions = body.questions;
        return fulfillApi(route, quiz);
      }
      if (path.endsWith("/publish")) publish.push(path);
      if (path === "/api/quizzes/44")
        return fulfillApi(route, {
          quiz,
          questions: savedQuestions.map((q, i) => ({
            ...q,
            id: i + 1,
            options: q.options ? JSON.stringify(q.options) : null,
          })),
        });
      return fulfillApi(route, {});
    });
    await page.goto("/teach/questions");
    await page.locator(".section-select").click();
    await page.getByRole("option", { name: "向量检索", exact: true }).click();
    await page.getByRole("button", { name: "生成题目", exact: true }).click();
    await expect(page.locator(".question-item")).toHaveCount(3);
    if (mockResult) {
      await expect(
        page
          .locator(".draft-handoff")
          .getByRole("button", { name: "保存为测验草稿", exact: true }),
      ).toBeDisabled();
      await expect(page.locator(".draft-handoff")).toContainText("仅供预览");
      mockResult = false;
      await page.getByRole("button", { name: "生成题目", exact: true }).click();
      await page
        .getByRole("dialog")
        .getByRole("button", { name: "确认", exact: true })
        .click();
      await expect(
        page
          .locator(".draft-handoff")
          .getByRole("button", { name: "保存为测验草稿", exact: true }),
      ).toBeEnabled();
    }
    await page.locator(".question-actions").first().getByRole("button").click();
    await expect(page.locator(".question-trust__note").first()).toHaveText(
      "答案与材料一致",
    );
    const handoff = page.locator(".draft-handoff");
    await handoff.getByPlaceholder("输入测验标题").fill("检索练习");
    await handoff
      .getByRole("button", { name: "保存为测验草稿", exact: true })
      .click();
    await expect(handoff.getByRole("alert")).toContainText("暂时无法保存草稿");
    await expect(page.locator(".question-item")).toHaveCount(3);
    await expect(handoff.getByPlaceholder("输入测验标题")).toHaveValue(
      "检索练习",
    );
    await handoff.scrollIntoViewIfNeeded();
    await expect(page.locator(".el-message")).toHaveCount(0);
    await handoff.evaluate((element) =>
      element.scrollIntoView({ block: "start" }),
    );
    const bounds = await handoff.boundingBox();
    const labelContrast = await handoff.evaluate((element) => {
      const label = element.querySelector(".el-form-item__label");
      const foreground = window
        .getComputedStyle(label)
        .color.match(/[\d.]+/g)
        .map(Number);
      const background = window
        .getComputedStyle(element)
        .backgroundColor.match(/[\d.]+/g)
        .map(Number);
      const alpha = foreground[3] ?? 1;
      const blend = foreground
        .slice(0, 3)
        .map((channel, i) => channel * alpha + background[i] * (1 - alpha));
      const luminance = (rgb) =>
        rgb
          .slice(0, 3)
          .map((channel) => {
            const value = channel / 255;
            return value <= 0.04045
              ? value / 12.92
              : ((value + 0.055) / 1.055) ** 2.4;
          })
          .reduce(
            (sum, value, i) => sum + value * [0.2126, 0.7152, 0.0722][i],
            0,
          );
      const fg = luminance(blend);
      const bg = luminance(background);
      return (Math.max(fg, bg) + 0.05) / (Math.min(fg, bg) + 0.05);
    });
    expect(labelContrast).toBeGreaterThanOrEqual(4.5);
    expect(bounds.x).toBeGreaterThanOrEqual(0);
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(width);
    await page.screenshot({
      path: testInfo.outputPath(`draft-${width}.png`),
      animations: "disabled",
    });
    await handoff
      .getByRole("button", { name: "保存为测验草稿", exact: true })
      .click();
    await expect(handoff.getByRole("status")).toContainText("尚未发布");
    await expect(
      handoff.getByRole("button", { name: "保存为测验草稿", exact: true }),
    ).toHaveCount(0);
    await handoff
      .getByRole("button", { name: "检查题目并发布", exact: true })
      .click();
    await expect(page).toHaveURL(/\/teach\/quiz\/44$/);
    await expect(
      page.getByRole("heading", { name: "检索练习", exact: true }),
    ).toBeVisible();
    expect(saves).toBe(2);
    expect(publish).toEqual([]);
  });
}
