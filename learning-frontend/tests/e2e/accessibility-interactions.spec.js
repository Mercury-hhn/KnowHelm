import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const mockWrongQuestionApis = async (page) => {
  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) return route.continue();

    if (
      pathname === "/api/learn/wrong-questions/review" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, [
        {
          id: 11,
          courseId: 3,
          questionContent: "什么是事务隔离级别？",
          userAnswer: "用于控制并发。",
          correctAnswer: "用于定义并发事务之间可见性的边界。",
          mastered: false,
        },
        {
          id: 12,
          courseId: 3,
          questionContent: "什么是可重复读？",
          correctAnswer: "同一事务内重复读取结果保持一致。",
          mastered: false,
        },
      ]);
    }
    if (pathname === "/api/learn/wrong-questions/stats") {
      return fulfillApi(route, {
        total: 2,
        mastered: 0,
        unmastered: 2,
        masteryRate: 0,
      });
    }
    if (pathname === "/api/learn/wrong-questions") {
      return fulfillApi(route, [
        {
          id: 11,
          courseId: 3,
          questionContent: "什么是事务隔离级别？",
          mastered: false,
        },
      ]);
    }
    if (pathname === "/api/enrollments") {
      return fulfillApi(route, [{ id: 3, title: "数据库系统" }]);
    }
    if (pathname === "/api/notifications/unread-count") {
      return fulfillApi(route, { count: 0 });
    }
    return fulfillApi(route, {});
  });
};

test("错题复习对话框锁定焦点、支持 Escape 并恢复触发器", async ({ page }) => {
  await seedSession(page, {
    id: 2,
    username: "student_a11y",
    nickname: "键盘学生",
    role: "STUDENT",
  });
  await mockWrongQuestionApis(page);
  await page.goto("/wrong-questions");

  const opener = page.getByRole("button", { name: /开始复习/ });
  await expect(opener).toBeVisible();
  await opener.click();

  const dialog = page.getByRole("dialog", { name: "复习模式" });
  const close = dialog.getByRole("button", { name: "关闭复习模式" });
  const reveal = dialog.getByRole("button", { name: "显示答案" });
  await expect(dialog).toBeVisible();
  await expect(close).toBeFocused();

  await page.keyboard.press("Shift+Tab");
  await expect(reveal).toBeFocused();
  await page.keyboard.press("Tab");
  await expect(close).toBeFocused();

  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();
  await expect(opener).toBeFocused();
});
