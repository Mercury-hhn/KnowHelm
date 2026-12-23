import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const teacherRoutes = [
  { label: "teach-overview", path: "/teach/overview" },
  { label: "teach-courses-1-sections", path: "/teach/courses/1/sections" },
];

const textModes = [
  { label: "100%", rootFontSize: null },
  { label: "200%", rootFontSize: "32px" },
];

const mockTeacherApis = async (page) => {
  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;

    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }

    if (pathname.includes("/courses")) {
      return fulfillApi(route, {
        records: [
          {
            id: 1,
            title: "数据结构与算法",
            description: "移动端导航验证课程",
            teacherId: 7,
            teacherName: "教师乙",
            sectionCount: 2,
            resourceCount: 1,
          },
        ],
        total: 1,
      });
    }

    if (pathname.includes("/sections")) {
      return fulfillApi(route, [
        {
          id: 1,
          title: "第一章 绪论",
          description: "章节说明",
          orderIndex: 1,
          resources: [],
        },
      ]);
    }

    return fulfillApi(route, {});
  });
};

for (const routeConfig of teacherRoutes) {
  for (const textMode of textModes) {
    test(`teacher mobile Drawer exposes all destinations on ${routeConfig.label} at ${textMode.label} text`, async ({
      page,
    }) => {
      await seedSession(page, {
        id: 7,
        username: "teacher01",
        nickname: "教师乙",
        role: "TEACHER",
      });
      await mockTeacherApis(page);
      await page.setViewportSize({ width: 390, height: 844 });

      await page.goto(routeConfig.path);

      if (textMode.rootFontSize) {
        await page.addStyleTag({
          content: `html { font-size: ${textMode.rootFontSize} !important; }`,
        });
      }

      const trigger = page.getByRole("button", { name: "打开导航菜单" });
      await expect(trigger).toBeVisible();
      await trigger.click();
      const drawer = page.locator(".ant-drawer-content");
      await expect(drawer).toBeVisible();
      const nav = drawer.getByRole("navigation", { name: "打开导航菜单" });
      await expect(nav).toBeVisible();
      // Every group is discoverable through a named keyboard-operable toggle.
      const groups = nav.locator(".ant-menu-submenu-title");
      for (let i = 0; i < (await groups.count()); i++) {
        const group = groups.nth(i);
        await group.scrollIntoViewIfNeeded();
        if ((await group.getAttribute("aria-expanded")) !== "true")
          await group.click();
      }
      const destinations = [
        "/teach/overview",
        "/teach/courses",
        "/teach/classes",
        "/teach/resources",
        "/teach/knowledge-assets",
        "/teach/assignments",
        "/teach/quiz",
        "/teach/analytics",
        "/teach/knowledge-graph",
        "/teach/questions",
        "/teach/activity-log",
        "/teach/profile",
        "/messages",
        "/notices",
        "/podcasts",
      ];
      for (const destination of destinations) {
        const link = nav.locator(`a[href="${destination}"]`);
        await link.scrollIntoViewIfNeeded();
        await expect(link).toBeVisible();
        const box = await link.boundingBox();
        const panel = await drawer.boundingBox();
        expect(box.x).toBeGreaterThanOrEqual(panel.x);
        expect(box.x + box.width).toBeLessThanOrEqual(
          panel.x + panel.width + 2,
        );
      }
      const metrics = await page.evaluate(() => ({
        viewport: window.innerWidth,
        scrollWidth: Math.max(
          document.documentElement.scrollWidth,
          document.body.scrollWidth,
        ),
        scrollLocked: document.body.style.overflow,
      }));
      expect(metrics.scrollWidth).toBeLessThanOrEqual(metrics.viewport + 2);
      expect(metrics.scrollLocked).toBe("hidden");
      await nav.locator('a[href="/teach/profile"]').click();
      await expect(page).toHaveURL(/\/teach\/profile$/);
      await expect(drawer).toBeHidden();
      await expect(trigger).toHaveAttribute("aria-expanded", "false");
      await expect(trigger).toBeFocused();
      await expect
        .poll(() => page.evaluate(() => document.body.style.overflow))
        .toBe("");
    });
  }
}
