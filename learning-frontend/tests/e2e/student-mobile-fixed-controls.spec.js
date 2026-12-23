import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
test.use({ serviceWorkers: "block" });

const peerTasks = Array.from({ length: 12 }, (_, index) => ({
  taskId: index + 1,
  submissionId: 100 + index,
  assignmentTitle: `移动端互评任务 ${index + 1}`,
  submittedAt: "2026-08-18T10:00:00",
  deadline: "2026-08-30T18:00:00",
  maxScore: 100,
  submitted: false,
  status: "PENDING",
}));

const shellCourses = [
  {
    id: 1,
    title: "Java 企业级开发",
    description: "从 Spring Boot、认证授权到接口设计，完成一套完整教学项目。",
    category: "通用课程",
    status: "ACTIVE",
    teacherName: "未知教师",
    enrollCount: 4,
    progress: 0,
    sections: [
      {
        id: 11,
        title: "第1章 Spring Boot 项目骨架",
        resources: [
          { id: 101, title: "springboot-project-intro.mp4", type: "VIDEO" },
          {
            id: 102,
            title: "springboot-project-outline.pdf",
            type: "DOCUMENT",
          },
        ],
      },
      {
        id: 12,
        title: "第2章 鉴权与会话管理",
        resources: [
          { id: 103, title: "auth-session.mp4", type: "VIDEO" },
          { id: 104, title: "auth-session.pdf", type: "DOCUMENT" },
        ],
      },
    ],
  },
  {
    id: 2,
    title: "数据库系统原理",
    description: "讲解关系模型、事务、索引与查询优化。",
    category: "数据库",
    status: "ACTIVE",
    teacherName: "授课教师信息待同步",
    enrollCount: 8,
    progress: 0,
  },
];

const shellAssignments = [
  {
    id: 21,
    courseId: 1,
    courseName: "Java 企业级开发",
    title: "Spring Security 接口设计",
    deadline: "2026-08-23T21:45:00",
    submitted: false,
    graded: false,
  },
];

const mockStudentShellApis = async (page) => {
  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;

    if (!pathname.startsWith("/api/") && !pathname.startsWith("/courses")) {
      return route.continue();
    }

    if (pathname === "/courses" && request.resourceType() === "document") {
      return route.continue();
    }

    if (pathname === "/api/notifications/unread-count") {
      return fulfillApi(route, { count: 0 });
    }

    if (pathname === "/api/stats/student/dashboard") {
      return fulfillApi(route, {
        studyHours: [0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5],
        coursesCount: shellCourses.length,
        pendingAssignments: shellAssignments.length,
      });
    }

    if (pathname === "/api/enrollments") {
      return fulfillApi(route, shellCourses);
    }

    if (pathname === "/api/assignments/learning") {
      return fulfillApi(route, shellAssignments);
    }

    if (pathname === "/api/calendar/events") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/stats/heatmap") {
      return fulfillApi(route, {
        data: [
          { date: "2026-08-09", count: 42 },
          { date: "2026-08-10", count: 42 },
          { date: "2026-08-11", count: 42 },
          { date: "2026-08-12", count: 42 },
          { date: "2026-08-13", count: 42 },
          { date: "2026-08-14", count: 42 },
          { date: "2026-08-15", count: 42 },
        ],
      });
    }

    if (pathname === "/api/podcasts" || pathname === "/api/podcast/list") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/classes/learning") {
      return fulfillApi(route, [
        { id: 31, name: "AI 导论 2026 春季班", memberCount: 0 },
      ]);
    }

    if (pathname === "/api/recommend/home") {
      return fulfillApi(route, {
        personalized: shellCourses,
        trending: [],
      });
    }

    if (pathname === "/courses/1" || pathname === "/api/courses/1") {
      return fulfillApi(route, shellCourses[0]);
    }

    if (
      pathname === "/courses/1/sections" ||
      pathname === "/api/courses/1/sections"
    ) {
      return fulfillApi(route, shellCourses[0].sections);
    }

    if (
      pathname === "/enroll/1/status" ||
      pathname === "/api/enroll/1/status"
    ) {
      return fulfillApi(route, { enrolled: true });
    }

    if (pathname === "/api/stats/course/1") {
      return fulfillApi(route, { enrollCount: 4, finishRate: 0 });
    }

    if (pathname === "/notices" || pathname === "/api/notices") {
      return fulfillApi(route, [
        {
          id: 41,
          title: "系统联调窗口通知",
          content: "课程资料整理提醒",
          createdAt: "2026-08-19T09:45:00",
        },
      ]);
    }

    if (pathname === "/assignments/learning") {
      return fulfillApi(route, shellAssignments);
    }

    if (pathname === "/courses/1/comments") {
      return fulfillApi(route, { items: [], total: 0, page: 1 });
    }

    if (pathname === "/courses/1/rating") {
      return fulfillApi(route, { average: 5, count: 1, mine: 5 });
    }

    if (pathname === "/learning-paths/course/1") {
      return fulfillApi(route, null);
    }

    if (pathname.startsWith("/api/")) {
      return fulfillApi(route, {});
    }

    return route.continue();
  });
};

// P2's approved mobile shell uses a drawer; controls must remain hit-testable
// after it closes, with no obsolete bottom navigation reserving the viewport.
const assertMobileShellControlsReachable = async (page) => {
  const trigger = page.getByRole("button", { name: "打开导航菜单" });
  await expect(trigger).toBeVisible();
  await expect(page.locator(".mobile-bottom-nav")).toHaveCount(0);
  await trigger.click();
  await expect(page.locator(".ant-drawer-content")).toBeVisible();
  await expect(page.locator(".role-shell__body")).toHaveAttribute("inert", "");
  await page.keyboard.press("Escape");
  await expect(page.locator(".ant-drawer-content")).toBeHidden();
  await expect(trigger).toBeFocused();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 2,
    ),
  ).toBe(true);
};

const assertCenterHitIsNotBlockedByShell = async (locator) => {
  await expect(locator).toBeVisible();
  await expect
    .poll(() =>
      locator.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const hit = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        const nav = hit?.closest?.(".ant-drawer-content, .role-shell__header");
        return {
          hitSelf: hit === element || element.contains(hit),
          blockedByShell: Boolean(nav),
          bottom: rect.bottom,
          viewportHeight: window.innerHeight,
        };
      }),
    )
    .toMatchObject({ hitSelf: true, blockedByShell: false });
};

test("peer review back-to-top remains keyboard reachable after the mobile drawer closes", async ({
  page,
}) => {
  await seedSession(page, {
    id: 2,
    username: "student_mobile_fixed",
    nickname: "移动端学生",
    role: "STUDENT",
  });
  await page.route("**/*", async (route) => {
    const pathname = new URL(route.request().url()).pathname;
    if (pathname === "/api/peer-review/my-tasks") {
      return fulfillApi(route, peerTasks);
    }
    if (pathname === "/api/notifications/unread-count") {
      return fulfillApi(route, { count: 0 });
    }
    if (pathname.startsWith("/api/")) {
      return fulfillApi(route, {});
    }
    return route.continue();
  });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/peer-reviews");
  await page.addStyleTag({
    content: "html { font-size: 32px !important; }",
  });

  const firstTask = page.locator(".task-card--interactive").first();
  await expect(firstTask).toHaveAttribute("role", "link");
  await expect(firstTask).toHaveAttribute("tabindex", "0");
  await expect(firstTask.locator("button")).toHaveCount(0);

  await assertMobileShellControlsReachable(page);

  await page.evaluate(() => {
    document.documentElement.style.scrollBehavior = "auto";
    document.body.style.scrollBehavior = "auto";
    window.scrollTo(0, document.body.scrollHeight);
  });
  await expect
    .poll(() =>
      page.evaluate(
        () =>
          Math.abs(
            window.scrollY -
              (document.documentElement.scrollHeight - window.innerHeight),
          ) <= 2,
      ),
    )
    .toBe(true);
  const backtop = page.locator(".peer-review-backtop");
  await expect(backtop).toBeVisible();
  await expect(backtop).toHaveAttribute("role", "button");
  await expect(backtop).toHaveAttribute("tabindex", "0");
  await expect(backtop).toHaveAttribute("aria-label", "返回页面顶部");

  const backtopBox = await backtop.boundingBox();
  expect(backtopBox).not.toBeNull();
  await expect(backtop).toHaveCSS("position", "fixed");
  await expect(backtop).toHaveCSS("width", "44px");
  await expect(backtop).toHaveCSS("height", "44px");
  expect(backtopBox.y + backtopBox.height).toBeLessThanOrEqual(844 - 4);
  await expect
    .poll(() =>
      backtop.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const hit = document.elementFromPoint(
          rect.left + rect.width / 2,
          rect.top + rect.height / 2,
        );
        return hit === element || element.contains(hit);
      }),
    )
    .toBe(true);

  await backtop.focus();
  await page.keyboard.press("Space");
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBeLessThan(2);
});

test("student mobile drawer preserves Home and CourseDetail access at double text", async ({
  page,
}) => {
  await seedSession(page, {
    id: 2,
    username: "student_mobile_shell",
    nickname: "顾同学",
    role: "STUDENT",
  });
  await mockStudentShellApis(page);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addInitScript(() => {
    const style = document.createElement("style");
    style.textContent = "html { font-size: 32px !important; }";
    document.documentElement.appendChild(style);
  });

  await page.goto("/");
  await assertMobileShellControlsReachable(page);

  const retry = page.locator(".home-page [role=alert] button").last();
  await retry.scrollIntoViewIfNeeded();
  await assertCenterHitIsNotBlockedByShell(retry);

  await page.goto("/course/1");
  await expect(page.locator(".course-detail-page")).toBeVisible();
  await assertMobileShellControlsReachable(page);
});

test("calendar and podcasts terminal controls remain reachable after closing the mobile drawer", async ({
  page,
}) => {
  await seedSession(page, {
    id: 2,
    username: "student_terminal_controls",
    nickname: "顾同学",
    role: "STUDENT",
  });
  await mockStudentShellApis(page);

  const cases = [
    {
      route: "/calendar",
      viewport: { width: 768, height: 1024 },
      textScale: 1,
      terminal: ".day-cell:not([disabled])",
    },
    {
      route: "/calendar",
      viewport: { width: 390, height: 844 },
      textScale: 1,
      terminal: ".day-cell:not([disabled])",
    },
    {
      route: "/calendar",
      viewport: { width: 390, height: 844 },
      textScale: 2,
      terminal: ".day-cell:not([disabled])",
    },
    {
      route: "/podcasts",
      viewport: { width: 390, height: 844 },
      textScale: 1,
      terminal: ".empty-state__action",
    },
    {
      route: "/podcasts",
      viewport: { width: 390, height: 844 },
      textScale: 2,
      terminal: ".empty-state__action",
    },
  ];

  for (const entry of cases) {
    await page.setViewportSize(entry.viewport);
    await page.goto(entry.route);
    await page.addStyleTag({
      content: `html { font-size: ${16 * entry.textScale}px !important; }`,
    });

    await assertMobileShellControlsReachable(page);
    const terminal = page.locator(entry.terminal).last();
    await terminal.scrollIntoViewIfNeeded();
    await assertCenterHitIsNotBlockedByShell(terminal);
  }
});
