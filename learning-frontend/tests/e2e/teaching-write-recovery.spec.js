import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });
const teacher = {
  id: 9761,
  username: "synthetic-write-recovery",
  role: "TEACHER",
};
const records = [
  {
    requestKey: "11111111-1111-4111-8111-111111111111",
    operation: "COURSE_CREATE",
    payload: {
      title: "Pending course",
      description: "Synthetic original intent",
      tags: "tag",
    },
    fileMetadata: null,
    state: "UNCONFIRMED",
    resultKind: null,
    resultId: null,
    attempted: true,
  },
  {
    requestKey: "22222222-2222-4222-8222-222222222222",
    operation: "COURSE_CREATE_WITH_COVER",
    payload: { title: "Pending cover", description: "Synthetic", tags: "tag" },
    fileMetadata: {
      name: `合成原始封面 synthetic cover ${"longfilename".repeat(14)}.png`,
      type: "image/png",
      size: 17,
      lastModified: 12,
    },
    state: "UNCONFIRMED",
    resultKind: null,
    resultId: null,
    attempted: true,
  },
  {
    requestKey: "33333333-3333-4333-8333-333333333333",
    operation: "COURSE_CLONE",
    payload: { sourceCourseId: 31 },
    fileMetadata: null,
    state: "RESULT_DELETED",
    resultKind: "COURSE",
    resultId: 9903,
    attempted: false,
  },
  {
    requestKey: "44444444-4444-4444-8444-444444444444",
    operation: "COURSE_CREATE",
    payload: {
      title: "Confirmed course",
      description: "Synthetic",
      tags: "tag",
    },
    fileMetadata: null,
    state: "COMPLETED",
    resultKind: "COURSE",
    resultId: 9904,
    attempted: false,
  },
].map((record) => ({
  version: 1,
  actorId: String(teacher.id),
  createdAt: 1794104000000,
  rejection: null,
  ...record,
}));

for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    test(`recovery panel loading failure terminal keyboard text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 950 });
      await seedSession(page, teacher);
      await page.addInitScript(
        ({ theme, records, actorId }) => {
          localStorage.setItem("app-theme", theme);
          localStorage.setItem("locale", theme === "dark" ? "en-US" : "zh-CN");
          const key = `learning_teaching_writes:v1:${actorId}`;
          if (sessionStorage.getItem(key) === null)
            sessionStorage.setItem(
              key,
              JSON.stringify({ version: 1, records }),
            );
        },
        { theme, records, actorId: teacher.id },
      );
      await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
      await page.route("**/ws/**", (route) => route.abort());
      const calls = [];
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      let release;
      const gate = new Promise((done) => {
        release = done;
      });
      let first = true;
      await page.route("**/api/**", async (route) => {
        const path = new URL(route.request().url()).pathname;
        const method = route.request().method();
        calls.push({ path, method });
        if (method !== "GET")
          throw new Error(`Unexpected automatic mutation ${method} ${path}`);
        if (path === "/api/auth/profile" || path === "/api/auth/me")
          return fulfillApi(route, teacher);
        if (path.includes(records[0].requestKey)) {
          if (first) {
            first = false;
            await gate;
          }
          return fulfillApi(route, {
            requestKey: records[0].requestKey,
            state: "UNCONFIRMED",
          });
        }
        if (path.includes(records[1].requestKey))
          return route.fulfill({
            status: 500,
            contentType: "application/json",
            body: JSON.stringify({
              code: 500,
              msg: "Synthetic receipt query failure",
              data: null,
            }),
          });
        if (path === "/api/courses/teaching")
          return fulfillApi(route, [
            {
              id: 31,
              title: "Synthetic course",
              teacherId: teacher.id,
              status: 1,
              sectionCount: 0,
              enrollCount: 0,
            },
          ]);
        return fulfillApi(route, []);
      });
      await page.goto("/teach/courses");
      const panel = page.getByTestId("teaching-write-recovery");
      await expect(panel).toBeVisible();
      await expect(
        panel.locator(`[data-request-key="${records[0].requestKey}"]`),
      ).toHaveAttribute("aria-busy", "true");
      release();
      await expect(
        panel.locator(
          `[data-request-key="${records[1].requestKey}"] [role="alert"]`,
        ),
      ).toBeVisible();
      await expect(panel.locator('[data-result-id="9903"]')).toBeVisible();
      await expect(panel.locator('[data-result-id="9904"]')).toBeVisible();
      await page.evaluate(() => document.fonts.ready);
      const normal = await panel
        .locator("h2, p, strong, button, label, input")
        .evaluateAll((nodes) =>
          nodes.map((node) =>
            parseFloat(window.getComputedStyle(node).fontSize),
          ),
        );
      await page.screenshot({
        path: info.outputPath("normal.png"),
        fullPage: true,
      });
      const beforeReload = calls.length;
      await page.reload();
      await expect(
        panel.locator(
          `[data-request-key="${records[1].requestKey}"] [role="alert"]`,
        ),
      ).toBeVisible();
      expect(
        calls.slice(beforeReload).every((call) => call.method === "GET"),
      ).toBe(true);
      await page.addStyleTag({
        content: "html { font-size: 200% !important; }",
      });
      await page.evaluate(() => document.fonts.ready);
      const enlarged = await panel
        .locator("h2, p, strong, button, label, input")
        .evaluateAll((nodes) =>
          nodes.map((node) =>
            parseFloat(window.getComputedStyle(node).fontSize),
          ),
        );
      expect(enlarged).toHaveLength(normal.length);
      enlarged.forEach((font, index) =>
        expect(font).toBeGreaterThanOrEqual(normal[index] * 1.99),
      );
      const bounds = await panel.evaluate((node) => {
        const panel = node.getBoundingClientRect();
        const rows = [...node.querySelectorAll("article, button, input, label")]
          .filter((item) => item.getClientRects().length)
          .map((item) => {
            const rect = item.getBoundingClientRect();
            return {
              tag: item.tagName,
              left: rect.left,
              right: rect.right,
              width: rect.width,
              scroll: item.scrollWidth,
              client: item.clientWidth,
            };
          });
        return {
          viewport: window.innerWidth,
          documentWidth: document.documentElement.scrollWidth,
          panel: { left: panel.left, right: panel.right },
          rows,
        };
      });
      expect(bounds.documentWidth).toBeLessThanOrEqual(width + 2);
      expect(bounds.panel.left).toBeGreaterThanOrEqual(-1);
      expect(bounds.panel.right).toBeLessThanOrEqual(width + 1);
      for (const row of bounds.rows) {
        expect(row.left).toBeGreaterThanOrEqual(bounds.panel.left - 1);
        expect(row.right).toBeLessThanOrEqual(bounds.panel.right + 1);
        expect(row.scroll).toBeLessThanOrEqual(row.client + 2);
      }
      let focus = null;
      for (let tabs = 0; tabs < 80; tabs++) {
        await page.keyboard.press("Tab");
        focus = await page.evaluate(() => {
          const active = document.activeElement;
          if (
            active?.tagName !== "BUTTON" ||
            !active.closest('[data-testid="teaching-write-recovery"]')
          )
            return null;
          const rect = active.getBoundingClientRect();
          const x = rect.left + rect.width / 2,
            y = rect.top + rect.height / 2;
          return {
            x,
            y,
            viewport: window.innerHeight,
            hit: active.contains(document.elementFromPoint(x, y)),
            text: active.textContent,
          };
        });
        if (focus) break;
      }
      expect(focus).not.toBeNull();
      expect(focus.hit).toBe(true);
      expect(focus.y).toBeGreaterThan(0);
      expect(focus.y).toBeLessThan(focus.viewport);
      const queries = calls.filter((call) =>
        call.path.includes("/teaching-writes/"),
      ).length;
      await page.keyboard.press("Enter");
      await expect
        .poll(
          () =>
            calls.filter((call) => call.path.includes("/teaching-writes/"))
              .length,
        )
        .toBe(queries + 1);
      await expect(
        panel.locator(`[data-request-key="${records[0].requestKey}"]`),
      ).toHaveAttribute("aria-busy", "false");
      expect(
        await page.evaluate(
          () =>
            document.activeElement?.closest(
              '[data-testid="teaching-write-recovery"]',
            ) !== null,
        ),
      ).toBe(true);
      let fileButtonFocused = false;
      for (let tabs = 0; tabs < 12; tabs++) {
        await page.keyboard.press("Tab");
        fileButtonFocused = await page.evaluate(
          () => document.activeElement?.matches(".write-file button") === true,
        );
        if (fileButtonFocused) break;
      }
      expect(fileButtonFocused).toBe(true);
      const choosing = page.waitForEvent("filechooser");
      await page.keyboard.press("Enter");
      const chooser = await choosing;
      expect(chooser.isMultiple()).toBe(false);
      await chooser.setFiles([]);
      expect(calls.every((call) => call.method === "GET")).toBe(true);
      expect(errors).toEqual([]);
      await page.screenshot({
        path: info.outputPath("text200-keyboard.png"),
        fullPage: true,
      });
      writeFileSync(
        info.outputPath("measurements.json"),
        JSON.stringify(
          {
            scope:
              "mock Chromium, current-tab reload, natural Tab/Enter, actual root font200",
            normal,
            enlarged,
            bounds,
            focus,
            calls,
            errors,
          },
          null,
          2,
        ),
      );
    });
  }
}

// These two representative cases supplement the existing six text/theme cases.
for (const [width, theme] of [
  [390, "light"],
  [1440, "dark"],
]) {
  test(`forced recovery panel keyboard ${width} ${theme}`, async ({
    page,
  }, info) => {
    await page.setViewportSize({ width, height: 950 });
    await seedSession(page, teacher);
    await page.addInitScript(
      ({ theme, records, actorId }) => {
        localStorage.setItem("app-theme", theme);
        localStorage.setItem("locale", theme === "dark" ? "en-US" : "zh-CN");
        sessionStorage.setItem(
          `learning_teaching_writes:v1:${actorId}`,
          JSON.stringify({ version: 1, records }),
        );
      },
      { theme, records, actorId: teacher.id },
    );
    await page.emulateMedia({
      forcedColors: "active",
      reducedMotion: "reduce",
      colorScheme: theme,
    });
    await page.route("**/ws/**", (route) => route.abort());
    const calls = [];
    const pageErrors = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));
    await page.route("**/api/**", async (route) => {
      const path = new URL(route.request().url()).pathname;
      const method = route.request().method();
      calls.push({ path, method });
      if (method !== "GET")
        throw new Error(
          `Unexpected forced recovery mutation ${method} ${path}`,
        );
      if (path === "/api/auth/profile" || path === "/api/auth/me")
        return fulfillApi(route, teacher);
      if (path.includes(records[0].requestKey))
        return fulfillApi(route, {
          requestKey: records[0].requestKey,
          state: "UNCONFIRMED",
        });
      if (path.includes(records[1].requestKey))
        return route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            code: 503,
            msg: "Synthetic receipt unavailable",
            data: null,
          }),
        });
      if (path === "/api/courses/teaching")
        return fulfillApi(route, [
          {
            id: 31,
            title: "Synthetic course",
            teacherId: teacher.id,
            status: 1,
            sectionCount: 0,
            enrollCount: 0,
          },
        ]);
      return fulfillApi(route, []);
    });
    await page.goto("/teach/courses");
    const panel = page.getByTestId("teaching-write-recovery");
    await expect(panel).toBeVisible();
    await expect(
      panel.locator(
        `[data-request-key="${records[1].requestKey}"] [role="alert"]`,
      ),
    ).toBeVisible();
    await expect(panel.locator('[data-result-id="9903"]')).toBeVisible();
    await expect(panel.locator('[data-result-id="9904"]')).toBeVisible();
    const states = await panel.locator("article").evaluateAll((nodes) =>
      nodes.map((node) => {
        const status = node.querySelector('[role="status"]');
        const result = node.querySelector("[data-result-id]");
        const style = status ? window.getComputedStyle(status) : null;
        return {
          key: node.dataset.requestKey,
          state: node.dataset.state,
          text: status?.textContent.trim(),
          resultId: result?.dataset.resultId || null,
          color: style?.color,
          font: parseFloat(style?.fontSize || "0"),
          scroll: status?.scrollWidth,
          client: status?.clientWidth,
        };
      }),
    );
    expect(states.map((state) => state.state)).toEqual([
      "UNCONFIRMED",
      "UNCONFIRMED",
      "RESULT_DELETED",
      "COMPLETED",
    ]);
    expect(states[0].text).toMatch(
      theme === "dark" ? /not yet confirmed/i : /尚未确认/,
    );
    expect(states[2].text).toMatch(theme === "dark" ? /deleted/i : /已删除/);
    expect(states[3].text).toMatch(
      theme === "dark" ? /creation confirmed/i : /创建已确认/,
    );
    for (const state of states) {
      expect(state.text.length).toBeGreaterThan(8);
      expect(state.font).toBeGreaterThanOrEqual(14);
      expect(state.color).not.toBe("transparent");
      expect(state.color).not.toBe("rgba(0, 0, 0, 0)");
      expect(state.scroll).toBeLessThanOrEqual(state.client + 2);
    }
    const readFocus = () =>
      page.evaluate(() => {
        const active = document.activeElement;
        if (
          active?.tagName !== "BUTTON" ||
          !active.closest('[data-testid="teaching-write-recovery"]')
        )
          return null;
        const rect = active.getBoundingClientRect();
        const x = rect.left + rect.width / 2,
          y = rect.top + rect.height / 2;
        const style = window.getComputedStyle(active);
        const probe = document.createElement("span");
        probe.style.cssText =
          "position:fixed;pointer-events:none;outline:2px solid Highlight";
        document.body.append(probe);
        const highlight = window.getComputedStyle(probe).outlineColor;
        probe.remove();
        return {
          key: active.closest("[data-request-key]")?.dataset.requestKey,
          fileButton: active.matches(".write-file button"),
          x,
          y,
          height: rect.height,
          viewport: window.innerHeight,
          hit: active.contains(document.elementFromPoint(x, y)),
          outlineWidth: parseFloat(style.outlineWidth),
          outlineStyle: style.outlineStyle,
          outlineColor: style.outlineColor,
          highlight,
          focusedVisible: active.matches(":focus-visible"),
          forced: window.matchMedia("(forced-colors: active)").matches,
          text: active.textContent.trim(),
        };
      });
    const assertVisibleFocus = (focus) => {
      expect(focus).not.toBeNull();
      expect(focus.forced).toBe(true);
      expect(focus.focusedVisible).toBe(true);
      expect(focus.outlineWidth).toBeGreaterThanOrEqual(2);
      expect(focus.outlineStyle).toBe("solid");
      expect(focus.outlineColor).toBe(focus.highlight);
      expect(focus.outlineColor).not.toBe("transparent");
      expect(focus.outlineColor).not.toBe("rgba(0, 0, 0, 0)");
      expect(focus.hit).toBe(true);
      expect(focus.y).toBeGreaterThan(0);
      expect(focus.y).toBeLessThan(focus.viewport);
      expect(focus.height).toBeGreaterThanOrEqual(44);
    };
    let checkFocus = null;
    for (let tabs = 0; tabs < 80; tabs++) {
      await page.keyboard.press("Tab");
      checkFocus = await readFocus();
      if (checkFocus) break;
    }
    assertVisibleFocus(checkFocus);
    expect(checkFocus.key).toBe(records[0].requestKey);
    await page.screenshot({ path: info.outputPath("forced-check-focus.png") });
    const queries = calls.filter((call) =>
      call.path.includes("/teaching-writes/"),
    ).length;
    await page.keyboard.press("Enter");
    await expect
      .poll(
        () =>
          calls.filter((call) => call.path.includes("/teaching-writes/"))
            .length,
      )
      .toBe(queries + 1);
    await expect(
      panel.locator(`[data-request-key="${records[0].requestKey}"]`),
    ).toHaveAttribute("aria-busy", "false");
    const afterCheck = await readFocus();
    assertVisibleFocus(afterCheck);
    expect(afterCheck.key).toBe(records[0].requestKey);
    let fileFocus = null;
    for (let tabs = 0; tabs < 12; tabs++) {
      await page.keyboard.press("Tab");
      fileFocus = await readFocus();
      if (fileFocus?.fileButton) break;
    }
    assertVisibleFocus(fileFocus);
    expect(fileFocus.fileButton).toBe(true);
    expect(fileFocus.key).toBe(records[1].requestKey);
    await page.screenshot({ path: info.outputPath("forced-file-focus.png") });
    const choosing = page.waitForEvent("filechooser");
    await page.keyboard.press("Enter");
    const chooser = await choosing;
    expect(chooser.isMultiple()).toBe(false);
    await chooser.setFiles([]);
    const afterFileCancel = await readFocus();
    assertVisibleFocus(afterFileCancel);
    expect(afterFileCancel.fileButton).toBe(true);
    expect(
      calls.filter((call) => call.path.includes("/teaching-writes/")),
    ).toHaveLength(3);
    expect(calls.every((call) => call.method === "GET")).toBe(true);
    expect(pageErrors).toEqual([]);
    await page.screenshot({
      path: info.outputPath("forced-panel.png"),
      fullPage: true,
    });
    writeFileSync(
      info.outputPath("forced-measurements.json"),
      JSON.stringify(
        {
          scope:
            "mock Chromium forced colors; natural Tab/Enter and cancelled native file chooser; no helper focus or scroll",
          width,
          theme,
          states,
          checkFocus,
          afterCheck,
          fileFocus,
          afterFileCancel,
          calls,
          pageErrors,
        },
        null,
        2,
      ),
    );
  });
}
