import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({
  viewport: { width: 390, height: 844 },
  reducedMotion: "reduce",
  forcedColors: "active",
});

const users = [
  {
    id: 11,
    username: "student_a11y",
    nickname: "林沐",
    email: "student@example.com",
    role: "STUDENT",
    enabled: true,
    createdAt: "2026-08-16T08:00:00",
  },
  {
    id: 12,
    username: "teacher_a11y",
    nickname: "陈老师",
    email: "teacher@example.com",
    role: "TEACHER",
    enabled: true,
    createdAt: "2026-08-16T09:00:00",
  },
];

const expectHitTarget = async (locator) => {
  await expect(locator).toBeVisible();
  const box = await locator.boundingBox();
  expect(box).not.toBeNull();
  expect(box.width).toBeGreaterThanOrEqual(44);
  expect(box.height).toBeGreaterThanOrEqual(44);
};

const tabUntilFocusedWithin = async (page, selector, maxTabs = 64) => {
  for (let index = 0; index < maxTabs; index += 1) {
    await page.keyboard.press("Tab");
    const isFocusedWithin = await page.locator(selector).evaluate((element) => {
      const activeElement = document.activeElement;
      return activeElement === element || element.contains(activeElement);
    });
    if (isFocusedWithin) {
      return;
    }
  }
  throw new Error(`Expected keyboard Tab navigation to reach ${selector}`);
};

test("admin users remains operable with mobile, 200% text, forced colors, and reduced motion", async ({
  page,
}) => {
  await seedSession(page, {
    id: 99,
    username: "admin_a11y",
    nickname: "无障碍管理员",
    role: "ADMIN",
  });

  await page.route("**/*", async (route) => {
    const request = route.request();
    const pathname = new URL(request.url()).pathname;
    if (!pathname.startsWith("/api/")) {
      return route.continue();
    }
    if (pathname === "/api/admin/users" && request.method() === "GET") {
      return fulfillApi(route, { records: users, total: users.length });
    }
    return fulfillApi(route, {});
  });

  await page.emulateMedia({ forcedColors: "active", reducedMotion: "reduce" });
  await page.goto("/admin/users");
  await page.addStyleTag({ content: "html { font-size: 32px !important; }" });
  await expect(page.locator(".admin-users-page")).toBeVisible();
  await expect(page.locator(".role-filter")).toBeVisible();

  await expect
    .poll(() =>
      page.evaluate(() => window.matchMedia("(forced-colors: active)").matches),
    )
    .toBe(true);
  await expect
    .poll(() =>
      page.evaluate(
        () => window.matchMedia("(prefers-reduced-motion: reduce)").matches,
      ),
    )
    .toBe(true);

  const overflow = await page.evaluate(() => ({
    viewport: window.innerWidth,
    scrollWidth: Math.max(
      document.documentElement.scrollWidth,
      document.body?.scrollWidth || 0,
    ),
  }));
  expect(overflow.scrollWidth).toBeLessThanOrEqual(overflow.viewport + 3);

  const roleSelectWrapper = page
    .locator(".role-filter :is(.el-select__wrapper, .ep-select__wrapper)")
    .first();
  await tabUntilFocusedWithin(page, ".role-filter");
  await expect(roleSelectWrapper).toHaveClass(/is-focused/);
  await page.keyboard.press("Enter");
  await expect(page.getByRole("listbox").last()).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("listbox").last()).toBeHidden();

  const targets = [
    page.locator(".create-btn").first(),
    page.locator(".ghost-btn").first(),
    page.locator(".search-box").first(),
    roleSelectWrapper,
    page.locator(".row-action:visible").first(),
    page.locator(".mobile-record__actions .row-action--danger").first(),
    page.locator(".mobile-record__select").first(),
  ];
  for (const target of targets) {
    await expectHitTarget(target);
  }

  const infiniteAnimations = await page.evaluate(
    () =>
      document.getAnimations().filter((animation) => {
        const timing = animation.effect?.getTiming?.();
        return (
          animation.playState === "running" && timing?.iterations === Infinity
        );
      }).length,
  );
  expect(infiniteAnimations).toBe(0);
});
