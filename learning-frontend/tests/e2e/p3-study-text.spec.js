import { writeFileSync } from "node:fs";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = { id: 2, username: "student01", role: "STUDENT" };
const longTitle =
  "合成跨学科阅读 Interdisciplinary evidence and learning review ".repeat(3);
const longBody =
  "合成正文检查每一行完整可读。 Synthetic study discussion retains all details. ".repeat(
    18,
  );
const marker = "合成全文终点 END OF SYNTHETIC CONTENT";
const reading = `${longBody}\n${longBody}\n${marker}`;
const draft = `${longBody.slice(0, 430)}\n${marker}`;
const resourceUrl =
  "/resources/note.txt?courseId=1&sectionId=101&resourceId=502&sourceUrl=%2Ffiles%2Fnote.txt&from=%2Fcourse%2F1";
const resourceText = [
  ".back-link",
  ".page-title",
  ".page-subtitle",
  ".hero-tag",
  ".stat-card strong",
  ".stat-card small",
  ".panel-header h2",
  ".panel-subtitle",
  ".panel-status",
  ".text-preview",
  ".preview-actions .el-button",
  ".manual-progress__head span",
  ".manual-progress__head strong",
  ".panel-tip",
  ".note-save-btn",
  ".notes-input",
  ".quiz-panel h2",
  ".quiz-panel p",
  ".quiz-panel li a",
  ".side-panel h2",
  ".side-panel nav a",
  ".session-label",
  ".session-value",
  ".session-badge",
  ".session-hint",
  ".action-btn--primary",
  ".action-btn--ghost",
  ".progress-caption span",
  ".progress-caption strong",
  ".checkpoint-list span",
];
const discussionText = [
  ".hero-eyebrow",
  ".hero-title",
  ".hero-sub",
  ".back-btn",
  ".compose-input",
  ".compose-tip",
  ".char-count",
  ".post-btn",
  ".search-input input",
  ".refresh-btn",
  ".comment-avatar",
  ".comment-author",
  ".comment-time",
  ".like-btn span",
  ".comment-body",
  ".page-btn",
  ".page-info",
];

async function setup(page, theme) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "en-US");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const state = { reads: [], writes: [], fileReads: 0 };
  await page.route("**/*", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    if (url.pathname.startsWith("/ws")) return route.abort();
    if (url.hostname !== "127.0.0.1" && url.hostname !== "localhost")
      return route.abort();
    if (url.pathname.startsWith("/files/")) {
      state.fileReads++;
      expect(url.pathname).toBe("/files/note.txt");
      expect(request.headers().authorization).toBe("Bearer playwright-token");
      return route.fulfill({ contentType: "text/plain", body: reading });
    }
    if (!url.pathname.startsWith("/api/")) return route.continue();
    if (request.method() !== "GET") {
      state.writes.push(`${request.method()} ${url.pathname}`);
      return route.abort();
    }
    state.reads.push(`${url.pathname}${url.search}`);
    if (url.pathname === "/api/auth/me" || url.pathname === "/api/auth/profile")
      return fulfillApi(route, account);
    if (url.pathname === "/api/courses/1")
      return fulfillApi(route, {
        id: 1,
        title: longTitle,
        sections: [
          {
            id: 101,
            resources: [
              { id: 502, name: longTitle, url: "/files/note.txt" },
              {
                id: 503,
                name: "Second synthetic reading",
                url: "/files/next.txt",
              },
            ],
          },
        ],
      });
    if (url.pathname === "/api/progress/course/1")
      return fulfillApi(route, { 101: 35 });
    if (url.pathname === "/api/enrollments")
      return fulfillApi(route, [{ id: 1, title: longTitle, progress: 35 }]);
    if (url.pathname === "/api/quizzes/course/1")
      return fulfillApi(route, [
        { id: 9, title: longTitle, status: "PUBLISHED" },
      ]);
    if (url.pathname === "/api/courses/1/comments")
      return fulfillApi(route, {
        items: [
          {
            id: 10,
            userId: 2,
            username: "SyntheticLearnerWithAnUnbrokenLongName".repeat(2),
            content: reading,
            createdAt: "2026-11-01T10:30:00",
            likes: 12,
            isLiked: false,
          },
        ],
        total: 16,
      });
    return fulfillApi(route, []);
  });
  return state;
}

async function measure(page, root, selectors, info, name) {
  const sizes = () =>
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
  const before = await sizes();
  await page.evaluate(() => (document.documentElement.style.fontSize = "200%"));
  const after = await sizes();
  const fonts = selectors.map((selector, index) => ({
    selector,
    before: before[index],
    after: after[index],
  }));
  writeFileSync(
    info.outputPath(`${name}-fonts.json`),
    JSON.stringify(fonts, null, 2),
  );
  for (const row of fonts)
    expect
      .soft(row.after, `${name} ${row.selector} actual text size`)
      .toBeGreaterThanOrEqual(row.before * 1.95);
  const geometry = await root.evaluate((element, selectors) => {
    const box = element.getBoundingClientRect();
    return {
      rootFont: parseFloat(
        window.getComputedStyle(document.documentElement).fontSize,
      ),
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
      left: box.left,
      right: box.right,
      width: element.clientWidth,
      scroll: element.scrollWidth,
      rows: selectors.flatMap((selector) =>
        [...element.querySelectorAll(selector)]
          .filter((node) => node.getClientRects().length)
          .map((node) => {
            const rect = node.getBoundingClientRect();
            return {
              selector,
              tag: node.tagName,
              left: rect.left,
              right: rect.right,
              width: node.clientWidth,
              scroll: node.scrollWidth,
              height: node.clientHeight,
              scrollHeight: node.scrollHeight,
            };
          }),
      ),
    };
  }, selectors);
  writeFileSync(
    info.outputPath(`${name}-geometry.json`),
    JSON.stringify(geometry, null, 2),
  );
  expect.soft(geometry.rootFont).toBe(32);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.scroll).toBeLessThanOrEqual(geometry.width + 1);
  for (const row of geometry.rows) {
    expect.soft(row.left, row.selector).toBeGreaterThanOrEqual(geometry.left);
    expect.soft(row.right, row.selector).toBeLessThanOrEqual(geometry.right);
    // Editable fields and the resource reading pane deliberately scroll.
    // Their end-of-content reachability is independently checked below.
    if (["INPUT", "TEXTAREA", "PRE"].includes(row.tag)) continue;
    if (row.width)
      expect
        .soft(row.scroll, `${row.selector} horizontal clipping`)
        .toBeLessThanOrEqual(row.width + 1);
    if (row.height)
      expect
        .soft(row.scrollHeight, `${row.selector} vertical clipping`)
        .toBeLessThanOrEqual(row.height + 1);
  }
}

async function focus(control) {
  await control.evaluate((element) =>
    element.scrollIntoView({ block: "center", behavior: "instant" }),
  );
  await control.focus();
  await expect(control).toBeFocused();
  expect(
    await control.evaluate((element) => {
      const rect = element.getBoundingClientRect();
      const hit = document.elementFromPoint(
        rect.left + rect.width / 2,
        rect.top + rect.height / 2,
      );
      return hit === element || element.contains(hit);
    }),
  ).toBe(true);
}

async function editableEnd(control, info, name) {
  await focus(control);
  await control.press("Control+Home");
  await control.press("Control+End");
  const end = await control.evaluate((element) => ({
    caret: element.selectionEnd,
    length: element.value.length,
    top: element.scrollTop,
    left: element.scrollLeft,
    width: element.clientWidth,
    scrollWidth: element.scrollWidth,
    height: element.clientHeight,
    scrollHeight: element.scrollHeight,
    paddingBottom: parseFloat(window.getComputedStyle(element).paddingBottom),
    fontSize: parseFloat(window.getComputedStyle(element).fontSize),
    lineHeight: parseFloat(window.getComputedStyle(element).lineHeight),
  }));
  writeFileSync(
    info.outputPath(`${name}-end.json`),
    JSON.stringify(end, null, 2),
  );
  expect(end.caret).toBe(end.length);
  if (await control.evaluate((element) => element.tagName === "TEXTAREA")) {
    // Native caret scrolling reveals the last glyph while leaving the lower
    // half-leading and padding below the viewport. That blank is not lost text.
    const trailingBlank =
      end.paddingBottom + Math.max(0, (end.lineHeight - end.fontSize) / 2);
    expect(end.top + end.height + trailingBlank + 2).toBeGreaterThanOrEqual(
      end.scrollHeight,
    );
  } else {
    expect(end.left + end.width + 2).toBeGreaterThanOrEqual(end.scrollWidth);
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    test(`resource long text200 ${width} ${theme}`, async ({ page }, info) => {
      test.setTimeout(60_000);
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, theme);
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.goto(resourceUrl);
      const root = page.locator(".resource-study-page");
      await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
      await expect(root.locator(".text-preview")).toHaveText(reading);
      await root.locator("textarea.notes-input").fill(reading);
      await measure(page, root, resourceText, info, "resource");
      const preview = root.locator(".text-preview");
      await preview.evaluate((element) =>
        element.scrollIntoView({ block: "center", behavior: "instant" }),
      );
      await preview.hover();
      await page.mouse.wheel(0, 100000);
      await expect
        .poll(() =>
          preview.evaluate((node) => node.scrollTop + node.clientHeight),
        )
        .toBeGreaterThanOrEqual(
          await preview.evaluate((node) => node.scrollHeight - 1),
        );
      const end = await preview.evaluate((element, marker) => {
        const text = element.firstChild;
        const start = text.textContent.lastIndexOf(marker);
        const box = element.getBoundingClientRect();
        // pre-wrap can hang a trailing blank outside a line box. Measure the
        // actual glyphs, not those invisible whitespace rectangles.
        return [...marker].flatMap((character, index) => {
          if (/\s/.test(character)) return [];
          const range = document.createRange();
          range.setStart(text, start + index);
          range.setEnd(text, start + index + 1);
          return [...range.getClientRects()].map((rect) => ({
            character,
            left: rect.left,
            right: rect.right,
            top: rect.top,
            bottom: rect.bottom,
            pane: {
              left: box.left,
              right: box.right,
              top: box.top,
              bottom: box.bottom,
            },
          }));
        });
      }, marker);
      writeFileSync(
        info.outputPath("reading-end.json"),
        JSON.stringify(end, null, 2),
      );
      for (const rect of end) {
        expect(rect.left).toBeGreaterThanOrEqual(rect.pane.left);
        expect(rect.right).toBeLessThanOrEqual(rect.pane.right);
        expect(rect.top).toBeGreaterThanOrEqual(rect.pane.top);
        expect(rect.bottom).toBeLessThanOrEqual(rect.pane.bottom);
      }
      await page.screenshot({
        path: info.outputPath("reading-end-viewport.png"),
        animations: "disabled",
      });
      await editableEnd(root.locator("textarea.notes-input"), info, "notes");
      await page.screenshot({
        path: info.outputPath("notes-end-viewport.png"),
        animations: "disabled",
      });
      await focus(root.locator(".note-save-btn"));
      await page.keyboard.press("Enter");
      await expect(root.locator(".panel-tip")).toContainText(/saved|保存/i);
      await expect(page.locator(".el-message")).toHaveCount(0);
      await focus(root.locator(".action-btn--primary"));
      await focus(root.locator(".action-btn--ghost").last());
      await root.locator(".workspace-hero").scrollIntoViewIfNeeded();
      await page.screenshot({
        path: info.outputPath("resource-hero-viewport.png"),
        animations: "disabled",
      });
      expect(state.fileReads).toBeGreaterThan(0);
      expect(state.writes).toEqual([]);
      expect(errors).toEqual([]);
    });

    test(`discussion long text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      test.setTimeout(60_000);
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, theme);
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.goto("/course/1/discussion");
      const root = page.locator(".discussion-page");
      await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
      await expect(root.locator(".comment-card")).toHaveCount(1);
      await root.locator("textarea.compose-input").fill(draft);
      await root.locator(".search-input input").fill(longTitle);
      await measure(page, root, discussionText, info, "discussion");
      await editableEnd(root.locator("textarea.compose-input"), info, "draft");
      await page.screenshot({
        path: info.outputPath("draft-end-viewport.png"),
        animations: "disabled",
      });
      await editableEnd(root.locator(".search-input input"), info, "search");
      await page.keyboard.press("Enter");
      await expect
        .poll(() => state.reads.some((read) => read.includes("keyword=")))
        .toBe(true);
      await focus(root.locator(".refresh-btn"));
      await page.keyboard.press("Enter");
      await expect(root.locator(".comment-body")).toHaveText(reading);
      await focus(root.locator(".page-btn").last());
      await page.keyboard.press("Enter");
      await expect(root.locator(".page-info")).toHaveText("2 / 2");
      await expect(root.locator("textarea.compose-input")).toHaveValue(draft);
      await focus(root.locator(".delete-btn"));
      await page.evaluate(() => (document.documentElement.style.fontSize = ""));
      await page.keyboard.press("Enter");
      const dialog = page.locator(".el-message-box");
      await expect(dialog).toBeVisible();
      await measure(
        page,
        dialog,
        [".el-message-box__title", ".el-button"],
        info,
        "confirmation",
      );
      await page.screenshot({
        path: info.outputPath("confirmation-text200-viewport.png"),
        animations: "disabled",
      });
      await focus(dialog.locator(".el-button").first());
      await page.keyboard.press("Enter");
      await expect(dialog).toHaveCount(0);
      await expect(root.locator(".comment-card")).toHaveCount(1);
      await root.locator(".comment-meta").scrollIntoViewIfNeeded();
      await page.screenshot({
        path: info.outputPath("discussion-comment-viewport.png"),
        animations: "disabled",
      });
      expect(state.writes).toEqual([]);
      expect(errors).toEqual([]);
    });
  }
