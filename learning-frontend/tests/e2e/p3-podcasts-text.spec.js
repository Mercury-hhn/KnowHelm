import { Buffer } from "node:buffer";
import { writeFileSync } from "node:fs";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = { id: 2, username: "student01", role: "STUDENT" };
const longTitle =
  "合成跨学科课程 Interdisciplinary evidence review with a long audio title ".repeat(
    2,
  );
const longBody =
  "合成长正文验证放大后依然完整可读。 Synthetic review text preserves every meaningful detail. ".repeat(
    8,
  );
const endMarker = "合成全文终点 END OF SYNTHETIC SCRIPT";
const tracks = [
  {
    id: 11,
    title: longTitle,
    status: "mystery_status",
    scriptPreview: longBody,
  },
  {
    id: 12,
    title: "Ready review",
    status: "completed",
    audioUrl: "/files/podcast-synthetic.wav",
    durationSeconds: 90,
  },
];
// The fixture is local PCM silence, never a speech provider or stored user audio.
const audio = Buffer.alloc(16044);
audio.write("RIFF", 0);
audio.writeUInt32LE(16036, 4);
audio.write("WAVEfmt ", 8);
audio.writeUInt32LE(16, 16);
audio.writeUInt16LE(1, 20);
audio.writeUInt16LE(1, 22);
audio.writeUInt32LE(8000, 24);
audio.writeUInt32LE(16000, 28);
audio.writeUInt16LE(2, 32);
audio.writeUInt16LE(16, 34);
audio.write("data", 36);
audio.writeUInt32LE(16000, 40);

const sharedText = [
  ".student-course-context__eyebrow",
  ".student-course-context__title",
  ".student-course-context__description",
  ".student-course-context__name",
  ".student-course-context__hint",
  ".student-course-context__action",
  ".student-metric-rail__label",
  ".student-metric-rail__value",
  ".student-metric-rail__hint",
  ".workspace-action--primary",
  ".focus-card__label",
  ".focus-card__copy strong",
  ".focus-card__copy p",
  ".focus-card__btn",
];
const cardText = [
  ".podcast-title",
  ".podcast-head .el-tag",
  ".podcast-meta",
  ".podcast-summary",
  ".podcast-player-empty strong",
  ".podcast-player-empty p",
  ".detail-btn",
  ".play-btn",
];
const detailText = [
  ".el-dialog__title",
  ".detail-title",
  ".detail-meta .el-tag",
  ".detail-meta > span:not(.el-tag)",
  ".detail-hint",
  ".podcast-player-empty strong",
  ".podcast-player-empty p",
  ".detail-script",
  ".evidence-cards__label",
  ".evidence-cards__empty strong",
  ".evidence-cards__empty p",
  ".podcasts-detail-footer__cancel",
  ".podcasts-detail-footer__delete",
  ".podcasts-detail-footer__play",
];
const formText = [
  ".el-dialog__title",
  ".podcasts-generate-lead__eyebrow",
  ".podcasts-generate-lead__desc",
  ".el-form-item__label",
  ".el-select__selected-item:not(.is-hidden)",
  ".el-input__inner",
  ".el-textarea__inner",
  ".el-input__count-inner",
  ".el-textarea .el-input__count",
  ".podcasts-generate-form__hint",
  ".podcasts-generate-form__draft",
  ".podcasts-generate-hint",
  ".podcasts-generate-footer__cancel",
  ".podcasts-generate-footer__submit",
];

async function setup(page, theme, options = {}) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "en-US");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const state = {
    listStatus: options.listStatus || 200,
    detailStatus: options.detailStatus || 200,
    holdList: options.holdList || false,
    holdDetail: options.holdDetail || false,
    empty: options.empty || false,
    listCalls: 0,
    detailCalls: 0,
    audioCalls: 0,
    audioStatus: 403,
    authorized: false,
    writes: [],
  };
  const detail = {
    id: 11,
    title: longTitle,
    script: `${longBody}\n${longBody}\n${endMarker}`,
    status: "script_only",
  };
  await page.route("**/files/podcast-synthetic.wav", async (route) => {
    state.audioCalls++;
    state.authorized = !!route
      .request()
      .headers()
      .authorization?.startsWith("Bearer ");
    if (state.audioStatus !== 200)
      return fulfillApi(route, null, state.audioStatus);
    return route.fulfill({
      status: 200,
      contentType: "audio/wav",
      body: audio,
    });
  });
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (request.method() !== "GET") {
      state.writes.push({ method: request.method(), path });
      return route.abort();
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    if (path === "/api/enrollments")
      return fulfillApi(route, [
        { id: 1, title: longTitle },
        { id: 2, title: "Course B" },
      ]);
    if (path === "/api/podcast/list") {
      state.listCalls++;
      if (state.holdList) {
        state.releaseList = () => fulfillApi(route, tracks);
        return;
      }
      return fulfillApi(
        route,
        state.listStatus === 200 ? (state.empty ? [] : tracks) : null,
        state.listStatus,
      );
    }
    if (/^\/api\/podcast\/\d+$/.test(path)) {
      state.detailCalls++;
      if (state.holdDetail) {
        state.releaseDetail = () => fulfillApi(route, detail);
        return;
      }
      return fulfillApi(
        route,
        state.detailStatus === 200 ? detail : null,
        state.detailStatus,
      );
    }
    return fulfillApi(route, []);
  });
  return state;
}

async function measure(page, root, selectors, info, name) {
  const sizes = async () =>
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
  await page.screenshot({
    path: info.outputPath(`${name}-text200.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect.soft(geometry.rootFont).toBe(32);
  expect.soft(geometry.document).toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.scroll).toBeLessThanOrEqual(geometry.width + 1);
  for (const row of geometry.rows) {
    expect.soft(row.left, row.selector).toBeGreaterThanOrEqual(geometry.left);
    expect.soft(row.right, row.selector).toBeLessThanOrEqual(geometry.right);
    // Inputs intentionally scroll editable values; their font and keyboard
    // reachability are checked separately, not confused with static clipping.
    if (row.tag === "INPUT" || row.tag === "TEXTAREA") continue;
    if (row.width)
      expect
        .soft(row.scroll, `${row.selector} horizontal text clipping`)
        .toBeLessThanOrEqual(row.width + 1);
    if (row.height)
      expect
        .soft(row.scrollHeight, `${row.selector} vertical text clipping`)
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

async function contrast(root, selectors, info, name) {
  const rows = await root.evaluate((element, selectors) => {
    const rgba = (value) => {
      const numbers = value.match(/[\d.]+/g).map(Number);
      return [...numbers.slice(0, 3), numbers[3] ?? 1];
    };
    const blend = (a, b) => [
      ...a.slice(0, 3).map((n, index) => n * a[3] + b[index] * (1 - a[3])),
      1,
    ];
    const lum = (color) =>
      color
        .slice(0, 3)
        .map((n) => {
          n /= 255;
          return n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4;
        })
        .reduce(
          (sum, n, index) => sum + n * [0.2126, 0.7152, 0.0722][index],
          0,
        );
    return selectors.flatMap((selector) =>
      [...element.querySelectorAll(selector)]
        .filter(
          (node) =>
            node.getClientRects().length &&
            (node.textContent.trim() || node.value) &&
            !node.closest(".is-disabled"),
        )
        .map((node) => {
          const parents = [];
          for (let p = node; p; p = p.parentElement) parents.unshift(p);
          let background = [255, 255, 255, 1];
          let images = [];
          for (const p of parents) {
            const style = window.getComputedStyle(p);
            const color = rgba(style.backgroundColor);
            if (color[3] === 1) images = [];
            if (style.backgroundImage !== "none")
              images.push(style.backgroundImage);
            background = blend(color, background);
          }
          if (images.length) throw new Error(`Unresolved surface ${selector}`);
          const foreground = blend(
            rgba(window.getComputedStyle(node).color),
            background,
          );
          const a = lum(foreground),
            b = lum(background);
          return {
            selector,
            foreground,
            background,
            ratio: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
          };
        }),
    );
  }, selectors);
  writeFileSync(
    info.outputPath(`${name}-contrast.json`),
    JSON.stringify(rows, null, 2),
  );
  expect(rows.length).toBeGreaterThan(0);
  for (const row of rows)
    expect.soft(row.ratio, row.selector).toBeGreaterThanOrEqual(4.5);
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    for (const mode of ["ready", "loading", "empty", "403", "500"])
      test(`podcasts list ${mode} text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        test.setTimeout(60_000);
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme, {
          empty: mode === "empty",
          holdList: mode === "loading",
          listStatus: Number(mode) || 200,
        });
        const errors = [];
        page.on("pageerror", (error) => errors.push(error.message));
        await page.goto("/podcasts?courseId=1");
        const root = page.locator(".podcasts-page");
        await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
        let selectors = [...sharedText];
        if (mode === "ready") {
          await expect(root.locator(".podcast-card")).toHaveCount(2);
          // The existing course-prefill notification expires naturally.
          // Measure the persistent page after this temporary overlay closes.
          await expect(page.locator(".el-message")).toHaveCount(0);
          selectors.push(...cardText);
        } else if (mode === "loading") {
          await expect(root.locator(".skeleton-card")).toHaveCount(4);
          await expect(root.locator(".empty-state")).toHaveCount(0);
        } else if (mode === "empty") {
          selectors.push(
            ".empty-state h3",
            ".empty-state p",
            ".empty-state__action",
          );
        } else {
          selectors.push(
            ".content-error strong",
            ".content-error p",
            ".content-error button",
          );
          await expect(root.locator(".empty-state")).toHaveCount(0);
          await expect(root.locator(".student-metric-rail")).toContainText(
            "--",
          );
        }
        await measure(page, root, selectors, info, "list");
        if (mode === "ready") {
          await contrast(root, cardText, info, "list");
          await root
            .locator(".podcast-card")
            .first()
            .screenshot({
              path: info.outputPath("card-text200.png"),
              animations: "disabled",
            });
          const heading = root.locator(".podcast-head").first();
          await heading.evaluate((node) =>
            node.scrollIntoView({ block: "center", behavior: "instant" }),
          );
          const visibility = await heading.evaluate((node) => {
            const rect = node.getBoundingClientRect();
            return {
              top: rect.top,
              bottom: rect.bottom,
              height: rect.height,
              hits: [0.05, 0.5, 0.95].map((ratio) => {
                const hit = document.elementFromPoint(
                  rect.left + rect.width / 2,
                  rect.top + rect.height * ratio,
                );
                return {
                  ratio,
                  reachable: node === hit || node.contains(hit),
                  hit: hit?.className,
                };
              }),
            };
          });
          writeFileSync(
            info.outputPath("card-heading-visibility.json"),
            JSON.stringify(visibility, null, 2),
          );
          for (const hit of visibility.hits)
            expect.soft(hit.reachable, String(hit.hit)).toBe(true);
          await page.screenshot({
            path: info.outputPath("card-heading-viewport.png"),
            animations: "disabled",
          });
          await heading.screenshot({
            path: info.outputPath("card-heading-text200.png"),
            animations: "disabled",
          });
        } else if (mode === "loading") {
          expect(state.releaseList).toBeDefined();
          await state.releaseList();
          await expect(root.locator(".podcast-card")).toHaveCount(2);
        } else if (mode === "403" || mode === "500") {
          state.listStatus = 200;
          await focus(root.locator(".content-error button"));
          await page.keyboard.press("Enter");
          await expect(root.locator(".podcast-card")).toHaveCount(2);
          expect(state.listCalls).toBe(2);
        } else {
          await focus(root.locator(".empty-state__action"));
          await page.keyboard.press("Enter");
          await expect(page.locator(".podcasts-generate-dialog")).toBeVisible();
        }
        expect(state.audioCalls).toBe(0);
        expect(state.writes).toEqual([]);
        expect(errors).toEqual([]);
      });

    for (const mode of ["ready", "loading", "403", "500"])
      test(`podcasts detail ${mode} text200 ${width} ${theme}`, async ({
        page,
      }, info) => {
        test.setTimeout(60_000);
        await page.setViewportSize({ width, height: 1000 });
        const state = await setup(page, theme, {
          detailStatus: Number(mode) || 200,
          holdDetail: mode === "loading",
        });
        await page.goto("/podcasts?courseId=1");
        await focus(page.locator(".podcast-actions .detail-btn").first());
        await page.keyboard.press("Enter");
        const dialog = page.getByRole("dialog").filter({ visible: true });
        if (mode === "ready") {
          await measure(page, dialog, detailText, info, "detail");
        } else {
          const text =
            mode === "loading"
              ? [".detail-loading"]
              : [".content-error strong", ".content-error button"];
          await measure(
            page,
            dialog,
            [".el-dialog__title", ...text, ".podcasts-detail-footer__cancel"],
            info,
            `detail-${mode}`,
          );
          await expect(dialog.locator(".detail-script")).toHaveCount(0);
          if (mode === "loading") {
            expect(state.releaseDetail).toBeDefined();
            await state.releaseDetail();
          } else {
            state.detailStatus = 200;
            await focus(dialog.locator(".content-error button"));
            await page.keyboard.press("Enter");
            expect(state.detailCalls).toBe(2);
          }
        }
        const script = dialog.locator(".detail-script");
        await expect(script).toContainText(endMarker);
        await script.evaluate((node) =>
          node.scrollIntoView({ block: "end", behavior: "instant" }),
        );
        const end = await script.evaluate((node) => {
          const text = [...node.childNodes].find(
            (child) =>
              child.nodeType === window.Node.TEXT_NODE &&
              child.textContent.includes("END OF SYNTHETIC SCRIPT"),
          );
          const range = document.createRange();
          range.setStart(
            text,
            text.textContent.indexOf("END OF SYNTHETIC SCRIPT"),
          );
          range.setEnd(text, text.textContent.length);
          const rect = range.getBoundingClientRect();
          return {
            top: rect.top,
            bottom: rect.bottom,
            height: window.innerHeight,
          };
        });
        expect(end.top).toBeGreaterThanOrEqual(0);
        expect(end.bottom).toBeLessThanOrEqual(end.height);
        await page.screenshot({
          path: info.outputPath("detail-script-end.png"),
          animations: "disabled",
        });
        await contrast(dialog, detailText, info, "detail");
        await focus(dialog.locator(".podcasts-detail-footer__cancel"));
        await page.keyboard.press("Enter");
        await expect(dialog).not.toBeVisible();
        expect(state.writes).toEqual([]);
        expect(state.audioCalls).toBe(0);
      });

    test(`podcasts form and dropdown text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      test.setTimeout(60_000);
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, theme);
      await page.goto("/podcasts?courseId=1");
      await focus(page.locator(".workspace-action--primary"));
      await page.keyboard.press("Enter");
      const dialog = page.locator(".podcasts-generate-dialog");
      await dialog
        .locator('input[maxlength="100"]')
        .fill(longTitle.slice(0, 100));
      await dialog.locator("textarea").fill(`${longBody}\n${endMarker}`);
      await measure(page, dialog, formText, info, "form");
      await contrast(dialog, formText, info, "form");
      const courseField = dialog.locator(".el-select");
      const formWidth = await dialog
        .locator(".el-dialog__body")
        .evaluate((node) => node.clientWidth - 32);
      expect(
        await courseField.evaluate((node) => node.clientWidth),
        "The enlarged course selector occupies a full form row",
      ).toBeGreaterThanOrEqual(formWidth - 1);
      for (const [name, selector] of [
        ["course-field", ".el-select"],
        ["form-lead", ".podcasts-generate-lead"],
        ["form-footer", ".podcasts-generate-footer"],
      ])
        await dialog.locator(selector).screenshot({
          path: info.outputPath(`${name}-text200.png`),
          animations: "disabled",
        });
      const textarea = dialog.locator("textarea");
      await focus(textarea);
      await page.keyboard.press("Control+Home");
      await page.keyboard.press("Control+End");
      writeFileSync(
        info.outputPath("textarea-keyboard.json"),
        JSON.stringify(
          await textarea.evaluate((node) => ({
            caret: node.selectionEnd,
            length: node.value.length,
            scroll: node.scrollTop,
            clientHeight: node.clientHeight,
            scrollHeight: node.scrollHeight,
            paddingBottom: window.getComputedStyle(node).paddingBottom,
          })),
          null,
          2,
        ),
      );
      await expect
        .poll(() =>
          textarea.evaluate(
            (node) =>
              node.scrollTop + node.clientHeight >=
              node.scrollHeight -
                parseFloat(window.getComputedStyle(node).paddingBottom) -
                2,
          ),
        )
        .toBe(true);
      const editing = await textarea.evaluate((node) => ({
        caret: node.selectionEnd,
        length: node.value.length,
        scroll: node.scrollTop,
        clientHeight: node.clientHeight,
        scrollHeight: node.scrollHeight,
        paddingBottom: parseFloat(window.getComputedStyle(node).paddingBottom),
      }));
      expect(editing.caret).toBe(editing.length);
      expect(editing.scroll + editing.clientHeight).toBeGreaterThanOrEqual(
        editing.scrollHeight - editing.paddingBottom - 2,
      );
      const combobox = dialog.getByRole("combobox");
      await combobox.evaluate((node) =>
        node
          .closest(".el-select")
          .scrollIntoView({ block: "center", behavior: "instant" }),
      );
      await combobox.focus();
      await expect(combobox).toBeFocused();
      await page.keyboard.press("Enter");
      const popup = page
        .locator(".el-select-dropdown")
        .filter({ visible: true });
      await measure(
        page,
        popup,
        [".el-select-dropdown__item"],
        info,
        "dropdown",
      );
      await contrast(popup, [".el-select-dropdown__item"], info, "dropdown");
      await page.keyboard.press("ArrowDown");
      await page.keyboard.press("Enter");
      await expect(
        dialog.locator(".el-select__selected-item:not(.is-hidden)"),
      ).toContainText("Course B");
      await expect(popup).not.toBeVisible();
      // Reset only the synthetic draft to its opening values before closing.
      await dialog.locator('input[maxlength="100"]').fill("");
      await dialog.locator("textarea").fill("");
      await combobox.focus();
      await page.keyboard.press("Enter");
      await page.keyboard.press("ArrowUp");
      await page.keyboard.press("Enter");
      await focus(dialog.locator(".podcasts-generate-footer__cancel"));
      await page.keyboard.press("Enter");
      await expect(dialog).not.toBeVisible();
      expect(state.writes).toEqual([]);
      expect(state.audioCalls).toBe(0);
    });

    test(`podcasts dropdown pointer text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, theme);
      await page.goto("/podcasts?courseId=1");
      await page.locator(".workspace-action--primary").click();
      await page
        .locator(".podcasts-generate-dialog .el-select__wrapper")
        .click();
      const popup = page
        .locator(".el-select-dropdown")
        .filter({ visible: true });
      await measure(
        page,
        popup,
        [".el-select-dropdown__item"],
        info,
        "dropdown",
      );
      await contrast(popup, [".el-select-dropdown__item"], info, "dropdown");
      await popup
        .getByRole("option", { name: "Course B", exact: true })
        .click();
      await expect(
        page.locator(
          ".podcasts-generate-dialog .el-select__selected-item:not(.is-hidden)",
        ),
      ).toContainText("Course B");
      expect(state.writes).toEqual([]);
    });

    test(`podcasts audio retry text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await setup(page, theme);
      await page.goto("/podcasts?courseId=1");
      const player = page.locator(".podcast-player-shell").nth(1);
      expect(state.audioCalls).toBe(0);
      await focus(player.locator("button"));
      await page.keyboard.press("Enter");
      await expect(player.locator("[role=alert]")).toBeVisible();
      await measure(
        page,
        player,
        ["[role=alert]", "button"],
        info,
        "audio-error",
      );
      expect(state.audioCalls).toBe(1);
      await expect(player.locator("audio")).toHaveCount(0);
      state.audioStatus = 200;
      await focus(player.locator("button"));
      await page.keyboard.press("Enter");
      await expect(player.locator("audio")).toHaveCount(1);
      expect(state.audioCalls).toBe(2);
      expect(state.authorized).toBe(true);
      expect(
        await player.locator("audio").evaluate((node) => node.autoplay),
      ).toBe(false);
      expect(state.writes).toEqual([]);
    });
  }
