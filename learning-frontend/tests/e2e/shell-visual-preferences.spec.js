import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const users = [
  {
    id: 11,
    username: "student_shell",
    nickname: "学生壳层",
    email: "student@example.com",
    role: "STUDENT",
    enabled: true,
    createdAt: "2026-08-18T08:00:00",
  },
  {
    id: 12,
    username: "teacher_shell",
    nickname: "教师壳层",
    email: "teacher@example.com",
    role: "TEACHER",
    enabled: true,
    createdAt: "2026-08-18T09:00:00",
  },
];

const courses = [
  {
    id: 1,
    title: "Vue 3 前端工程",
    description: "围绕组件、状态与布局的完整课程。",
    category: "前端",
    status: "ACTIVE",
    enrollCount: 128,
    teacherName: "王老师",
    progress: 64,
    enrolled: true,
  },
];

const assertMediaPreferences = async (page) => {
  await page.emulateMedia({
    forcedColors: "active",
    reducedMotion: "reduce",
  });

  const support = await page.evaluate(() => ({
    forcedColors: window.matchMedia("(forced-colors: active)").matches,
    reducedMotion: window.matchMedia("(prefers-reduced-motion: reduce)")
      .matches,
  }));

  test.skip(
    !support.forcedColors,
    "Playwright/browser does not support forced-colors emulation here",
  );
  test.skip(
    !support.reducedMotion,
    "Playwright/browser does not support reduced-motion emulation here",
  );
};

const emulateReducedTransparency = async (page) => {
  const session = await page.context().newCDPSession(page);
  await session.send("Emulation.setEmulatedMedia", {
    features: [{ name: "prefers-reduced-transparency", value: "reduce" }],
  });

  const supported = await page.evaluate(
    () => window.matchMedia("(prefers-reduced-transparency: reduce)").matches,
  );
  test.skip(
    !supported,
    "Playwright/browser does not support reduced-transparency emulation here",
  );
};

const expectSolidReducedTransparencySurface = async (locator) => {
  await expect(locator).toBeVisible();
  const style = await locator.evaluate((element) => {
    const computed = window.getComputedStyle(element);
    return {
      backdropFilter:
        computed.backdropFilter || computed.webkitBackdropFilter || "none",
      backgroundColor: computed.backgroundColor,
    };
  });

  expect(style.backdropFilter).toBe("none");
  expect(style.backgroundColor).not.toBe("rgba(0, 0, 0, 0)");
};

const assertNoHorizontalOverflow = async (page) => {
  const overflow = await page.evaluate(() => ({
    viewport: window.innerWidth,
    scrollWidth: Math.max(
      document.documentElement.scrollWidth,
      document.body?.scrollWidth || 0,
    ),
  }));
  expect(overflow.scrollWidth).toBeLessThanOrEqual(overflow.viewport + 3);
};

const assertVisibleBox = async (locator) => {
  await expect(locator).toBeVisible();
  const box = await locator.boundingBox();
  expect(box).not.toBeNull();
  expect(box.width).toBeGreaterThan(0);
  expect(box.height).toBeGreaterThan(0);
};

const isFocused = (locator) =>
  locator.evaluate((element) => document.activeElement === element);

const setupShellMocks = async (page) => {
  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;

    if (
      !pathname.startsWith("/api/") &&
      pathname !== "/courses" &&
      pathname !== "/enrollments"
    ) {
      return route.continue();
    }

    if (pathname === "/courses" && request.resourceType() === "document") {
      return route.continue();
    }

    if (pathname === "/courses") {
      return fulfillApi(route, courses);
    }

    if (pathname === "/enrollments") {
      return fulfillApi(route, [{ courseId: 1, progress: 64 }]);
    }

    if (pathname === "/api/notifications/unread-count") {
      return fulfillApi(route, { count: 0 });
    }

    if (pathname === "/api/stats/teacher/dashboard") {
      return fulfillApi(route, {
        totalStudents: 48,
        activeCourses: 3,
        pendingReviews: 1,
      });
    }

    if (pathname === "/api/courses/teaching") {
      return fulfillApi(route, courses);
    }

    if (pathname === "/api/sections") {
      return fulfillApi(route, []);
    }

    if (pathname === "/api/submissions/pending") {
      return fulfillApi(route, [
        {
          id: 21,
          assignmentTitle: "第一周作业",
          studentName: "学生甲",
          courseName: "Vue 3 前端工程",
          submittedAt: "2026-08-18T10:00:00",
        },
      ]);
    }

    if (pathname === "/api/stats/teacher/alerts") {
      return fulfillApi(route, {
        alerts: [
          {
            type: "ALERT_COMPLETION",
            occurredAt: "2026-08-18T11:00:00",
          },
        ],
      });
    }

    if (pathname === "/api/teach/activity") {
      return fulfillApi(route, [
        {
          id: 31,
          title: "课堂活动更新",
          summary: "新增一次课堂互动",
          timestamp: "2026-08-18T12:00:00",
        },
      ]);
    }

    if (pathname === "/api/admin/stats") {
      return fulfillApi(route, {
        users: 128,
        courses: 36,
        classes: 12,
        resources: 420,
      });
    }

    if (pathname === "/api/admin/users") {
      return fulfillApi(route, { records: users, total: users.length });
    }

    if (pathname === "/api/admin/logs") {
      return fulfillApi(route, {
        records: [
          {
            id: 41,
            activityType: "LOGIN",
            activityTitle: "管理员登录系统",
            activitySummary: "管理员完成登录。",
            userName: "管理员壳层",
            occurredAt: "2026-08-18T13:00:00",
          },
        ],
        total: 1,
      });
    }

    return fulfillApi(route, {});
  });
};

test.describe("shell visual preferences and keyboard state", () => {
  test("mobile Drawer isolates the sibling PWA prompt and restores it after close", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 2,
      username: "student_shell",
      role: "STUDENT",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto("/courses");
    await page.locator(".role-shell__nav-trigger").waitFor();
    await page.evaluate(() =>
      window.dispatchEvent(
        new window.Event("beforeinstallprompt", { cancelable: true }),
      ),
    );
    const prompt = page.locator(".pwa-install-prompt");
    const dismiss = prompt.locator(".btn-dismiss");
    await expect(prompt).toBeVisible();
    const trigger = page.locator(".role-shell__nav-trigger");
    await trigger.click();
    await expect(page.locator(".ant-drawer-content")).toBeVisible();
    await expect(prompt).toHaveAttribute("inert", "");
    await expect(prompt).toHaveAttribute("aria-hidden", "true");
    // A native focus attempt cannot reach an inert background control.
    await dismiss.evaluate((element) => element.focus());
    await expect(dismiss).not.toBeFocused();
    // Hit testing must reach the Drawer/mask, even where the prompt remains drawn.
    const hit = await dismiss.evaluate((element) => {
      const bounds = element.getBoundingClientRect();
      return (
        document
          .elementFromPoint(
            bounds.x + bounds.width / 2,
            bounds.y + bounds.height / 2,
          )
          ?.closest(".pwa-install-prompt") !== null
      );
    });
    expect(hit).toBe(false);
    // Real pointer activation is blocked; no dismissal preference is written.
    await expect(dismiss.click({ timeout: 800 })).rejects.toThrow();
    expect(
      await page.evaluate(() => localStorage.getItem("pwa-prompt-dismissed")),
    ).toBeNull();
    await page.keyboard.press("Escape");
    await expect(page.locator(".ant-drawer-content")).toBeHidden();
    await expect(trigger).toBeFocused();
    await expect(prompt).not.toHaveAttribute("inert");
    await expect(prompt).not.toHaveAttribute("aria-hidden");
    await dismiss.click();
    await expect(prompt).toBeHidden();
    expect(
      await page.evaluate(() => localStorage.getItem("pwa-prompt-dismissed")),
    ).not.toBeNull();
  });

  test("student mobile AppLayout drawer opens, closes, and restores focus", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 2,
      username: "student_shell",
      nickname: "学生壳层",
      role: "STUDENT",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto("/courses");

    const toggle = page.locator(".role-shell__nav-trigger");
    await expect(toggle).toBeVisible();
    await toggle.focus();
    await page.keyboard.press("Enter");

    const drawer = page.locator("#role-shell-mobile-nav");
    await expect(drawer).toBeVisible();
    await expect(toggle).toHaveAttribute("aria-expanded", "true");
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
    await expect(toggle).toHaveAttribute("aria-expanded", "false");
    await expect.poll(() => isFocused(toggle)).toBe(true);
  });

  test("teacher user menu opens from keyboard, closes with Escape, and restores focus", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 7,
      username: "teacher_shell",
      nickname: "教师壳层",
      role: "TEACHER",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 768, height: 1024 });
    await page.goto("/teach/overview");

    const userMenuButton = page.locator(".role-shell__account");
    await expect(userMenuButton).toBeVisible();
    await userMenuButton.focus();
    await page.keyboard.press("Enter");
    await expect(page.locator(".role-shell-popup:visible")).toBeVisible();
    await expect(userMenuButton).toHaveAttribute("aria-expanded", "true");

    await page.keyboard.press("Escape");
    await expect(page.locator(".role-shell-popup:visible")).toBeHidden();
    await expect(userMenuButton).toHaveAttribute("aria-expanded", "false");
    await expect.poll(() => isFocused(userMenuButton)).toBe(true);
  });

  test("admin row actions dropdown opens from keyboard, closes with Escape, and restores focus", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 99,
      username: "admin_shell",
      nickname: "管理员壳层",
      role: "ADMIN",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 1024, height: 1024 });
    await page.goto("/admin/users");

    const moreButton = page.locator(".admin-users-table .more-btn").first();
    await expect(moreButton).toBeVisible();
    await moreButton.focus();
    await page.keyboard.press("Enter");

    // Element Plus keeps one persistent popper per table row; only one is
    // visible after the keyboard trigger opens the focused row.
    const dropdown = page.locator(".admin-users-row-actions-popper:visible");
    await expect(dropdown).toHaveCount(1);
    await expect(dropdown).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(dropdown).toBeHidden();
    await expect.poll(() => isFocused(moreButton)).toBe(true);
  });

  const preferenceCases = [
    {
      role: "STUDENT",
      path: "/courses",
      session: {
        id: 2,
        username: "student_shell",
        nickname: "学生壳层",
        role: "STUDENT",
      },
      main: ".app-main",
      navTrigger: ".role-shell__nav-trigger",
      nav: ".ant-drawer-content",
      primaryButton: ".filter-chip",
    },
    {
      role: "TEACHER",
      path: "/teach/overview",
      session: {
        id: 7,
        username: "teacher_shell",
        nickname: "教师壳层",
        role: "TEACHER",
      },
      main: ".role-shell__content",
      navTrigger: ".role-shell__nav-trigger",
      nav: ".ant-drawer-content",
      primaryButton: ".hero-summary__link",
    },
    {
      role: "ADMIN",
      path: "/admin/dashboard",
      session: {
        id: 99,
        username: "admin_shell",
        nickname: "管理员壳层",
        role: "ADMIN",
      },
      main: ".role-shell__content",
      navTrigger: ".role-shell__nav-trigger",
      nav: ".ant-drawer-content",
      primaryButton: ".shell-link",
    },
  ];

  for (const preferenceCase of preferenceCases) {
    test(`${preferenceCase.role} shell remains visible in forced colors and reduced motion`, async ({
      page,
    }) => {
      await seedSession(page, preferenceCase.session);
      await setupShellMocks(page);
      await page.setViewportSize({ width: 390, height: 844 });
      await assertMediaPreferences(page);

      await page.goto(preferenceCase.path);
      await assertVisibleBox(page.locator(preferenceCase.main));
      if (preferenceCase.navTrigger) {
        const navTrigger = page.locator(preferenceCase.navTrigger);
        await assertVisibleBox(navTrigger);
        await navTrigger.click();
        await expect(navTrigger).toHaveAttribute("aria-expanded", "true");
      }
      await assertVisibleBox(page.locator(preferenceCase.nav));
      await page.keyboard.press("Escape");
      await expect(page.locator(".ant-drawer-content")).toBeHidden();
      await assertVisibleBox(
        page.locator(preferenceCase.primaryButton).first(),
      );
      await assertNoHorizontalOverflow(page);
    });
  }

  test("reduced transparency makes student system cards solid", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 2,
      username: "student_shell",
      nickname: "学生壳层",
      role: "STUDENT",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 390, height: 844 });
    await emulateReducedTransparency(page);

    await page.goto("/assistant");
    await expectSolidReducedTransparencySurface(
      page.locator(".system-card").first(),
    );
    await assertNoHorizontalOverflow(page);
  });

  test("reduced transparency removes blur from glass panels", async ({
    page,
  }) => {
    await seedSession(page, {
      id: 7,
      username: "teacher_shell",
      nickname: "教师壳层",
      role: "TEACHER",
    });
    await setupShellMocks(page);
    await page.setViewportSize({ width: 390, height: 844 });
    await emulateReducedTransparency(page);

    await page.goto("/teach/questions");
    await expectSolidReducedTransparencySurface(
      page.locator(".question-generator .mode-panel").first(),
    );
    await assertNoHorizontalOverflow(page);
  });
});
