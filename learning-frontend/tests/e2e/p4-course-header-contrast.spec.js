import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const teacher = {
  id: 9483,
  username: "synthetic-course-header",
  role: "TEACHER",
};

async function measure(header) {
  return header.evaluate((root) => {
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
    const luminance = (color) =>
      color
        .slice(0, 3)
        .map((v) => v / 255)
        .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
        .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
    return [
      ...root.querySelectorAll(
        ".page-kicker, .page-count, .section-kicker, .header-stat span, .header-stat strong, .course-tab span, .course-tab strong",
      ),
    ].map((element) => {
      let background = [255, 255, 255, 1];
      let images = [];
      const ancestors = [];
      for (let node = element; node; node = node.parentElement)
        ancestors.unshift(node);
      for (const node of ancestors) {
        const style = window.getComputedStyle(node);
        const color = rgba(style.backgroundColor);
        if (style.opacity !== "1")
          throw new Error("Transient opacity cannot be measured");
        if (color[3] === 1) images = [];
        if (style.backgroundImage !== "none")
          images.push(style.backgroundImage);
        background = blend(color, background);
      }
      if (images.length) throw new Error("Unmeasured background image");
      const style = window.getComputedStyle(element);
      const foreground = blend(rgba(style.color), background);
      const a = luminance(foreground),
        b = luminance(background);
      const rect = element.getBoundingClientRect();
      const parent = element.parentElement.getBoundingClientRect();
      return {
        text: element.textContent.trim(),
        tag: element.tagName,
        class: element.className,
        color: style.color,
        background,
        ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
        fontSize: parseFloat(style.fontSize),
        client: element.clientWidth,
        scroll: element.scrollWidth,
        left: rect.left,
        right: rect.right,
        parentLeft: parent.left,
        parentRight: parent.right,
      };
    });
  });
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`course header contrast and text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      await seedSession(page, teacher);
      await page.addInitScript(
        ({ theme }) => {
          localStorage.setItem("app-theme", theme);
          localStorage.setItem("locale", "en-US");
        },
        { theme },
      );
      await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
      await page.route("**/ws/**", (route) => route.abort());
      const writes = [];
      await page.route("**/api/**", (route) => {
        const url = new URL(route.request().url()),
          method = route.request().method();
        if (method !== "GET") {
          writes.push({ path: url.pathname, method });
          return route.fulfill({ status: 405, body: "Unexpected mutation" });
        }
        if (
          url.pathname === "/api/auth/profile" ||
          url.pathname === "/api/auth/me"
        )
          return fulfillApi(route, teacher);
        if (url.pathname === "/api/courses/teaching")
          return fulfillApi(route, [
            {
              id: 31,
              title: "Synthetic course",
              status: 1,
              enrollCount: 0,
              sectionCount: 0,
            },
          ]);
        return fulfillApi(route, []);
      });
      await page.goto("/teach/courses");
      await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
      await expect(page.locator(".course-row")).toHaveCount(1);
      const header = page.locator(".teach-courses-page .page-header");
      let normal;
      for (const size of [100, 200]) {
        if (size === 200)
          await page.evaluate(() => {
            document.documentElement.style.fontSize = "200%";
          });
        const values = await measure(header);
        writeFileSync(
          info.outputPath(`header-${size}.json`),
          JSON.stringify(values, null, 2),
        );
        await header.screenshot({
          path: info.outputPath(`header-${size}.png`),
          animations: "disabled",
        });
        expect(values).toHaveLength(17);
        for (const [index, value] of values.entries()) {
          expect
            .soft(value.ratio, `${size}% ${value.text} contrast`)
            .toBeGreaterThanOrEqual(4.5);
          expect
            .soft(value.scroll, `${size}% ${value.text} text overflow`)
            .toBeLessThanOrEqual(value.client + 2);
          expect
            .soft(value.left, `${size}% ${value.text} left edge`)
            .toBeGreaterThanOrEqual(value.parentLeft - 1);
          expect
            .soft(value.right, `${size}% ${value.text} right edge`)
            .toBeLessThanOrEqual(value.parentRight + 1);
          expect
            .soft(value.left, `${size}% ${value.text} viewport left`)
            .toBeGreaterThanOrEqual(0);
          expect
            .soft(value.right, `${size}% ${value.text} viewport right`)
            .toBeLessThanOrEqual(width);
          if (normal)
            expect
              .soft(value.fontSize, value.text)
              .toBeGreaterThanOrEqual(normal[index].fontSize * 1.99);
        }
        if (!normal) normal = values;
        const geometry = await header.evaluate((root) => ({
          viewport: window.innerWidth,
          width: document.documentElement.scrollWidth,
          headerClient: root.clientWidth,
          headerScroll: root.scrollWidth,
          buttons: [...root.querySelectorAll("button")].map((button) => {
            const rect = button.getBoundingClientRect();
            return { left: rect.left, right: rect.right };
          }),
        }));
        writeFileSync(
          info.outputPath(`geometry-${size}.json`),
          JSON.stringify(geometry, null, 2),
        );
        expect.soft(geometry.width).toBeLessThanOrEqual(width + 2);
        expect
          .soft(geometry.headerScroll)
          .toBeLessThanOrEqual(geometry.headerClient + 2);
        for (const button of geometry.buttons) {
          expect.soft(button.left).toBeGreaterThanOrEqual(0);
          expect.soft(button.right).toBeLessThanOrEqual(width);
        }
      }
      await page.reload();
      const create = page.locator(".header-action-panel .create-btn");
      for (
        let tabs = 0;
        tabs < 40 &&
        !(await create.evaluate((el) => document.activeElement === el));
        tabs++
      )
        await page.keyboard.press("Tab");
      await expect(create).toBeFocused();
      await page.keyboard.press("Enter");
      await expect(page.getByRole("dialog")).toBeVisible();
      await page.keyboard.press("Escape");
      await expect(page.getByRole("dialog")).toHaveCount(0);
      expect(writes).toEqual([]);
    });
