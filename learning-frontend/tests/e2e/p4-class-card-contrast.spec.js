import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const teacher = { id: 9482, username: "synthetic-contrast", role: "TEACHER" };

async function install(page, theme) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ colorScheme: theme, reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const writes = [];
  await page.route("**/api/**", (route) => {
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();
    if (method !== "GET") {
      writes.push({ path, method });
      return route.fulfill({ status: 405, body: "Unexpected test mutation" });
    }
    if (path === "/api/auth/profile" || path === "/api/auth/me")
      return fulfillApi(route, teacher);
    if (path === "/api/classes/teaching")
      return fulfillApi(route, [
        {
          id: 41,
          name: "合成班级",
          description: "隔离资料，仅核验班级卡片的文字颜色。",
          memberCount: 0,
          courseCount: 0,
          code: "SYNTHETIC41",
        },
      ]);
    return fulfillApi(route, []);
  });
  return writes;
}

async function measure(card) {
  return card.evaluate((root) => {
    const rgba = (value) => {
      if (!/^rgba?\(/.test(value))
        throw new Error(`Unsupported color ${value}`);
      const [r, g, b, a = 1] = value.match(/[\d.]+/g).map(Number);
      return [r, g, b, a];
    };
    const blend = (foreground, background) => [
      ...foreground
        .slice(0, 3)
        .map((v, i) => v * foreground[3] + background[i] * (1 - foreground[3])),
      1,
    ];
    const luminance = (rgb) =>
      rgb
        .slice(0, 3)
        .map((v) => v / 255)
        .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
        .reduce(
          (sum, value, index) => sum + value * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    return [
      ".card-action:not(.primary)",
      ".class-code",
      ".class-code .code",
    ].map((selector) => {
      const element = root.querySelector(selector);
      if (!element?.getClientRects().length)
        throw new Error(`Missing visible text ${selector}`);
      let background = [255, 255, 255, 1];
      let images = [];
      const ancestors = [];
      const layers = [];
      for (let node = element; node; node = node.parentElement)
        ancestors.unshift(node);
      for (const node of ancestors) {
        const style = window.getComputedStyle(node);
        const color = rgba(style.backgroundColor);
        if (style.opacity !== "1")
          throw new Error(`Unsupported opacity ${selector}`);
        if (color[3] === 1) images = [];
        if (style.backgroundImage !== "none")
          images.push(style.backgroundImage);
        background = blend(color, background);
        layers.push({
          tag: node.tagName,
          class: node.className,
          color: style.backgroundColor,
          image: style.backgroundImage,
        });
      }
      if (images.length) throw new Error(`Unsupported gradient ${selector}`);
      const style = window.getComputedStyle(element);
      const foreground = blend(rgba(style.color), background);
      const a = luminance(foreground);
      const b = luminance(background);
      return {
        selector,
        text: element.textContent.trim(),
        cssColor: style.color,
        fontSize: style.fontSize,
        foreground,
        background,
        ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
        layers,
      };
    });
  });
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`class card text contrast ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const writes = await install(page, theme);
      await page.goto("/teach/classes");
      await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
      const card = page.locator(".class-card");
      await expect(card).toHaveCount(1);
      await card.scrollIntoViewIfNeeded();
      const edit = card.getByRole("button", { name: "编辑班级", exact: true });
      for (const state of ["default", "hover", "focus"]) {
        await page.mouse.move(0, 0);
        if (state === "hover") await edit.hover();
        if (state === "focus") {
          await edit.focus();
          await expect(edit).toBeFocused();
        }
        const values = await measure(card);
        writeFileSync(
          info.outputPath(`${state}-contrast.json`),
          JSON.stringify(values, null, 2),
        );
        await card.screenshot({
          path: info.outputPath(`${state}-card.png`),
          animations: "disabled",
        });
        for (const value of values)
          expect
            .soft(value.ratio, `${state} ${value.selector}`)
            .toBeGreaterThanOrEqual(4.5);
      }
      await page.keyboard.press("Enter");
      await expect(
        page.getByRole("dialog", { name: "编辑班级" }),
      ).toBeVisible();
      await page.keyboard.press("Escape");
      await expect(page.getByRole("dialog")).toHaveCount(0);
      expect(writes).toEqual([]);
    });
