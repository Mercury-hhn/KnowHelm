import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const initialContent =
  "学习动态规划时先通过具体例题理解状态转移，再总结边界条件。";
const editedContent = `${initialContent}\n请保留逐步推导与复杂度分析，LongUnbrokenLearningPreferenceTextMustWrapWithoutOverflow。`;

for (const width of [390, 768, 1440]) {
  test(`记忆保存失败保留草稿，重试成功后关闭编辑 · ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 960 });
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.addInitScript(() => {
      if (!localStorage.getItem("app-theme"))
        localStorage.setItem("app-theme", "light");
    });
    await seedSession(page, { id: 2, role: "STUDENT", nickname: "学生甲" });
    await page.context().route("**/ws/**", (route) => route.abort());
    let updateCount = 0;
    let releaseUpdate;
    let memory = {
      id: 901,
      courseId: 501,
      scopeType: "course",
      status: "active",
      content: initialContent,
      useCount: 2,
      sourceSessionId: 801,
      createdAt: "2026-10-04T04:00:00Z",
    };
    await page.route("**/api/**", async (route) => {
      const request = route.request();
      const pathname = new URL(request.url()).pathname;
      if (pathname === "/api/enrollments") {
        return fulfillApi(route, [{ id: 501, title: "算法设计" }]);
      }
      if (pathname === "/api/ai/assistant/memories") {
        return fulfillApi(route, [memory]);
      }
      if (pathname === "/api/ai/assistant/sessions/801") {
        return fulfillApi(route, {
          id: 801,
          courseId: 501,
          title: "动态规划复习",
          messages: [
            {
              role: "user",
              content: "怎样确定动态规划的状态转移和边界条件？",
              timestamp: "2026-10-04T04:00:00Z",
            },
            {
              role: "assistant",
              content:
                "先定义状态含义，再从较小子问题推导转移关系，并单独检查初始状态。",
              timestamp: "2026-10-04T04:00:10Z",
            },
          ],
        });
      }
      if (pathname === "/api/ai/assistant/memories/901") {
        updateCount += 1;
        const body = request.postDataJSON();
        expect(body).toEqual({ content: editedContent });
        await new Promise((resolve) => {
          releaseUpdate = resolve;
        });
        if (updateCount === 1) {
          return route.fulfill({
            status: 503,
            contentType: "application/json",
            body: JSON.stringify({ code: 503, msg: "Temporary failure" }),
          });
        }
        memory = { ...memory, content: body.content };
        return fulfillApi(route, memory);
      }
      return fulfillApi(route, []);
    });
    await page.goto("/assistant");
    await expect(page.locator(".assistant-empty")).toBeVisible();
    await expect(page.locator(".assistant-workflow")).toHaveCount(0);
    await expect(page.locator(".assistant-insights")).toHaveCount(0);
    await page.getByRole("tab", { name: /记忆/ }).click();
    const panel = page.locator(".assistant-memory-panel");
    await expect(
      panel.getByText(initialContent, { exact: true }),
    ).toBeVisible();
    await panel.getByRole("button", { name: "编辑", exact: true }).click();
    const form = panel.locator(".assistant-memory-edit");
    const input = form.locator("textarea");
    await input.fill(editedContent);
    await form.getByRole("button", { name: "保存", exact: true }).click();
    await expect(form).toHaveAttribute("aria-busy", "true");
    await expect(input).toBeDisabled();
    await expect(
      form.getByRole("button", { name: "保存", exact: true }),
    ).toBeDisabled();
    await expect(panel.locator("select").first()).toBeDisabled();
    expect(updateCount).toBe(1);
    releaseUpdate();
    await expect(panel.getByRole("alert")).toContainText("记忆操作失败");
    await expect(input).toHaveValue(editedContent);
    await expect(input).toBeEnabled();
    await panel.scrollIntoViewIfNeeded();
    await expect(page.locator("#nprogress")).toHaveCount(0);
    await page.evaluate(() => window.scrollTo(0, 0));
    await expect(page.locator(".el-message, .ep-message")).toHaveCount(0);
    await page.screenshot({
      path: testInfo.outputPath(`memory-${width}-light-error.png`),
      fullPage: true,
    });
    await page
      .locator(".role-shell__actions")
      .getByRole("button", { name: "深色主题", exact: true })
      .click();
    await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
    expect(await page.evaluate(() => localStorage.getItem("app-theme"))).toBe(
      "dark",
    );
    await expect
      .poll(() =>
        page.evaluate(() => {
          const rgba = (value) => value.match(/[\d.]+/g).map(Number);
          const blend = (front, back) => {
            const alpha = front[3] ?? 1;
            return front
              .slice(0, 3)
              .map((value, i) => value * alpha + back[i] * (1 - alpha));
          };
          const luminance = (color) =>
            color.reduce((total, value, i) => {
              const channel = value / 255;
              return (
                total +
                [0.2126, 0.7152, 0.0722][i] *
                  (channel <= 0.04045
                    ? channel / 12.92
                    : ((channel + 0.055) / 1.055) ** 2.4)
              );
            }, 0);
          const selectors = [
            ".student-course-context__title",
            ".student-course-context__name",
            ".student-course-context__description",
            ".workflow-step__copy strong",
            ".workflow-step__copy p",
            ".assistant-insight-card strong",
            ".assistant-insight-card p",
            ".assistant-side-card__header h3",
            ".assistant-saved-assets h3",
            ".assistant-saved-assets__empty strong",
            ".assistant-saved-assets__empty span",
            ".assistant-memory-panel h3",
            ".assistant-memory-panel__header p",
            ".app-nav__link",
            ".assistant-memory-panel [role=alert]",
            ".assistant-memory-edit textarea",
            ".dropdown-label",
            ".brand-copy__title",
          ];
          return [...document.querySelectorAll(selectors.join(","))].flatMap(
            (node) => {
              const ancestors = [];
              for (let parent = node; parent; parent = parent.parentElement)
                ancestors.unshift(parent);
              const background = ancestors.reduce(
                (color, parent) =>
                  blend(
                    rgba(window.getComputedStyle(parent).backgroundColor),
                    color,
                  ),
                [255, 255, 255],
              );
              const foreground = blend(
                rgba(window.getComputedStyle(node).color),
                background,
              );
              const levels = [
                luminance(background),
                luminance(foreground),
              ].sort((a, b) => b - a);
              const ratio = (levels[0] + 0.05) / (levels[1] + 0.05);
              return ratio < 4.5 ? [{ className: node.className, ratio }] : [];
            },
          );
        }),
      )
      .toEqual([]);
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.screenshot({
      path: testInfo.outputPath(`memory-${width}-dark-error.png`),
      fullPage: true,
    });
    await panel.screenshot({
      path: testInfo.outputPath(`memory-${width}-dark-panel.png`),
    });
    await form.getByRole("button", { name: "保存", exact: true }).click();
    await expect.poll(() => updateCount).toBe(2);
    releaseUpdate();
    await expect(form).toHaveCount(0);
    await expect(panel.getByText(editedContent, { exact: true })).toBeVisible();
    await expect(panel.getByRole("alert")).toHaveCount(0);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    const overflowingText = await panel.evaluate((element) =>
      [...element.querySelectorAll("strong, button, select, textarea")]
        .filter((node) => node.scrollWidth > node.clientWidth + 1)
        .map((node) => node.tagName),
    );
    expect(overflowingText).toEqual([]);
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.screenshot({
      path: testInfo.outputPath(`memory-${width}-dark-saved.png`),
      fullPage: true,
    });
    await page.goto("/assistant?session=801");
    await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
    await page.locator(".assistant-meta-drawer__summary").click();
    await expect(page.locator(".assistant-workflow")).toBeVisible();
    await expect(page.locator(".workflow-step")).toHaveCount(5);
    await expect(page.locator(".assistant-insights")).toBeVisible();
    await expect(page.locator(".message-text").last()).toContainText(
      "先定义状态含义",
    );
    await page.reload();
    await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
    await expect(page.locator(".message-text").last()).toContainText(
      "先定义状态含义",
    );
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.evaluate(() => window.scrollTo(0, 0));
    await expect(page.locator("#nprogress")).toHaveCount(0);
    await page.screenshot({
      path: testInfo.outputPath(`memory-${width}-dark-conversation.png`),
      fullPage: true,
    });
  });
}
