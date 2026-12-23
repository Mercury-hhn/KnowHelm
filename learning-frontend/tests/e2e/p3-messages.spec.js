import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  "../.local/teaching-core/messages-browser",
);
mkdirSync(output, { recursive: true });
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    listStatus: options.listStatus || 200,
    writes: [],
    messages: [
      {
        id: 10,
        senderId: 3,
        receiverId: 2,
        content: "A synthetic study question. ".repeat(30),
        createdAt: "2026-10-31T09:00:00",
      },
    ],
  };
  await page.route("**/api/**", async (route) => {
    const p = new URL(route.request().url()).pathname,
      method = route.request().method();
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (p === "/api/messages/conversations")
      return fulfillApi(
        route,
        [
          {
            peerId: 3,
            peerName: "Synthetic peer with a long display name",
            unread: 1,
            lastMessage: "A learning question",
          },
        ],
        state.listStatus,
      );
    if (p === "/api/messages/conversation/3")
      return fulfillApi(route, state.messages);
    if (p === "/api/messages" && method === "POST") {
      state.writes.push(route.request().postDataJSON());
      if (options.send === "unknown") return fulfillApi(route, null, 502);
      if (options.send === "denied") return fulfillApi(route, null, 403);
      const row = {
        id: 11,
        senderId: 2,
        receiverId: 3,
        content: state.writes[0].content,
        createdAt: "2026-10-31T10:00:00",
      };
      state.messages.push(row);
      return fulfillApi(route, row);
    }
    return fulfillApi(route, method === "GET" ? [] : null);
  });
  return state;
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`messages ${width} ${theme} keyboard and long content`, async ({
      page,
    }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/messages");
      await page.locator(".conv-item").click();
      await expect(page.locator(".chat-bubble")).toHaveCount(1);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await expect(page.locator(".send-btn")).toBeDisabled();
      await page.locator(".chat-input textarea").fill("Synthetic response");
      await page.locator(".send-btn").focus();
      await page.keyboard.press("Enter");
      await expect(page.locator(".chat-bubble")).toHaveCount(2);
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      expect(
        await page
          .locator(".send-btn")
          .evaluate((el) => el.getBoundingClientRect().height),
      ).toBeGreaterThanOrEqual(44);
      await page.screenshot({
        path: resolve(output, `${width}-${theme}.png`),
        fullPage: true,
      });
    });
test("unknown send preserves input and reads without duplicate writes", async ({
  page,
}) => {
  const state = await setup(page, { send: "unknown" });
  await page.goto("/messages");
  await page.locator(".conv-item").click();
  await page.locator(".chat-input textarea").fill("Unconfirmed draft");
  await page.locator(".send-btn").click();
  await expect(page.locator(".state-inline")).toContainText(
    "Delivery is unconfirmed",
  );
  await expect(page.locator(".chat-input textarea")).toHaveValue(
    "Unconfirmed draft",
  );
  await expect(page.locator(".send-btn")).toBeDisabled();
  await page.locator(".state-inline button").first().click();
  await expect(page.locator(".state-inline")).toBeVisible();
  expect(state.writes).toHaveLength(1);
  await expect(page.locator(".chat-bubble")).toHaveCount(1);
});
test("explicit denial keeps editable draft and no false bubble", async ({
  page,
}) => {
  const state = await setup(page, { send: "denied" });
  await page.goto("/messages");
  await page.locator(".conv-item").click();
  await page.locator(".chat-input textarea").fill("Rejected draft");
  await page.locator(".send-btn").click();
  await expect(page.locator(".send-btn")).toBeEnabled();
  await expect(page.locator(".chat-input textarea")).toHaveValue(
    "Rejected draft",
  );
  await expect(page.locator(".chat-bubble")).toHaveCount(1);
  expect(state.writes).toHaveLength(1);
});
test("list failure is unknown and click retry reloads real counts", async ({
  page,
}) => {
  const state = await setup(page, { listStatus: 403 });
  await page.goto("/messages");
  await expect(page.locator(".message-metrics span")).toHaveText(["--", "--"]);
  await expect(page.locator(".state-panel")).toBeVisible();
  state.listStatus = 200;
  await page.locator(".state-action").click();
  await expect(page.locator(".message-metrics span")).toHaveText(["1", "1"]);
});
test("200 percent text and reduced motion keep controls reachable", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/messages");
  await page.locator(".conv-item").click();
  const before = await page
    .locator(".chat-bubble")
    .first()
    .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  expect(
    await page
      .locator(".chat-bubble")
      .first()
      .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize)),
  ).toBeCloseTo(before * 2, 1);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  expect(
    await page
      .locator(".conv-item")
      .evaluate((el) => window.getComputedStyle(el).transitionDuration),
  ).toBe("0s");
  await page.screenshot({
    path: resolve(output, "390-text200-reduced.png"),
    fullPage: true,
  });
});

test("selected message text and controls retain contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/messages");
  await page.locator(".conv-item").click();
  await page.locator(".chat-input textarea").fill("Draft for enabled button");
  await expect(page.locator(".chat-bubble")).toHaveCount(1);
  const evidence = [];
  for (const theme of ["light", "dark"]) {
    await page.evaluate(
      (value) => (document.documentElement.dataset.theme = value),
      theme,
    );
    await page.waitForTimeout(350);
    const samples = await page.evaluate(() => {
      const rgba = (value) => {
        if (!/^rgba?\(/.test(value))
          throw new Error(`Unsupported color ${value}`);
        const [r, g, b, a = 1] = value.match(/[\d.]+/g).map(Number);
        return [r, g, b, a];
      };
      const blend = (a, b) => [
        ...a.slice(0, 3).map((v, i) => v * a[3] + b[i] * (1 - a[3])),
        1,
      ];
      const luminance = (rgb) =>
        rgb
          .slice(0, 3)
          .map((v) => v / 255)
          .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
          .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
      return [
        ".hero-title",
        ".hero-sub",
        ".hero-eyebrow",
        ".conv-name",
        ".conv-preview",
        ".chat-bubble",
        ".chat-time",
        ".send-btn",
        ".new-chat-btn",
      ].flatMap((selector) => {
        const nodes = [
          ...document.querySelectorAll(`.messages-page ${selector}`),
        ].filter(
          (el) =>
            el.getClientRects().length &&
            el.textContent.trim() &&
            !el.closest('[aria-hidden="true"]'),
        );
        if (!nodes.length)
          throw new Error(`Missing contrast target ${selector}`);
        return nodes.map((el) => {
          let bg = [255, 255, 255, 1],
            images = [];
          const chain = [];
          for (let p = el; p; p = p.parentElement) chain.unshift(p);
          for (const p of chain) {
            const style = window.getComputedStyle(p),
              color = rgba(style.backgroundColor);
            if (style.opacity !== "1")
              throw new Error(`Unsupported opacity ${selector}`);
            if (color[3] === 1) images = [];
            if (style.backgroundImage !== "none")
              images.push(style.backgroundImage);
            bg = blend(color, bg);
          }
          if (images.length)
            throw new Error(`Unsupported gradient ${selector}`);
          const foreground = blend(rgba(window.getComputedStyle(el).color), bg);
          const a = luminance(foreground),
            b = luminance(bg);
          return {
            selector,
            text: el.textContent.trim(),
            ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
          };
        });
      });
    });
    evidence.push({ theme, samples });
    for (const sample of samples)
      expect(
        sample.ratio,
        `${theme} ${sample.selector}`,
      ).toBeGreaterThanOrEqual(4.5);
  }
  writeFileSync(
    resolve(output, "contrast.json"),
    JSON.stringify(evidence, null, 2),
  );
});
