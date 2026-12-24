import { test, expect } from "@playwright/test";

test("actual login keyboard validation, credential errors and mobile form layout", async ({
  page,
}) => {
  await page.route("**/api/**", (route) =>
    new URL(route.request().url()).pathname.startsWith("/api/")
      ? route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({ code: 400, msg: "Invalid credentials" }),
        })
      : route.continue(),
  );
  await page.goto("/login");
  await page.locator("#login-account").press("Enter");
  await expect(page.locator("#login-account")).toBeFocused();
  await expect(page.locator("#login-account")).toHaveAttribute(
    "aria-describedby",
    "login-error",
  );
  await page.locator("#login-account").fill("alice");
  await page.locator("#login-password").fill("secret");
  await page.locator("#login-password").press("Enter");
  await expect(page.locator("[role=alert]")).toHaveText("Invalid credentials");
  await expect(page.locator("#login-password")).toHaveValue("secret");
  for (const width of [360, 1280]) {
    await page.setViewportSize({ width, height: 900 });
    await expect(page.locator(".submit-btn")).toBeVisible();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.screenshot({
      path: `../.local/teaching-core/p2-auth-browser/login-${width}.png`,
      fullPage: true,
    });
  }
  await page.setViewportSize({ width: 390, height: 900 });
  await expect(page.locator(".auth-aside__notes")).toBeHidden();
  await expect(page.locator(".auth-brand")).toBeVisible();
  await expect(page.locator('label[for="login-account"]')).toBeVisible();
  await page.addStyleTag({ content: "html { font-size: 200% !important; }" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await expect(page.locator(".submit-btn")).toBeVisible();
  await page.screenshot({
    path: "../.local/teaching-core/p2-auth-browser/login-390-text200.png",
    fullPage: true,
  });
});

test("OTP duplicate send lock and late mode response isolation", async ({
  page,
}) => {
  let release;
  const pending = new Promise((resolve) => {
    release = resolve;
  });
  let calls = 0;
  await page.route("**/api/auth/otp/send", async (route) => {
    calls++;
    await pending;
    try {
      await route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({ code: 0, data: {} }),
      });
    } catch {
      /* Route may have been aborted by switching mode. */
    }
  });
  await page.goto("/login");
  await page.locator(".switcher-item").nth(1).click();
  await page.locator("#login-phone").fill("13800000000");
  await page.locator(".otp-btn-inner").click();
  await expect(page.locator(".otp-btn-inner")).toBeDisabled();
  expect(calls).toBe(1);
  await page.locator(".switcher-item").nth(2).click();
  release();
  await expect(page.locator("#login-email")).toBeVisible();
  await expect(page.locator(".otp-btn-inner")).toBeEnabled();
  await expect(page.locator(".otp-btn-inner")).not.toContainText("60s");
});

test("pending login retains server onboarding identity and rejects external return target", async ({
  page,
}) => {
  let payload;
  await page.route("**/api/**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith("/api/")) return route.continue();
    if (path.endsWith("/password/login")) {
      payload = route.request().postDataJSON();
      return route.fulfill({
        json: {
          code: 0,
          data: { accessToken: "mock-pending", role: "PENDING" },
        },
      });
    }
    return route.fulfill({
      json: { code: 0, data: { id: 1, role: "PENDING" } },
    });
  });
  await page.goto("/login?returnTo=%2F%2Fevil.example");
  await page.locator("#login-account").fill("alice");
  await page.locator("#login-password").fill("secret");
  await page.locator("#login-password").press("Enter");
  await expect(page).toHaveURL(/\/onboarding$/);
  expect(payload).toEqual({ account: "alice", password: "secret" });
  await expect(page.locator(".role-card")).toHaveCount(2);
});

test("forgot password retains entered reset draft on API failure", async ({
  page,
}) => {
  await page.route("**/api/**", (route) =>
    new URL(route.request().url()).pathname.startsWith("/api/")
      ? route.fulfill({
          status: 401,
          json: { code: 401, msg: "Invalid reset code" },
        })
      : route.continue(),
  );
  await page.goto("/forgot-password");
  await page.locator("#forgot-receiver").fill("alice@example.com");
  await page.locator("#forgot-code").fill("123456");
  await page.locator("#forgot-code").press("Enter");
  await page.locator("#forgot-password").fill("Password123");
  await page.locator("#forgot-confirm").fill("Password123");
  await page.locator("#forgot-confirm").press("Enter");
  await expect(page.locator("[role=alert]")).toHaveText("Invalid reset code");
  await expect(page.locator("#forgot-password")).toHaveValue("Password123");
  await page.setViewportSize({ width: 360, height: 900 });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
});

test("saved dark theme initializes on a cold public entry and missing deep links recover", async ({
  page,
}) => {
  await page.addInitScript(() => localStorage.setItem("app-theme", "dark"));
  await page.goto("/login");
  await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
  await page.screenshot({
    path: "../.local/teaching-core/p2-auth-browser/login-dark.png",
    fullPage: true,
  });
  await page.goto("/unknown/deep/link");
  await expect(page.locator(".not-found-code")).toHaveText("404");
  await page.locator(".not-found-actions button").last().click();
  await expect(page).toHaveURL(/\/login$/);
});
