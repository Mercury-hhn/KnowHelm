import { Buffer } from "node:buffer";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";
import { mkdirSync, writeFileSync } from "node:fs";

test.use({ serviceWorkers: "block" });
const folder = "D:/biyesheji/xuexitong/.local/teaching-core/podcasts-browser";
mkdirSync(folder, { recursive: true });
// One second of synthetic mono PCM silence; no external speech/media service.
const audioFixture = Buffer.alloc(16044);
audioFixture.write("RIFF", 0);
audioFixture.writeUInt32LE(16036, 4);
audioFixture.write("WAVEfmt ", 8);
audioFixture.writeUInt32LE(16, 16);
audioFixture.writeUInt16LE(1, 20);
audioFixture.writeUInt16LE(1, 22);
audioFixture.writeUInt32LE(8000, 24);
audioFixture.writeUInt32LE(16000, 28);
audioFixture.writeUInt16LE(2, 32);
audioFixture.writeUInt16LE(16, 34);
audioFixture.write("data", 36);
audioFixture.writeUInt32LE(16000, 40);
const tracks = [
  {
    id: 11,
    title: "Interdisciplinary evidence review — a long course audio title",
    status: "mystery_status",
    scriptPreview:
      "A synthetic review preview for verifying readable course audio.",
  },
  {
    id: 12,
    title: "Ready review",
    status: "completed",
    audioUrl: "/files/podcast-synthetic.wav",
    durationSeconds: 90,
  },
];
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    listStatus: options.listStatus || 200,
    detailStatus: options.detailStatus || 200,
    generateStatus: options.generateStatus || 200,
    generatePayload: options.generatePayload || {
      id: 13,
      status: "processing",
    },
    postCalls: [],
    deleteStatus: options.deleteStatus || 200,
    deleteCalls: 0,
    listCalls: 0,
    audioCalls: 0,
    audioStatus: options.audioStatus || 200,
    audioAuthorized: false,
    heldDraft: null,
  };
  await page.route("**/*", async (route) => {
    const req = route.request(),
      url = new URL(req.url()),
      p = url.pathname;
    if (p === "/files/podcast-synthetic.wav") {
      state.audioCalls++;
      if (state.audioStatus !== 200)
        return fulfillApi(route, null, state.audioStatus);
      state.audioAuthorized = !!req
        .headers()
        .authorization?.startsWith("Bearer ");
      return route.fulfill({
        status: 200,
        contentType: "audio/wav",
        body: audioFixture,
      });
    }
    if (!p.startsWith("/api/")) return route.continue();
    if (req.method() === "POST")
      state.postCalls.push({ path: p, body: req.postDataJSON() });
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (p === "/api/enrollments")
      return fulfillApi(route, [
        { id: 1, title: "Course A" },
        { id: 2, title: "Course B" },
      ]);
    if (p === "/api/podcast/list") {
      state.listCalls++;
      return fulfillApi(
        route,
        state.listStatus === 200 ? tracks : null,
        state.listStatus,
      );
    }
    if (/^\/api\/podcast\/\d+$/.test(p)) {
      if (req.method() === "DELETE") {
        state.deleteCalls++;
        return fulfillApi(route, null, state.deleteStatus);
      }
      return fulfillApi(
        route,
        state.detailStatus === 200
          ? {
              id: Number(p.split("/").at(-1)),
              title: "Verified detail",
              script: "Verified synthetic full script",
              status: "script_only",
            }
          : null,
        state.detailStatus,
      );
    }
    if (p === "/api/podcast/draft") {
      if (options.holdDraft) {
        state.heldDraft = route;
        return;
      }
      return fulfillApi(route, { script: "Synthetic AI draft" });
    }
    if (p === "/api/podcast/generate")
      return fulfillApi(
        route,
        state.generateStatus === 200 ? state.generatePayload : null,
        state.generateStatus,
      );
    return fulfillApi(route, []);
  });
  return state;
}
async function openGenerate(page) {
  await page.locator(".workspace-action--primary").click();
  await expect(page.locator(".podcasts-generate-dialog")).toBeVisible();
}
async function fillTitle(page, value = "Draft review") {
  await page
    .locator('.podcasts-generate-dialog input[maxlength="100"]')
    .fill(value);
}
async function noOverflow(page) {
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
}

test("podcast failure is unavailable and retry recovers without invented empty state", async ({
  page,
}) => {
  const state = await setup(page, { listStatus: 403 });
  await page.goto("/podcasts?courseId=1");
  await expect(page.locator(".content-error")).toBeVisible();
  await expect(page.locator(".empty-state")).toHaveCount(0);
  await expect(page.locator(".student-metric-rail")).toContainText("--");
  state.listStatus = 200;
  await page.locator(".content-error button").click();
  await expect(page.locator(".podcast-card")).toHaveCount(2);
  await expect(page.locator(".podcast-player-empty").first()).toContainText(
    "unavailable",
  );
});
test("detail failure has explicit retry and never substitutes the list card", async ({
  page,
}) => {
  const state = await setup(page, { detailStatus: 403 });
  await page.goto("/podcasts?courseId=1");
  await page.locator(".podcast-actions .detail-btn").first().click();
  await expect(page.locator(".el-dialog [role=alert]")).toContainText(
    "Failed to load audio details",
  );
  await expect(page.locator(".detail-script")).toHaveCount(0);
  state.detailStatus = 200;
  await page.locator(".el-dialog [role=alert] button").click();
  await expect(page.locator(".detail-script")).toContainText(
    "Verified synthetic full script",
  );
});
test("audio loads only after explicit keyboard action and carries authorization", async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto("/podcasts?courseId=1");
  await expect(page.locator(".podcast-card")).toHaveCount(2);
  expect(state.audioCalls).toBe(0);
  const listen = page.locator(".podcast-player-shell button");
  await listen.focus();
  await expect(listen).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page.locator("audio")).toHaveCount(1);
  await expect.poll(() => state.audioCalls).toBe(1);
  expect(state.audioAuthorized).toBe(true);
  expect(await page.locator("audio").evaluate((el) => el.autoplay)).toBe(false);
});
test("draft cancel keeps unsaved input and uncertain generation is not duplicated", async ({
  page,
}) => {
  const state = await setup(page, { generateStatus: 503 });
  await page.goto("/podcasts?courseId=1");
  await openGenerate(page);
  await fillTitle(page, "Keep my draft");
  await page.locator(".podcasts-generate-footer__cancel").click();
  await expect(page.locator(".el-message-box")).toBeVisible();
  await page.locator(".el-message-box__btns button").first().click();
  await expect(
    page.locator('.podcasts-generate-dialog input[maxlength="100"]'),
  ).toHaveValue("Keep my draft");
  await page.locator(".podcasts-generate-footer__submit").click();
  await expect(
    page.locator(".podcasts-generate-dialog [role=alert]"),
  ).toBeVisible();
  await expect(
    page.locator(".podcasts-generate-footer__submit"),
  ).toBeDisabled();
  expect(state.postCalls).toHaveLength(1);
});
test("audio load rejection shows an error and retries only on a new user action", async ({
  page,
}) => {
  const state = await setup(page, { audioStatus: 403 });
  await page.goto("/podcasts?courseId=1");
  await expect(page.locator(".podcast-card")).toHaveCount(2);
  await page.locator(".podcast-player-shell button").click();
  await expect(
    page.locator(".podcast-player-shell [role=alert]"),
  ).toContainText("No playable audio");
  await expect(page.locator("audio")).toHaveCount(0);
  expect(state.audioCalls).toBe(1);
  state.audioStatus = 200;
  await page.locator(".podcast-player-shell button").getByText("Retry").click();
  await expect(page.locator("audio")).toHaveCount(1);
  await expect(page.locator(".podcast-player-shell [role=alert]")).toHaveCount(
    0,
  );
  expect(state.audioCalls).toBe(2);
});

test("ambiguous delete is read back without automatically repeating the write", async ({
  page,
}) => {
  const state = await setup(page, { deleteStatus: 503 });
  await page.goto("/podcasts?courseId=1");
  await expect(page.locator(".podcast-card")).toHaveCount(2);
  await page.locator(".detail-btn--danger").first().click();
  await page.locator(".el-message-box__btns button").last().click();
  await expect.poll(() => state.listCalls).toBe(2);
  expect(state.deleteCalls).toBe(1);
  await expect(page.locator(".podcast-card")).toHaveCount(2);
});

for (const payload of [{ status: "processing" }, { id: 13 }])
  test(`generation success payload ${JSON.stringify(payload)} must confirm acceptance`, async ({
    page,
  }) => {
    const state = await setup(page, { generatePayload: payload });
    await page.goto("/podcasts?courseId=1");
    await openGenerate(page);
    await fillTitle(page, "Keep uncertain draft");
    await page.locator(".podcasts-generate-footer__submit").click();
    await expect(
      page.locator(".podcasts-generate-dialog [role=alert]"),
    ).toBeVisible();
    await expect(
      page.locator('.podcasts-generate-dialog input[maxlength="100"]'),
    ).toHaveValue("Keep uncertain draft");
    await expect(
      page.locator(".podcasts-generate-footer__submit"),
    ).toBeDisabled();
    expect(state.postCalls).toHaveLength(1);
  });

test("generation success payload with id and status closes only the accepted draft", async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto("/podcasts?courseId=1");
  await openGenerate(page);
  await fillTitle(page, "Accepted draft");
  await page.locator(".podcasts-generate-footer__submit").click();
  await expect(page.locator(".podcasts-generate-dialog")).not.toBeVisible();
  expect(state.postCalls).toHaveLength(1);
  await expect.poll(() => state.listCalls).toBe(2);
});

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`podcast rendering ${width} ${theme}`, async ({ page }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 1000 });
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await page.goto("/podcasts?courseId=1");
      await expect(page.locator(".podcast-card")).toHaveCount(2);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/list-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      await openGenerate(page);
      await fillTitle(page);
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/generate-${width}-${theme}.png`,
        fullPage: true,
        animations: "disabled",
      });
      expect(errors).toEqual([]);
    });
test("podcast 200 percent English text and reduced motion retain usable controls", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 768, height: 1100 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/podcasts?courseId=1");
  await expect(page.locator(".podcast-card")).toHaveCount(2);
  await page.evaluate(() => (document.documentElement.style.fontSize = "32px"));
  await noOverflow(page);
  await openGenerate(page);
  await fillTitle(page);
  await noOverflow(page);
  await page.screenshot({
    path: `${folder}/text200-reduced.png`,
    fullPage: true,
    animations: "disabled",
  });
});

test("podcast selected ordinary text and form controls meet contrast targets", async ({
  page,
}) => {
  await setup(page);
  const evidence = [];
  for (const theme of ["light", "dark"]) {
    await page.goto("/podcasts?courseId=1");
    await expect(page.locator(".podcast-card")).toHaveCount(2);
    await page.evaluate(
      (value) => (document.documentElement.dataset.theme = value),
      theme,
    );
    await openGenerate(page);
    await fillTitle(page);
    await page
      .locator(".podcasts-generate-dialog textarea")
      .fill("Synthetic guidance");
    await page.waitForTimeout(350);
    const values = await page.evaluate(() => {
      const rgba = (value) => {
        if (!/^rgba?\(/.test(value))
          throw new Error(`Unsupported contrast color: ${value}`);
        const numbers = value.match(/[\d.]+/g)?.map(Number) || [0, 0, 0];
        return [numbers[0], numbers[1], numbers[2], numbers[3] ?? 1];
      };
      const blend = (a, b) => [
        ...a.slice(0, 3).map((v, i) => v * a[3] + b[i] * (1 - a[3])),
        1,
      ];
      const bg = (element) => {
        let result = [255, 255, 255, 1];
        let unresolvedImages = [];
        const parents = [];
        for (let el = element; el; el = el.parentElement) parents.unshift(el);
        for (const el of parents) {
          const style = window.getComputedStyle(el);
          const color = rgba(style.backgroundColor);
          if (color[3] === 1) unresolvedImages = [];
          if (style.backgroundImage !== "none")
            unresolvedImages.push(style.backgroundImage);
          if (style.opacity !== "1")
            throw new Error("Unsupported ancestor opacity");
          result = blend(color, result);
        }
        if (unresolvedImages.length)
          throw new Error(
            `Contrast target has image/gradient background: ${element.className}`,
          );
        return result;
      };
      const lum = (color) =>
        color
          .slice(0, 3)
          .map((v) => {
            v /= 255;
            return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
          })
          .reduce((sum, v, i) => sum + v * [0.2126, 0.7152, 0.0722][i], 0);
      const ratio = (a, b) => {
        const x = lum(a),
          y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
      };

      const selectors = [
        ".podcast-title",
        ".podcast-head .el-tag",
        ".podcast-meta",
        ".podcast-summary",
        ".podcast-player-empty strong",
        ".podcast-player-empty p",
        ".detail-btn",
        ".play-btn",
        ".student-metric-rail__label",
        ".student-metric-rail__hint",
        ".student-metric-rail__value",
        ".podcasts-generate-lead__desc",
        ".podcasts-generate-form .el-form-item__label",
        ".podcasts-generate-form .el-select__selected-item",
        ".podcasts-generate-form .el-input__inner",
        ".podcasts-generate-form .el-textarea__inner",
        ".podcasts-generate-form__hint",
        ".podcasts-generate-hint",
        ".podcasts-generate-footer__cancel",
        ".podcasts-generate-footer__submit",
      ];
      return selectors.flatMap((selector) => {
        const elements = [...document.querySelectorAll(selector)].filter(
          (el) =>
            el.getClientRects().length &&
            (el.textContent.trim() || el.value) &&
            !el.closest('[aria-hidden="true"]'),
        );
        if (!elements.length)
          throw new Error(`Missing visible contrast target ${selector}`);
        return elements.map((el) => ({
          selector,
          ratio: ratio(
            blend(rgba(window.getComputedStyle(el).color), bg(el)),
            bg(el),
          ),
        }));
      });
    });
    evidence.push({ theme, values });
  }
  writeFileSync(
    `${folder}/contrast-final.json`,
    JSON.stringify(evidence, null, 2),
  );
  await test.info().attach("podcasts-contrast.json", {
    body: JSON.stringify(evidence, null, 2),
    contentType: "application/json",
  });
  expect(
    evidence.flatMap(({ theme, values }) =>
      values
        .filter((item) => item.ratio < 4.5)
        .map((item) => ({ theme, ...item })),
    ),
  ).toEqual([]);
});
