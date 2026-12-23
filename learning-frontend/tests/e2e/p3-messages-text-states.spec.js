import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = { id: 9471, username: "synthetic-messages", role: "STUDENT" };
const peerName = "合成同学 Synthetic learner ".repeat(4);
const message = "这是一条合成学习消息。 Synthetic study message. ".repeat(12);

async function setup(page, scope, mode, theme) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "zh-CN");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  let release;
  const pending = new Promise((resolve) => (release = resolve));
  const state = { mode, calls: [], release };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    state.calls.push({ path, method: request.method() });
    if (request.method() === "PUT" && path === "/api/messages/read/9472")
      return fulfillApi(route, null);
    if (request.method() !== "GET")
      throw Error(`Unexpected write ${request.method()} ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    const list = path === "/api/messages/conversations";
    const detail = path === "/api/messages/conversation/9472";
    if ((scope === "list" && list) || (scope === "detail" && detail)) {
      if (state.mode === "loading") await pending;
      if (["403", "503"].includes(state.mode))
        return fulfillApi(route, null, Number(state.mode));
      if (state.mode === "empty") return fulfillApi(route, []);
    }
    if (list)
      return fulfillApi(route, [
        { peerId: 9472, peerName, lastMessage: message, unread: 1 },
      ]);
    if (detail)
      return fulfillApi(route, [
        {
          id: 9473,
          senderId: 9472,
          receiverId: account.id,
          content: message,
          createdAt: "2026-11-07T10:30:00",
        },
      ]);
    return fulfillApi(route, []);
  });
  return state;
}

async function measure(page, root, selectors, info, label) {
  const read = () =>
    Promise.all(
      selectors.map(async (selector) => {
        const node = root.locator(selector).first();
        await expect(node, selector).toBeVisible();
        return node.evaluate((element) =>
          parseFloat(window.getComputedStyle(element).fontSize),
        );
      }),
    );
  await page.evaluate(() => (document.documentElement.style.fontSize = ""));
  const before = await read();
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await read();
  const fonts = selectors.map((selector, i) => ({
    selector,
    before: before[i],
    after: after[i],
  }));
  const geometry = await root.evaluate((element) => ({
    viewport: window.innerWidth,
    document: document.documentElement.scrollWidth,
    width: element.clientWidth,
    scroll: element.scrollWidth,
  }));
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify({ fonts, geometry }, null, 2),
  );
  for (const font of fonts)
    expect
      .soft(font.after, font.selector)
      .toBeGreaterThanOrEqual(font.before * 1.95);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.scroll).toBeLessThanOrEqual(geometry.width + 1);
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
}

const commonText = [
  ".hero-eyebrow",
  ".hero-title",
  ".hero-sub",
  ".message-metrics span",
  ".message-metrics small",
  ".conv-header h3",
  ".new-chat-btn",
];

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const scope of ["list", "detail"])
      for (const mode of ["ready", "empty", "loading", "403", "503"])
        test(`mock messages ${scope} ${mode} text ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const state = await setup(page, scope, mode, theme);
          await page.goto("/messages");
          const root = page.locator(".messages-page");
          await expect(root).toBeVisible();
          if (scope === "detail") await page.locator(".conv-item").click();
          const panel = root.locator(
            scope === "list" ? ".conversations-panel" : ".chat-messages",
          );
          let selectors = [...commonText];
          if (["403", "503"].includes(mode)) {
            await expect(panel.locator(".state-panel")).toBeVisible();
            selectors.push(
              `${scope === "list" ? ".conversations-panel" : ".chat-messages"} .state-panel strong`,
              `${scope === "list" ? ".conversations-panel" : ".chat-messages"} .state-panel p`,
              `${scope === "list" ? ".conversations-panel" : ".chat-messages"} .state-action`,
            );
            if (scope === "list")
              await expect(root.locator(".message-metrics span")).toHaveText([
                "--",
                "--",
              ]);
            else await expect(root.locator(".send-btn")).toBeDisabled();
          } else if (mode === "loading") {
            await expect(panel.locator(".state-tip")).toBeVisible();
            selectors.push(
              `${scope === "list" ? ".conversations-panel" : ".chat-messages"} .state-tip`,
            );
          } else if (mode === "empty") {
            if (scope === "list") {
              await expect(panel.locator(".state-tip")).toBeVisible();
              await expect(root.locator(".message-metrics span")).toHaveText([
                "0",
                "0",
              ]);
              selectors.push(
                ".conversations-panel .state-tip",
                ".chat-empty p",
              );
            } else {
              await expect(panel.locator(".chat-bubble")).toHaveCount(0);
              await expect(
                panel.locator(".state-tip, .state-panel"),
              ).toHaveCount(0);
              selectors.push(
                ".chat-peer-name",
                ".chat-input textarea",
                ".send-btn",
              );
            }
          } else {
            await expect(root.locator(".conv-item")).toBeVisible();
            selectors.push(".conv-name", ".conv-preview");
            if (scope === "detail") {
              await expect(root.locator(".chat-bubble")).toHaveCount(1);
              selectors.push(
                ".chat-peer-name",
                ".chat-bubble",
                ".chat-time",
                ".chat-input textarea",
                ".send-btn",
              );
            } else selectors.push(".chat-empty p");
          }
          await measure(page, root, selectors, info, "state-text");
          if (["403", "503"].includes(mode)) {
            state.mode = "ready";
            const retry = panel.locator(".state-action");
            await retry.focus();
            await expect(retry).toBeFocused();
            await page.keyboard.press("Enter");
            await expect(panel.locator(".state-panel")).toHaveCount(0);
            await expect(
              root.locator(scope === "list" ? ".conv-item" : ".chat-bubble"),
            ).toHaveCount(1);
          }
          if (mode === "loading") {
            state.mode = "ready";
            state.release();
            await expect(panel.locator(".state-tip")).toHaveCount(0);
            await expect(
              root.locator(scope === "list" ? ".conv-item" : ".chat-bubble"),
            ).toHaveCount(1);
          }
          expect(
            state.calls
              .filter((call) => call.method !== "GET")
              .every(
                (call) =>
                  call.method === "PUT" &&
                  call.path === "/api/messages/read/9472",
              ),
          ).toBe(true);
          writeFileSync(
            info.outputPath("requests.json"),
            JSON.stringify(state.calls, null, 2),
          );
        });

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`mock messages new conversation text ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      await setup(page, "list", "ready", theme);
      await page.goto("/messages");
      const open = page.locator(".new-chat-btn");
      await open.focus();
      await page.keyboard.press("Enter");
      const dialog = page.getByRole("dialog");
      await expect(dialog).toBeVisible();
      await measure(
        page,
        dialog,
        [
          ".el-dialog__title",
          ".el-form-item__label",
          ".el-input__inner",
          ".el-button",
        ],
        info,
        "dialog-text",
      );
      const input = dialog.locator(".el-input__inner");
      await input.focus();
      await expect(input).toBeFocused();
      await page.keyboard.press("Escape");
      await expect(dialog).toBeHidden();
    });
