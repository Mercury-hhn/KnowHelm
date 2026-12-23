import { expect, test } from "@playwright/test";

const PROMPT_SELECTOR = ".pwa-install-prompt";
const INSTALL_BUTTON = ".btn-install";
const DISMISS_BUTTON = ".btn-dismiss";
const PROMPT_DELAY_MS = 3200;

const dispatchBeforeInstallPrompt = async (page, { userChoice } = {}) => {
  await page.evaluate(
    ({ userChoiceOutcome }) => {
      window.__pwaPromptCalls = 0;
      const event = new window.Event("beforeinstallprompt", {
        cancelable: true,
      });

      Object.defineProperty(event, "preventDefault", {
        value: () => {},
      });

      Object.defineProperty(event, "prompt", {
        value: () => {
          window.__pwaPromptCalls += 1;
        },
      });

      Object.defineProperty(event, "userChoice", {
        value:
          userChoiceOutcome == null
            ? Promise.resolve({ outcome: "accepted" })
            : Promise.resolve({ outcome: userChoiceOutcome }),
      });

      window.dispatchEvent(event);
    },
    { userChoiceOutcome: userChoice },
  );
};

test.describe("PWA browser contract", () => {
  test("beforeinstallprompt surfaces the prompt and dismiss keeps it suppressed", async ({
    page,
  }) => {
    await page.goto("/login");

    const prompt = page.locator(PROMPT_SELECTOR);
    await expect(prompt).toHaveCount(0);

    await dispatchBeforeInstallPrompt(page);
    await expect(prompt).toBeVisible({ timeout: PROMPT_DELAY_MS + 2500 });

    await page.locator(DISMISS_BUTTON).click();
    await expect(prompt).toHaveCount(0);

    await dispatchBeforeInstallPrompt(page);
    await page.waitForTimeout(PROMPT_DELAY_MS);
    await expect(prompt).toHaveCount(0);
  });

  test("appinstalled hides an already visible prompt", async ({ page }) => {
    await page.goto("/login");

    const prompt = page.locator(PROMPT_SELECTOR);
    await dispatchBeforeInstallPrompt(page);
    await expect(prompt).toBeVisible({ timeout: PROMPT_DELAY_MS + 2500 });

    await page.evaluate(() => {
      window.dispatchEvent(new window.Event("appinstalled"));
    });

    await expect(prompt).toHaveCount(0);
  });

  test("install click calls prompt once and clears the prompt", async ({
    page,
  }) => {
    await page.goto("/login");

    const prompt = page.locator(PROMPT_SELECTOR);
    await dispatchBeforeInstallPrompt(page, { userChoice: "accepted" });
    await expect(prompt).toBeVisible({ timeout: PROMPT_DELAY_MS + 2500 });

    await page.locator(INSTALL_BUTTON).click();

    await expect.poll(() => page.evaluate(() => window.__pwaPromptCalls || 0)).toBe(
      1,
    );
    await expect(prompt).toHaveCount(0);
  });

  test("offline.html and the generated service worker are reachable in preview", async ({
    page,
  }) => {
    await page.goto("/login");

    const registration = await page.evaluate(async () => {
      const ready = await navigator.serviceWorker.ready;
      const registrations = await navigator.serviceWorker.getRegistrations();
      const activeRegistration = registrations.find((item) => item.scope === ready.scope) || ready;

      return {
        scope: activeRegistration.scope,
        scriptURL:
          activeRegistration.active?.scriptURL ||
          activeRegistration.waiting?.scriptURL ||
          activeRegistration.installing?.scriptURL ||
          null,
        };
    });

    expect(registration.scope).toBe(new URL(page.url()).origin + "/");
    expect(registration.scriptURL).toMatch(/\/sw\.js(?:\?.*)?$/);

    await page.goto("/offline.html");
    await expect(page).toHaveTitle("离线模式 - 学习通");
    await expect(page.getByRole("heading", { name: "网络连接已断开" })).toBeVisible();
    await expect(page.getByText("已访问过的课程内容可离线查看")).toBeVisible();
  });
});
