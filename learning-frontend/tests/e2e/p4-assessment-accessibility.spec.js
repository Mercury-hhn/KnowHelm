import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
test.use({ serviceWorkers: "block" });
const profile = { id: 7, role: "TEACHER", username: "synthetic_assessment" };
const assignment = {
  id: 10,
  title: "合成作业",
  courseId: 1,
  courseTitle: "合成课程",
  submissionCount: 1,
  gradedCount: 0,
  ungradedCount: 1,
};
async function setup(page, theme) {
  await seedSession(page, profile);
  await page.addInitScript(
    (theme) => localStorage.setItem("app-theme", theme),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [{ id: 1, title: "合成课程" }]);
    if (path === "/api/assignments/teaching")
      return fulfillApi(route, [assignment]);
    if (path.endsWith("/submissions"))
      return fulfillApi(route, [
        {
          id: 11,
          userId: 2,
          content: "合成学生正文，供教师核对评分上下文。",
          score: null,
        },
      ]);
    if (path.endsWith("/audits")) return fulfillApi(route, { records: [] });
    if (path === "/api/quizzes/10")
      return fulfillApi(route, {
        quiz: {
          id: 10,
          title: "合成测验",
          status: "PUBLISHED",
          durationMinutes: 30,
        },
        questions: [{ id: 1, content: "合成简答题", type: "SHORT", score: 10 }],
      });
    if (path.endsWith("/results"))
      return fulfillApi(route, [
        {
          attemptId: 20,
          userId: 2,
          status: "PENDING_REVIEW",
          score: 0,
          answers: '{"1":"合成答案"}',
        },
      ]);
    return fulfillApi(route, []);
  });
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["assignments", "assignment", "quiz", "result"]) {
      test(`${target} keyboard text 200 percent ${width} ${theme}`, async ({
        page,
      }, testInfo) => {
        await page.setViewportSize({ width, height: 1000 });
        await setup(page, theme);
        await page.goto(
          {
            assignments: "/teach/assignments",
            assignment: "/teach/assignments/10",
            quiz: "/teach/quiz",
            result: "/teach/quiz/10",
          }[target],
        );
        const title = page.locator("main h1");
        await title.waitFor();
        const before = await title.evaluate((el) =>
          parseFloat(window.getComputedStyle(el).fontSize),
        );
        await page.evaluate(() => {
          document.documentElement.style.fontSize = "200%";
        });
        expect(
          await title.evaluate((el) =>
            parseFloat(window.getComputedStyle(el).fontSize),
          ),
        ).toBeGreaterThanOrEqual(before * 1.99);
        if (target === "quiz") {
          await page.locator(".filter-select").click();
          await page.getByRole("option", { name: "合成课程" }).click();
          await expect(page.locator(".state-tip--empty")).toBeVisible();
        }
        const button = page.locator("main button:enabled").first();
        await button.focus();
        await expect(button).toBeFocused();
        const contrast = await button.evaluate((el) => {
          const style = window.getComputedStyle(el);
          const luminance = (value) => {
            const rgb = value
              .match(/[\d.]+/g)
              .slice(0, 3)
              .map(Number)
              .map((v) => v / 255)
              .map((v) =>
                v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4,
              );
            return rgb[0] * 0.2126 + rgb[1] * 0.7152 + rgb[2] * 0.0722;
          };
          const fg = luminance(style.color),
            bg = luminance(style.backgroundColor);
          return (Math.max(fg, bg) + 0.05) / (Math.min(fg, bg) + 0.05);
        });
        expect(contrast).toBeGreaterThanOrEqual(4.5);
        if (target === "assignments") {
          await page.keyboard.press("Enter");
          await expect(page.getByRole("dialog")).toBeVisible();
          await page.keyboard.press("Escape");
          await expect(page.getByRole("dialog")).toHaveCount(0);
        } else if (target === "assignment") {
          await expect(
            page.getByText("合成学生正文，供教师核对评分上下文。").first(),
          ).toBeVisible();
        }
        expect(
          await page.evaluate(
            () => document.documentElement.scrollWidth <= window.innerWidth + 2,
          ),
        ).toBe(true);
        await page.screenshot({
          path: testInfo.outputPath(`${target}-${width}-${theme}.png`),
          fullPage: true,
        });
      });
    }
