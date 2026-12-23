import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

// API-mocked tests must not let the production service worker bypass page.route.
// PWA behavior remains covered separately by pwa-contract.spec.js.
test.use({ serviceWorkers: "block" });

const viewports = [
  { width: 390, height: 844 },
  { width: 768, height: 1024 },
  { width: 1440, height: 900 },
];

const expectNoHorizontalOverflow = async (page) => {
  const overflow = await page.evaluate(() => ({
    viewport: window.innerWidth,
    scrollWidth: Math.max(
      document.documentElement.scrollWidth,
      document.body?.scrollWidth || 0,
    ),
  }));
  expect(overflow.scrollWidth).toBeLessThanOrEqual(overflow.viewport + 3);
};

const expectHitTarget = async (locator) => {
  await expect(locator).toBeVisible();
  const box = await locator.boundingBox();
  expect(box).not.toBeNull();
  expect(box.width).toBeGreaterThanOrEqual(44);
  expect(box.height).toBeGreaterThanOrEqual(44);
};

const expectNoElementClipping = async (locator) => {
  await expect(locator).toBeVisible();
  const metrics = await locator.evaluate((node) => ({
    clientWidth: node.clientWidth,
    scrollWidth: node.scrollWidth,
    clientHeight: node.clientHeight,
    scrollHeight: node.scrollHeight,
  }));
  expect(metrics.scrollWidth).toBeLessThanOrEqual(metrics.clientWidth + 2);
  expect(metrics.scrollHeight).toBeLessThanOrEqual(metrics.clientHeight + 2);
};

const setupAdminMocks = async (page) => {
  const courses = [{ id: 1, title: "数据结构与算法" }];
  const adminCourses = [
    {
      id: 1,
      title:
        "数据结构与算法课程标题很长用于验证移动卡片在二百百分比字号下完整换行",
      teacherName: "王老师",
      enrollCount: 128,
      status: "ACTIVE",
    },
  ];
  const assignments = [
    {
      id: 51,
      title: "课程综合作业标题很长用于验证管理员移动卡片不会省略关键信息",
      courseId: 1,
      courseTitle: "数据结构与算法",
      className: "算法一班",
      deadline: "2026-08-22T20:00:00",
      submissionCount: 12,
      gradedCount: 8,
      ungradedCount: 4,
    },
  ];
  const sections = [{ id: 11, title: "线性表" }];
  const resources = [
    {
      id: 101,
      fileName: "资源文件名称特别长以验证窄屏换行和滚动边界.pdf",
      courseId: 1,
      courseTitle: "数据结构与算法",
      sectionId: 11,
      sectionTitle: "线性表",
      type: "PDF",
      size: 2048,
      updatedAt: "2026-08-16T10:00:00",
      url: "https://example.com/resource-very-long-name.pdf",
    },
  ];
  const logs = [
    {
      id: 1,
      activityType: "LOGIN",
      title: "管理员登录系统",
      summary: "管理员在桌面端完成登录。",
      activityTitle: "管理员登录系统",
      activitySummary: "管理员在桌面端完成登录。",
      className: "一班",
      courseTitle: "数据结构与算法",
      userName: "管理员甲",
      occurredAt: "2026-08-16T08:00:00",
    },
  ];
  const auditStats = {
    totalUsers: 128,
    totalCourses: 18,
    totalDocuments: 42,
    pendingPodcasts: 3,
  };
  const podcastRows = [
    {
      id: 91,
      title: "播客审核样例",
      userName: "教师甲",
      courseId: 1,
      sectionId: 11,
      status: "pending",
      durationSeconds: 245,
      createdAt: "2026-08-16T09:30:00",
      reviewComment: "请补充摘要。",
    },
  ];
  const documentRows = [
    {
      id: 701,
      fileName: "文档审核样例.pdf",
      userName: "学生乙",
      courseId: 1,
      classId: 3,
      visibility: "course",
      chunkCount: 12,
      status: "READY",
      uploadTime: "2026-08-16T11:30:00",
    },
  ];
  const notices = [
    {
      id: 301,
      title: "公告标题特别长用于验证公告行操作区换行",
      priority: "HIGH",
      creatorName: "管理员甲",
      createdAt: "2026-08-16T12:00:00",
      content: "公告内容",
    },
  ];
  const graphNodes = [
    { id: "n1", name: "链表", type: "概念" },
    { id: "n2", name: "栈", type: "概念" },
  ];
  const graphLinks = [{ source: "链表", target: "栈", label: "关联" }];

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (
      !pathname.startsWith("/api/") &&
      pathname !== "/sections" &&
      pathname !== "/resources"
    ) {
      return route.continue();
    }

    if (pathname === "/api/admin/logs" && request.method() === "GET") {
      return fulfillApi(route, { records: logs, total: logs.length });
    }

    if (pathname === "/api/admin/audit/stats" && request.method() === "GET") {
      return fulfillApi(route, auditStats);
    }

    if (
      pathname === "/api/admin/audit/activities" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, { records: logs, total: logs.length });
    }

    if (
      pathname === "/api/admin/audit/podcasts" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, podcastRows);
    }

    if (pathname === "/api/podcast/admin/list" && request.method() === "GET") {
      return fulfillApi(route, podcastRows);
    }

    if (
      pathname === "/api/admin/audit/documents" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, documentRows);
    }

    if (pathname === "/api/admin/notices" && request.method() === "GET") {
      return fulfillApi(route, { records: notices, total: notices.length });
    }

    if (pathname === "/api/courses" && request.method() === "GET") {
      return fulfillApi(route, { records: courses, total: courses.length });
    }

    if (pathname === "/api/admin/courses" && request.method() === "GET") {
      return fulfillApi(route, {
        records: adminCourses,
        total: adminCourses.length,
      });
    }

    if (
      pathname === "/api/assignments/teaching" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, assignments);
    }

    if (pathname === "/api/classes/teaching" && request.method() === "GET") {
      return fulfillApi(route, { records: [{ id: 3, name: "算法一班" }] });
    }

    if (pathname === "/api/courses/1/sections" && request.method() === "GET") {
      return fulfillApi(route, sections);
    }

    if (pathname === "/sections" && request.method() === "GET") {
      return fulfillApi(route, sections);
    }

    if (pathname === "/api/resources" && request.method() === "GET") {
      return fulfillApi(route, { records: resources, total: resources.length });
    }

    if (pathname === "/resources" && request.method() === "GET") {
      return fulfillApi(route, resources);
    }

    if (
      pathname === "/api/knowledge-graph/data" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, {
        nodes: graphNodes,
        links: graphLinks,
        mock: false,
      });
    }

    if (
      pathname === "/api/knowledge-graph/search" &&
      request.method() === "GET"
    ) {
      return fulfillApi(route, [{ id: "s1", name: "链表", type: "概念" }]);
    }

    return fulfillApi(route, {});
  });
};

const verifyAcrossViewports = async (
  page,
  route,
  rootSelector,
  targetSelectors,
) => {
  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    await page.goto(route);
    await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
    await expect(page.locator(rootSelector)).toBeVisible();
    await expectNoHorizontalOverflow(page);
    for (const selector of targetSelectors) {
      await expectHitTarget(page.locator(selector).first());
    }
  }
};

test("admin logs stays bounded at mobile, tablet, and desktop text scales", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    await page.goto("/admin/logs");
    await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
    await expect(page.locator(".filters-card")).toBeVisible();
    await expectNoHorizontalOverflow(page);

    if (viewport.width <= 768) {
      await expect(page.locator(".filter-field--desktop-range")).toBeHidden();
      await expect(page.locator(".mobile-date-range")).toBeVisible();
      await expect(page.locator(".admin-logs-table")).toBeHidden();
      await expect(page.locator(".mobile-log-list")).toBeVisible();
      await expectNoElementClipping(page.locator(".mobile-log-card").first());
      await expectHitTarget(page.locator(".admin-log-date-single").first());
      await expectHitTarget(page.locator(".admin-log-date-single").nth(1));
      await expect(page.locator(".mobile-log-type").first()).toBeVisible();
      await expect(page.locator(".mobile-log-title").first()).toContainText(
        "管理员登录系统",
      );
      await expect(page.locator(".mobile-log-summary").first()).toContainText(
        "管理员在桌面端完成登录。",
      );
      await expect(page.locator(".mobile-log-scope").first()).toContainText(
        "一班 / 数据结构与算法",
      );
      await expect(page.locator(".mobile-log-actor").first()).toContainText(
        "管理员甲",
      );
      await expect(page.locator(".mobile-log-time").first()).toContainText(
        "2026-08-16",
      );
    } else {
      await expect(page.locator(".filter-field--desktop-range")).toBeVisible();
      await expect(page.locator(".admin-log-date-range")).toBeVisible();
      await expect(page.locator(".admin-logs-table")).toBeVisible();
      await expect(page.locator(".mobile-log-list")).toBeHidden();
      await expectHitTarget(page.locator(".table-card").first());
    }
  }
});

test("admin audit keeps filters and tables within the viewport", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  await verifyAcrossViewports(page, "/admin/audit", ".admin-audit-page", [
    ".audit-date-range",
    ".audit-filter-select",
  ]);
});

test("admin knowledge graph keeps the search toolbar and preview controls contained", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  await verifyAcrossViewports(
    page,
    "/admin/knowledge-graph",
    ".workspace-card",
    [".search-box", ".ghost-btn", ".primary-btn"],
  );
});

test("admin resources uses mobile cards with readable fields and actions", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  for (const viewport of viewports) {
    await page.setViewportSize(viewport);
    await page.goto("/admin/resources");
    await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
    await expect(page.locator(".workspace-card")).toBeVisible();
    await expectNoHorizontalOverflow(page);
    await expectHitTarget(page.locator(".search-box").first());
    await expectHitTarget(page.locator(".toolbar-select").first());

    if (viewport.width <= 768) {
      await expect(page.locator(".admin-resources-table")).toBeHidden();
      await expect(page.locator(".mobile-resource-list")).toBeVisible();
      await expectNoElementClipping(
        page.locator(".mobile-resource-card").first(),
      );
      await expect(
        page.locator(".mobile-resource-title").first(),
      ).toContainText("资源文件名称特别长");
      await expect(
        page.locator(".mobile-resource-subtitle").first(),
      ).toContainText("数据结构与算法");
      await expect(page.locator(".mobile-resource-type").first()).toBeVisible();
      await expect(page.locator(".mobile-resource-size").first()).toBeVisible();
      await expect(
        page.locator(".mobile-resource-updated").first(),
      ).toBeVisible();
      await expect(page.locator(".mobile-resource-actions button")).toHaveCount(
        3,
      );
      for (const action of await page
        .locator(".mobile-resource-actions button")
        .all()) {
        await expectHitTarget(action);
      }
    } else {
      await expect(page.locator(".admin-resources-table")).toBeVisible();
      await expect(page.locator(".mobile-resource-list")).toBeHidden();
      await expectHitTarget(page.locator(".table-card").first());
    }
  }
});

test("admin profile keeps queue and lookup controls readable at 200% text", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  await verifyAcrossViewports(page, "/admin/profile", ".queue-panel", [
    ".queue-actions button",
    ".switch-card",
    ".lookup-controls button",
  ]);
});

test("admin notices keeps create and row actions readable on narrow screens", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.addInitScript(() => {
    document.documentElement.dataset.theme = "dark";
  });
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: "dark" });
  await setupAdminMocks(page);

  await verifyAcrossViewports(page, "/admin/notices", ".admin-notices-page", [
    ".create-btn",
    ".row-action",
  ]);
});

test("admin mobile shell starts compact and restores focus after drawer escape", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await setupAdminMocks(page);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/admin/assignments");
  await page.addStyleTag({ content: "html { font-size: 32px !important; }" });

  const toggle = page.locator(".mobile-nav-toggle");
  await expectHitTarget(toggle);
  await expect(page.locator(".workspace-card")).toBeVisible();
  await expectNoHorizontalOverflow(page);

  const closedDrawerMetrics = await page
    .locator(".admin-sidebar")
    .evaluate((node) => ({
      display: window.getComputedStyle(node).display,
      ariaHidden: node.getAttribute("aria-hidden"),
      inert: node.hasAttribute("inert"),
    }));
  expect(closedDrawerMetrics.display).toBe("none");
  expect(closedDrawerMetrics.ariaHidden).toBe("true");
  expect(closedDrawerMetrics.inert).toBe(true);

  await toggle.click();
  await expect(page.locator(".admin-sidebar.is-mobile-open")).toBeVisible();
  await expect(page.locator(".drawer-close")).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(toggle).toBeFocused();
});

test("admin desktop sidebar scrolls all expanded navigation above the footer", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await setupAdminMocks(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/admin/logs");

  for (const trigger of await page.locator(".nav-group__trigger").all()) {
    const expanded = await trigger.getAttribute("aria-expanded");
    if (expanded !== "true") {
      await trigger.click();
    }
  }

  const lastNavItem = page.locator(".nav-item", { hasText: "内容管理" });
  await lastNavItem.evaluate((node) =>
    node.scrollIntoView({ block: "nearest" }),
  );

  const metrics = await page.evaluate(() => {
    const navNode = document.querySelector(".sidebar-nav");
    const footerNode = document.querySelector(".sidebar-footer");
    const lastNode = Array.from(document.querySelectorAll(".nav-item")).at(-1);
    const visibleNavItems = Array.from(document.querySelectorAll(".nav-item"))
      .map((node) => {
        const rect = node.getBoundingClientRect();
        return {
          text: node.textContent?.trim(),
          top: rect.top,
          bottom: rect.bottom,
          centerX: rect.left + rect.width / 2,
          centerY: rect.top + rect.height / 2,
        };
      })
      .filter((rect) => {
        const navRect = navNode.getBoundingClientRect();
        return rect.bottom > navRect.top && rect.top < navRect.bottom;
      });
    const footerRect = footerNode.getBoundingClientRect();
    const lastRect = lastNode.getBoundingClientRect();
    return {
      navClientHeight: navNode.clientHeight,
      navScrollHeight: navNode.scrollHeight,
      navRect: navNode.getBoundingClientRect().toJSON(),
      footerRect: footerRect.toJSON(),
      lastRect: lastRect.toJSON(),
      coveredItems: visibleNavItems.filter((rect) => {
        const blocker = document.elementFromPoint(rect.centerX, rect.centerY);
        return (
          blocker &&
          !blocker.closest(".sidebar-nav") &&
          blocker.closest(".sidebar-footer")
        );
      }),
    };
  });

  expect(metrics.navScrollHeight).toBeGreaterThan(metrics.navClientHeight);
  expect(metrics.navRect.bottom).toBeLessThanOrEqual(
    metrics.footerRect.top + 1,
  );
  expect(metrics.lastRect.bottom).toBeLessThanOrEqual(
    metrics.footerRect.top - 8,
  );
  expect(metrics.coveredItems).toEqual([]);
});

test("admin assignments and courses mobile cards remain readable at 200% text", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_layout",
    nickname: "布局管理员",
    role: "ADMIN",
  });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await setupAdminMocks(page);
  await page.setViewportSize({ width: 390, height: 844 });

  await page.goto("/admin/assignments");
  await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
  await expect(page.locator(".admin-assignments-table")).toBeHidden();
  await expect(page.locator(".mobile-record-stack")).toBeVisible();
  await expectNoHorizontalOverflow(page);
  await expectNoElementClipping(page.locator(".mobile-record").first());
  await expect(page.locator(".entity-title").first()).toContainText(
    "课程综合作业标题很长",
  );
  await expectHitTarget(page.locator(".toolbar .search-box").first());
  await expectHitTarget(page.locator(".toolbar-select").first());
  for (const action of await page
    .locator(".mobile-record__actions .row-action")
    .all()) {
    await expectHitTarget(action);
  }

  await page.goto("/admin/courses");
  await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
  await expect(page.locator(".admin-courses-table")).toBeHidden();
  await expect(page.locator(".mobile-record-stack")).toBeVisible();
  await expectNoHorizontalOverflow(page);
  await expectNoElementClipping(page.locator(".mobile-record").first());
  await expect(
    page.locator(".mobile-record .entity-title").first(),
  ).toContainText("数据结构与算法课程标题很长");
  await expectHitTarget(page.locator(".control-shell .search-box").first());
  await expectHitTarget(page.locator(".mobile-record__select").first());
  await expectHitTarget(
    page.locator(".mobile-record__actions .row-action").first(),
  );
});
