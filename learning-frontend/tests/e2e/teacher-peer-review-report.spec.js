import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

const assignments = [
  {
    id: 1,
    title: "互评闭环作业",
    courseTitle: "数据结构",
    deadline: "2026-03-20T12:00:00",
    description: "互评报告验证。",
  },
  {
    id: 2,
    title: "第二份作业",
    courseTitle: "数据结构",
    deadline: "2026-03-22T12:00:00",
    description: "切换隔离验证。",
  },
];

const submissions = [
  {
    id: 11,
    userId: 1001,
    createdAt: "2026-03-11T09:00:00",
    score: null,
    content: "学生提交的答案文本。",
  },
  {
    id: 12,
    userId: 1002,
    createdAt: "2026-03-11T09:10:00",
    score: 87,
    content: "第二份答案。",
  },
];

const reportRows = [
  {
    submissionId: 11,
    avgScore: 88.5,
    reviewCount: 2,
    comments: [
      "论证路径清楚，建议补充边界条件分析。",
      "代码思路完整，但复杂度说明可以更具体一些。",
    ],
  },
  {
    submissionId: 12,
    avgScore: 91,
    reviewCount: 1,
    comments: [
      "这是一段很长的互评意见，用来确认移动端和窄屏下不会撑破卡片，也不会覆盖按钮或下方内容。评语需要保持完整可读，允许换行和内部滚动。",
    ],
  },
];

const installBaseRoutes = async (page, options = {}) => {
  let currentReport = options.report ?? reportRows;
  let task = options.task ?? null;
  const reportRequests = [];

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) return route.continue();

    if (pathname === "/api/auth/profile") {
      return fulfillApi(route, {
        id: 7,
        username: "teacher-peer-review",
        nickname: "互评教师",
        role: "TEACHER",
      });
    }

    if (
      pathname === "/api/assignments/teaching" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, assignments);
    }

    if (pathname.endsWith("/submissions") && request.method() === "GET") {
      return fulfillApi(route, submissions);
    }

    if (pathname.endsWith("/audits") && request.method() === "GET") {
      return fulfillApi(route, { records: [], total: 0, page: 1, size: 20 });
    }

    if (pathname.endsWith("/peer-review/task") && request.method() === "GET")
      return fulfillApi(route, task);

    if (
      pathname === "/api/assignments/1/peer-review/setup" &&
      request.method() === "POST"
    ) {
      currentReport = options.setupUnknown
        ? []
        : [
            {
              submissionId: 11,
              avgScore: 92,
              reviewCount: 2,
              comments: ["互评任务创建后返回的最新报告。"],
            },
          ];
      task = {
        id: 31,
        assignmentId: 1,
        peerCount: 2,
        maxScore: 100,
        rubric: null,
        status: "OPEN",
        assignmentCount: 2,
      };
      if (options.setupUnknown) return fulfillApi(route, null, 502);
      return fulfillApi(route, task);
    }

    if (
      pathname.endsWith("/peer-review/report") &&
      request.method() === "GET"
    ) {
      reportRequests.push(pathname);
      if (options.reportError) {
        return fulfillApi(route, { message: "failed" }, 500);
      }
      return fulfillApi(route, currentReport);
    }

    return fulfillApi(route, {});
  });

  return reportRequests;
};

test.beforeEach(async ({ page }) => {
  await seedSession(page, {
    id: 7,
    username: "teacher-peer-review",
    nickname: "互评教师",
    role: "TEACHER",
  });
});

test("教师可以查看真实互评报告并在发起互评后刷新报告", async ({
  page,
}, testInfo) => {
  const reportRequests = await installBaseRoutes(page);

  for (const width of [390, 768, 1440]) {
    await page.setViewportSize({ width, height: 920 });
    await page.goto("/teach/assignments/1");
    await expect(
      page.getByRole("heading", { name: "互评闭环作业" }),
    ).toBeVisible();
    await expect(page.getByText("提交 #11")).toBeVisible();
    await expect(page.getByText("88.5")).toBeVisible();
    await expect(page.getByText("2 条互评")).toBeVisible();
    await expect(page.getByText("论证路径清楚")).toBeVisible();

    const panelBox = await page
      .locator(".peer-review-report-panel")
      .boundingBox();
    expect(panelBox.x).toBeGreaterThanOrEqual(0);
    expect(panelBox.x + panelBox.width).toBeLessThanOrEqual(width + 1);
    await page.screenshot({
      path: testInfo.outputPath(`peer-review-report-${width}.png`),
      animations: "disabled",
      fullPage: true,
    });
  }

  await page.getByRole("button", { name: "发起互评" }).click();
  await page.getByRole("button", { name: /确定|确认|Confirm/ }).click();
  await expect(page.getByText("互评任务创建后返回的最新报告。")).toBeVisible();
  expect(reportRequests.filter((url) => url.includes("/1/"))).toHaveLength(4);
});

test("互评报告提供空状态和错误重试状态", async ({ page }) => {
  await installBaseRoutes(page, { report: [] });
  await page.goto("/teach/assignments/1");
  await expect(page.getByTestId("peer-review-report-empty")).toBeVisible();
  await expect(page.getByText("暂无互评报告")).toBeVisible();

  await page.unroute("**/*");
  await installBaseRoutes(page, { reportError: true });
  await page.getByRole("button", { name: "刷新" }).first().click();
  await expect(page.getByText("互评报告加载失败")).toBeVisible();
  await expect(page.getByRole("button", { name: "重试" })).toBeVisible();
});

test("切换作业时旧互评报告请求不会覆盖当前作业", async ({ page }) => {
  let releaseFirstReport;

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) return route.continue();

    if (pathname === "/api/auth/profile") {
      return fulfillApi(route, {
        id: 7,
        username: "teacher-peer-review",
        nickname: "互评教师",
        role: "TEACHER",
      });
    }

    if (pathname === "/api/assignments/teaching") {
      return fulfillApi(route, assignments);
    }

    if (pathname.endsWith("/submissions")) {
      return fulfillApi(route, submissions);
    }

    if (pathname.endsWith("/audits")) {
      return fulfillApi(route, { records: [], total: 0, page: 1, size: 20 });
    }

    if (pathname === "/api/assignments/1/peer-review/report") {
      await new Promise((resolve) => {
        releaseFirstReport = async () => {
          await fulfillApi(route, [
            {
              submissionId: 11,
              avgScore: 60,
              reviewCount: 1,
              comments: ["旧作业报告不应出现"],
            },
          ]);
          resolve();
        };
      });
      return;
    }

    if (pathname === "/api/assignments/2/peer-review/report") {
      return fulfillApi(route, [
        {
          submissionId: 21,
          avgScore: 95,
          reviewCount: 2,
          comments: ["当前作业报告"],
        },
      ]);
    }

    return fulfillApi(route, {});
  });

  await page.goto("/teach/assignments/1");
  await page.goto("/teach/assignments/2");
  await expect(page.getByText("当前作业报告")).toBeVisible();
  await releaseFirstReport();
  await expect(page.getByText("旧作业报告不应出现")).toHaveCount(0);
  await expect(page.getByText("当前作业报告")).toBeVisible();
});

test("同组件切作业后旧确认不发起互评，迟到AI结果不打开新作业弹窗", async ({
  page,
}) => {
  await installBaseRoutes(page);
  let setups = 0;
  await page.route("**/peer-review/setup", async (route) => {
    setups++;
    return fulfillApi(route, {});
  });
  await page.goto("/teach/assignments/1");
  await page.getByRole("button", { name: "发起互评", exact: true }).click();
  const confirm = page
    .locator(".el-message-box")
    .getByRole("button", { name: "确认", exact: true });
  await expect(confirm).toBeVisible();
  await page.evaluate(() => {
    window.history.pushState({}, "", "/teach/assignments/2");
    window.dispatchEvent(
      new window.PopStateEvent("popstate", { state: window.history.state }),
    );
  });
  await expect(
    page.getByRole("heading", { name: assignments[1].title }),
  ).toBeVisible();
  await confirm.click();
  await expect(confirm).toHaveCount(0);
  expect(setups).toBe(0);

  let releaseAi;
  await page.route("**/api/ai/grade", async (route) => {
    await new Promise((resolve) => {
      releaseAi = async () => {
        await fulfillApi(route, { score: 95, comment: "旧作业AI反馈" });
        resolve();
      };
    });
  });
  await page.locator(".row-action--ai").first().click();
  await expect.poll(() => Boolean(releaseAi)).toBe(true);
  await page.evaluate(() => {
    window.history.pushState({}, "", "/teach/assignments/1");
    window.dispatchEvent(
      new window.PopStateEvent("popstate", { state: window.history.state }),
    );
  });
  await expect(
    page.getByRole("heading", { name: assignments[0].title }),
  ).toBeVisible();
  await releaseAi();
  await expect(page.getByText("旧作业AI反馈", { exact: true })).toHaveCount(0);
  await expect(page.locator(".el-dialog:visible")).toHaveCount(0);
});

test("unknown setup recovers through task GET even when report is empty, without another POST", async ({
  page,
}) => {
  let writes = 0;
  await installBaseRoutes(page, { report: [], setupUnknown: true });
  page.on("request", (request) => {
    if (
      new URL(request.url()).pathname.endsWith("/peer-review/setup") &&
      request.method() === "POST"
    )
      writes++;
  });
  await page.goto("/teach/assignments/1");
  await page.getByRole("button", { name: "发起互评", exact: true }).click();
  await page.locator(".el-message-box__btns button").last().click();
  await expect(
    page.locator("[role=status]").filter({ hasText: "已回读到本作业配置匹配" }),
  ).toBeVisible();
  await expect(
    page.getByRole("button", { name: "发起互评", exact: true }),
  ).toBeDisabled();
  await page.reload();
  await expect(
    page.getByRole("button", { name: "发起互评", exact: true }),
  ).toBeDisabled();
  expect(writes).toBe(1);
});
