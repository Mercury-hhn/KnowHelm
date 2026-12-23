import { test, expect } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const task = {
  taskId: 5,
  submissionId: 9,
  assignmentId: 10,
  assignmentTitle: "互评学习闭环",
  content: "请评价这一份真实接口合同的作业正文。",
  maxScore: 100,
  taskStatus: "OPEN",
  submitted: false,
  status: "PENDING",
};

test("作业中心提供可发现的互评入口，手机与桌面可打开任务", async ({
  page,
}, testInfo) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/peer-review/my-tasks") return fulfillApi(route, [task]);
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  for (const width of [390, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto("/assignments");
    const entry = page.getByRole("link", {
      name: "查看我的互评任务",
      exact: true,
    });
    await expect(entry).toBeVisible();
    await entry.scrollIntoViewIfNeeded();
    await expect(entry).toHaveAttribute("href", "/peer-reviews");
    await expect(page.locator("#nprogress")).toHaveCount(0);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBeTruthy();
    await page.screenshot({
      path: testInfo.outputPath(`assignment-peer-entry-${width}.png`),
      fullPage: true,
      animations: "disabled",
    });
    await entry.click();
    await expect(page).toHaveURL(/\/peer-reviews$/);
    await page
      .getByRole("link", { name: `开始互评：${task.assignmentTitle}` })
      .press("Enter");
    await expect(page).toHaveURL(/\/peer-reviews\/5\/submit\?submissionId=9$/);
    await expect(
      page.getByText(task.assignmentTitle, { exact: true }),
    ).toBeVisible();
  }
});

test("提交整数载荷后只读，在三个视口呈现完整正文", async ({
  page,
}, testInfo) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  let submitted = false;
  let writes = 0;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/peer-review/my-tasks")
      return fulfillApi(route, [
        {
          ...task,
          submitted,
          score: submitted ? 80 : null,
          comment: submitted ? "内容清晰，建议增加具体的实例说明。" : null,
        },
      ]);
    if (path === "/api/peer-review/5/submit") {
      const body = route.request().postDataJSON();
      expect(body.submissionId).toBe(9);
      expect(body.score).toBe(80);
      writes++;
      submitted = true;
      return fulfillApi(route, { id: 21, ...body });
    }
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  await page.goto("/peer-reviews/5/submit?submissionId=9");
  await expect(page.getByText(task.assignmentTitle)).toBeVisible();
  await page.locator("textarea").fill("内容清晰，建议增加具体的实例说明。");
  await page.getByRole("button", { name: "提交互评", exact: true }).click();
  await page.getByRole("button", { name: "确认", exact: true }).click();
  await expect(page.getByTestId("peer-review-submit-submitted")).toBeVisible();
  expect(writes).toBe(1);
  await expect(page.locator("textarea")).toBeDisabled();
  for (const width of [390, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.reload();
    await expect(page.locator("textarea")).toHaveValue(
      "内容清晰，建议增加具体的实例说明。",
    );
    await expect(page.locator("textarea")).toBeDisabled();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.screenshot({
      path: testInfo.outputPath(`student-peer-${width}.png`),
      fullPage: true,
      animations: "disabled",
    });
  }
});

test("加载失败可重试，关闭任务展示只读状态", async ({ page }) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  let fail = true;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/peer-review/my-tasks") {
      if (fail)
        return route.fulfill({
          status: 503,
          contentType: "application/json",
          body: '{"code":503,"msg":"unavailable"}',
        });
      return fulfillApi(route, [{ ...task, taskStatus: "CLOSED" }]);
    }
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  await page.goto("/peer-reviews/5/submit?submissionId=9");
  await expect(page.getByTestId("peer-review-submit-error")).toBeVisible();
  fail = false;
  await page.getByRole("button", { name: "重试", exact: true }).click();
  await expect(page.getByTestId("peer-review-submit-closed")).toBeVisible();
  await expect(page.locator("textarea")).toBeDisabled();
  await expect(
    page.getByRole("button", { name: "提交互评", exact: true }),
  ).toBeDisabled();
  await page.goto("/peer-reviews");
  await page.getByRole("tab", { name: "已提交或已关闭", exact: true }).click();
  const closedCard = page.locator(".task-card.completed");
  await expect(closedCard).toContainText(task.assignmentTitle);
  await expect(closedCard).toContainText("已关闭");
  await expect(closedCard).not.toContainText("已完成");
  await expect(closedCard).not.toHaveAttribute("role", "link");
});

test("旧任务的确认不会提交切换后的任务", async ({ page }) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  let writes = 0;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/peer-review/my-tasks")
      return fulfillApi(route, [
        task,
        { ...task, taskId: 6, submissionId: 11, assignmentTitle: "新互评任务" },
      ]);
    if (path.endsWith("/submit")) writes++;
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  await page.goto("/peer-reviews/5/submit?submissionId=9");
  await page.locator("textarea").fill("内容清晰，建议增加具体的实例说明。");
  await page.getByRole("button", { name: "提交互评", exact: true }).click();
  await expect(
    page.getByRole("button", { name: "确认", exact: true }),
  ).toBeVisible();
  await page.evaluate(() => {
    window.history.pushState({}, "", "/peer-reviews/6/submit?submissionId=11");
    window.dispatchEvent(
      new window.PopStateEvent("popstate", { state: window.history.state }),
    );
  });
  await expect(page.getByText("新互评任务", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "确认", exact: true }).click();
  await expect(
    page.getByRole("button", { name: "确认", exact: true }),
  ).toHaveCount(0);
  expect(writes).toBe(0);
  await expect(page.locator("textarea")).toHaveValue("");
});

test("提交期间任务关闭时回读为只读并保留评语", async ({ page }) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  let closed = false,
    writes = 0;
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/peer-review/my-tasks")
      return fulfillApi(route, [
        { ...task, taskStatus: closed ? "CLOSED" : "OPEN" },
      ]);
    if (path === "/api/peer-review/5/submit") {
      closed = true;
      writes++;
      return route.fulfill({
        status: 409,
        contentType: "application/json",
        body: '{"code":409,"msg":"closed"}',
      });
    }
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
  await page.goto("/peer-reviews/5/submit?submissionId=9");
  await page.locator("textarea").fill("保留这一份尚未成功提交的详细评语。");
  await page.getByRole("button", { name: "提交互评", exact: true }).click();
  await page.getByRole("button", { name: "确认", exact: true }).click();
  await expect(page.getByTestId("peer-review-submit-closed")).toBeVisible();
  await expect(page.locator("textarea")).toHaveValue(
    "保留这一份尚未成功提交的详细评语。",
  );
  await expect(page.locator("textarea")).toBeDisabled();
  expect(writes).toBe(1);
});
