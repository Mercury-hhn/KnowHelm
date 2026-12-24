import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";
import { mkdirSync, writeFileSync } from "node:fs";
test.use({ serviceWorkers: "block" });
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/assistant-p3-browser";
mkdirSync(folder, { recursive: true });
const answer =
  'A synthetic explanation with **observable evidence** and <img src=x onerror="window.__unsafe=true"><script>window.__unsafe=true</script>.';
const initial = [
  {
    id: 801,
    courseId: 501,
    title:
      "Evidence review — a deliberately long cross-disciplinary discussion title",
    createdAt: "2026-10-30T10:00:00Z",
    messages: [
      {
        role: "user",
        content: "Review recorded observations",
        timestamp: "2026-10-30T10:00:00Z",
      },
      {
        role: "assistant",
        content: answer,
        timestamp: "2026-10-30T10:00:01Z",
        evidence: [
          {
            title: "Recorded resource",
            snippet: "Observable supporting material.",
            courseId: 501,
            sectionId: 41,
            resourceId: 62,
          },
          {
            title: "Unavailable citation",
            snippet: "Expired citation requires checking.",
            valid: false,
            invalidReason: "Citation unavailable",
          },
        ],
      },
    ],
  },
  {
    id: 802,
    courseId: 502,
    title: "Second private discussion",
    createdAt: "2026-10-29T10:00:00Z",
    messages: [
      {
        role: "assistant",
        content: "SESSION B ONLY",
        timestamp: "2026-10-29T10:00:00Z",
        evidence: [],
      },
    ],
  },
];
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  await page.addInitScript(() => {
    localStorage.setItem("locale", "en-US");
    localStorage.setItem("app-theme", "light");
  });
  const state = {
    calls: [],
    coursesStatus: options.coursesStatus || 200,
    sessionsStatus: 200,
    assetsStatus: options.assetsStatus || 200,
    memoriesStatus: options.memoriesStatus || 200,
    chatStatus: 200,
    chatHold: false,
    held: null,
    stops: [],
    chatCalls: 0,
    sessions: options.empty ? [] : JSON.parse(JSON.stringify(initial)),
    memories: [
      {
        id: 901,
        courseId: 501,
        scopeType: "course",
        status: "suggestion",
        content: "Practice with explicit evidence before conclusions.",
        createdAt: "2026-10-30T10:00:00Z",
        useCount: 0,
      },
    ],
    lastRequest: null,
    saveStatus: 200,
    saveHold: false,
    heldSave: null,
    saveEmpty: false,
    saves: [],
  };
  await page.route("**/*", async (route) => {
    const req = route.request(),
      url = new URL(req.url()),
      p = url.pathname,
      method = req.method();
    if (!p.startsWith("/api/")) return route.continue();
    state.calls.push({ path: p, method });
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (p === "/api/enrollments")
      return fulfillApi(
        route,
        [
          {
            id: 501,
            title:
              "Evidence-based interdisciplinary practice and recorded observations",
          },
          { id: 502, title: "Second course" },
        ],
        state.coursesStatus,
      );
    if (p === "/api/ai/assistant/sessions" && method === "GET")
      return fulfillApi(route, state.sessions, state.sessionsStatus);
    if (p === "/api/ai/assistant/sessions" && method === "POST") {
      const b = req.postDataJSON();
      const session = { id: 803, ...b, createdAt: "2026-10-31T10:00:00Z" };
      state.sessions.unshift(session);
      return fulfillApi(route, session);
    }
    if (/^\/api\/ai\/assistant\/sessions\/\d+$/.test(p)) {
      const id = Number(p.split("/").at(-1)),
        session = state.sessions.find((s) => s.id === id);
      if (method === "PUT") {
        Object.assign(session, req.postDataJSON());
        return fulfillApi(route, session);
      }
      return fulfillApi(route, session);
    }
    if (p === "/api/ai/assistant/chat") {
      state.chatCalls++;
      state.lastRequest = req.postDataJSON();
      if (state.chatHold) {
        state.held = route;
        return;
      }
      if (state.chatStatus !== 200)
        return route.fulfill({
          status: state.chatStatus,
          contentType: "application/json",
          body: JSON.stringify({
            code: state.chatStatus,
            msg: "Assistant capability disabled for this account",
          }),
        });
      return fulfillApi(route, {
        answer: "NEW SYNTHETIC ANSWER",
        evidence: [],
      });
    }
    if (p.endsWith("/stop")) {
      state.stops.push(p);
      return fulfillApi(route, null);
    }
    if (p.endsWith("/turns"))
      return fulfillApi(
        route,
        state.lastRequest
          ? [
              {
                id: 7001,
                requestId: state.lastRequest.turnId,
                status: "PERSISTED",
                answer: "NEW SYNTHETIC ANSWER",
              },
            ]
          : [],
      );
    if (/\/sessions\/\d+\/saved-assets$/.test(p) && method === "POST") {
      state.saves.push({
        body: req.postDataJSON(),
        key: req.headers()["idempotency-key"],
      });
      if (state.saveHold) {
        state.heldSave = route;
        return;
      }
      return fulfillApi(
        route,
        state.saveEmpty
          ? {}
          : {
              id: 9001,
              sourceSessionId: 801,
              sourceTurnId: 7001,
              kind: "NOTEBOOK",
              status: "SAVED",
              title: "Saved evidence",
              selectedText: "NEW SYNTHETIC ANSWER",
            },
        state.saveStatus,
      );
    }
    if (p === "/api/ai/assistant/saved-assets")
      return fulfillApi(route, [], state.assetsStatus);
    if (p === "/api/ai/assistant/memories" && method === "GET")
      return fulfillApi(
        route,
        state.memories.filter((m) =>
          url.searchParams.get("courseId")
            ? m.courseId === Number(url.searchParams.get("courseId"))
            : true,
        ),
        state.memoriesStatus,
      );
    if (p === "/api/ai/assistant/memories/901/confirm") {
      state.memories[0].status = "active";
      return fulfillApi(route, state.memories[0]);
    }
    if (p === "/api/ai/assistant/memories/901/status") {
      state.memories[0].status = req.postDataJSON().status;
      return fulfillApi(route, state.memories[0]);
    }
    if (p === "/api/ai/assistant/memories/901" && method === "DELETE") {
      state.memories = [];
      return fulfillApi(route, null);
    }
    return fulfillApi(route, []);
  });
  return state;
}
async function ready(page) {
  await page.goto("/assistant?session=801");
  await expect(page.locator(".message-text").first()).toBeVisible();
  await expect(page.locator(".assistant-memory-list")).toBeVisible();
}
async function theme(page, value) {
  await page.evaluate((value) => {
    localStorage.setItem("app-theme", value);
    window.dispatchEvent(
      new window.StorageEvent("storage", { key: "app-theme", newValue: value }),
    );
  }, value);
  await expect(page.locator("html")).toHaveAttribute("data-theme", value);
}
async function noOverflow(page) {
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
}
async function ask(page) {
  await page
    .locator(".composer-input textarea")
    .fill("Explain the next observation");
  await page.locator(".composer-send").click();
}
for (const width of [390, 768, 1440])
  for (const mode of ["light", "dark"])
    test(`Assistant rendering ${width} ${mode}`, async ({ page }) => {
      const state = await setup(page);
      await page.setViewportSize({ width, height: 1000 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      await ready(page);
      await theme(page, mode);
      await noOverflow(page);
      await expect(page.locator(".evidence-cards__item")).toHaveCount(2);
      await expect(page.locator(".is-invalid")).toContainText(
        "Citation unavailable",
      );
      expect(await page.evaluate(() => Boolean(window.__unsafe))).toBe(false);
      await page.screenshot({
        path: `${folder}/assistant-${width}-${mode}.png`,
        fullPage: true,
        animations: "disabled",
      });
      state.sessions = [];
      await page.goto("/assistant");
      await expect(page.locator(".assistant-empty")).toBeVisible();
      await theme(page, mode);
      await noOverflow(page);
      await page.screenshot({
        path: `${folder}/assistant-empty-${width}-${mode}.png`,
        fullPage: true,
        animations: "disabled",
      });
    });
test("Assistant course failure is explicit and retries through GET", async ({
  page,
}) => {
  const state = await setup(page, { empty: true, coursesStatus: 403 });
  await page.goto("/assistant");
  const alert = page.locator(".assistant-course-error");
  await expect(alert).toBeVisible();
  await expect(page.locator(".composer-send")).toBeDisabled();
  state.coursesStatus = 200;
  await alert.getByRole("button").click();
  await expect(alert).toHaveCount(0);
  await expect(page.locator(".dropdown-label")).toContainText("Evidence-based");
  expect(state.calls.every((c) => c.method === "GET")).toBe(true);
});
test("Assistant no-evidence answer has explicit no-evidence state", async ({
  page,
}) => {
  await setup(page);
  await ready(page);
  await page.locator(".session-item__main").nth(1).click();
  await expect(page.locator(".message-text")).toHaveCount(1);
  await expect(page.locator(".message-text")).toHaveText("SESSION B ONLY");
  await expect(page.locator(".evidence-cards__empty")).toBeVisible();
});
test("Assistant stop blocks late answer and keeps stop scope", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  state.chatHold = true;
  await ask(page);
  await expect.poll(() => !!state.held).toBe(true);
  await expect(page.locator(".assistant-chat")).toHaveAttribute(
    "aria-busy",
    "true",
  );
  await page.locator(".composer-stop").click();
  await expect.poll(() => state.stops.length).toBe(1);
  expect(state.stops[0]).toContain(
    `/sessions/801/turns/${state.lastRequest.turnId}/stop`,
  );
  await fulfillApi(state.held, {
    answer: "LATE STOPPED PRIVATE ANSWER",
    evidence: [],
  });
  await expect(page.locator(".composer-stop")).toHaveCount(0);
  await expect(page.locator(".assistant-messages")).not.toContainText(
    "LATE STOPPED",
  );
});
test("Assistant A to B to A rejects late answer and restores query on reload", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  state.chatHold = true;
  await ask(page);
  await expect.poll(() => !!state.held).toBe(true);
  await page
    .locator(".session-item__main")
    .filter({ hasText: "Second private" })
    .click();
  await expect(page.locator(".message-text")).toHaveCount(1);
  await expect(page.locator(".message-text")).toHaveText("SESSION B ONLY");
  await page
    .locator(".session-item__main")
    .filter({ hasText: "Evidence review" })
    .click();
  await expect(page).toHaveURL(/session=801/);
  await fulfillApi(state.held, {
    answer: "LATE SESSION PRIVATE ANSWER",
    evidence: [],
  });
  await expect(page.locator(".assistant-messages")).not.toContainText(
    "LATE SESSION",
  );
  await page.reload();
  await expect(page.locator(".message-text").first()).toContainText(
    "Review recorded",
  );
});
test("Assistant disabled capability error is not a saveable answer", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  state.chatStatus = 403;
  await ask(page);
  await expect(page.locator(".message-text").last()).toContainText(
    "Assistant capability disabled",
  );
  await expect(page.locator("[data-save-asset-trigger]")).toHaveCount(0);
  await expect(page.locator(".composer-stop")).toHaveCount(0);
  expect(state.chatCalls).toBe(1);
});
test("Assistant assets and memory permission failures retry without writes", async ({
  page,
}) => {
  const state = await setup(page, { assetsStatus: 403, memoriesStatus: 503 });
  await page.goto("/assistant?session=801");
  await page.getByRole("tab", { name: /Saved|已保存/ }).click();
  await expect(
    page.locator(".assistant-saved-assets [role=alert]"),
  ).toBeVisible();
  state.assetsStatus = 200;
  await page.locator(".assistant-saved-assets__icon-btn").click();
  await expect(
    page.locator(".assistant-saved-assets [role=alert]"),
  ).toHaveCount(0);
  await page.getByRole("tab", { name: /Memory|记忆/ }).click();
  await expect(
    page.locator(".assistant-memory-panel [role=alert]"),
  ).toBeVisible();
  state.memoriesStatus = 200;
  await page.locator(".assistant-memory-panel__icon-btn").click();
  await expect(page.locator(".assistant-memory-list")).toBeVisible();
  expect(state.calls.every((c) => c.method === "GET")).toBe(true);
});
test("Assistant suggestion requires confirmation, disable and cancelled delete preserve data", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  await page.getByRole("tab", { name: /Memory|记忆/ }).click();
  const panel = page.locator(".assistant-memory-panel");
  expect(state.calls.some((c) => c.path.endsWith("/confirm"))).toBe(false);
  await panel.getByRole("button", { name: "Confirm", exact: true }).click();
  await expect(panel.locator(".assistant-memory-list__status")).toContainText(
    "Active",
  );
  await panel.getByRole("button", { name: "Disable", exact: true }).click();
  await expect(panel.locator(".assistant-memory-list__status")).toContainText(
    "Deactivated",
  );
  await panel.getByRole("button", { name: "Delete", exact: true }).click();
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  expect(state.memories).toHaveLength(1);
  expect(state.calls.some((c) => c.method === "DELETE")).toBe(false);
});
for (const mode of ["light", "dark"])
  for (const session of ["existing", "empty"])
    test(`Assistant natural keyboard reduced viewport ${session === "empty" ? "empty session " : ""}390 ${mode}`, async ({
      page,
    }, info) => {
      const state = await setup(page, { empty: session === "empty" });
      await page.route("**/ws/**", (route) => route.abort());
      await page.setViewportSize({ width: 390, height: 844 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      if (session === "empty") {
        await page.goto("/assistant");
        await expect(page.locator(".assistant-empty")).toBeVisible();
        await expect(page.locator(".dropdown-label")).toContainText(
          "Evidence-based",
        );
      } else await ready(page);
      await theme(page, mode);
      const input = page.locator(".composer-input textarea");
      const tabStops = [];
      for (let index = 0; index < 120; index++) {
        if (
          await input.evaluate((element) => document.activeElement === element)
        )
          break;
        await page.keyboard.press("Tab");
        tabStops.push(
          await page.evaluate(() => ({
            tag: document.activeElement?.tagName,
            class: document.activeElement?.className,
          })),
        );
      }
      await expect(input).toBeFocused();
      const draft =
        "Synthetic keyboard draft preserved when the visible area shrinks";
      await page.keyboard.insertText(draft);
      await expect(input).toHaveValue(draft);
      const inspect = async () =>
        page.evaluate(() => {
          const selectors = [".composer-input textarea", ".composer-send"];
          return {
            viewport: { width: window.innerWidth, height: window.innerHeight },
            visualViewport: {
              width: window.visualViewport?.width,
              height: window.visualViewport?.height,
            },
            scrollY: window.scrollY,
            draft: document.querySelector(selectors[0]).value,
            controls: selectors.map((selector) => {
              const element = document.querySelector(selector),
                rect = element.getBoundingClientRect();
              const x = rect.left + rect.width / 2,
                y = rect.top + rect.height / 2;
              const hit = document.elementFromPoint(x, y);
              return {
                selector,
                x,
                y,
                left: rect.left,
                right: rect.right,
                top: rect.top,
                bottom: rect.bottom,
                width: rect.width,
                height: rect.height,
                centerVisible:
                  x >= 0 &&
                  x <= window.innerWidth &&
                  y >= 0 &&
                  y <= window.innerHeight,
                centerHit: hit === element || element.contains(hit),
                disabled: element.disabled,
                focused: document.activeElement === element,
              };
            }),
          };
        });
      const before = await inspect();
      await page.screenshot({
        path: info.outputPath("before-resize.png"),
        animations: "disabled",
      });
      await page.setViewportSize({ width: 390, height: 500 });
      await expect
        .poll(async () =>
          (await inspect()).controls.every(
            (control) => control.centerVisible && control.centerHit,
          ),
        )
        .toBe(true);
      const after = await inspect();
      writeFileSync(
        info.outputPath("viewport.json"),
        JSON.stringify(
          {
            simulation:
              "browser viewport height only; not physical soft keyboard",
            session,
            tabStops,
            before,
            after,
          },
          null,
          2,
        ),
      );
      writeFileSync(
        info.outputPath("requests-before-action.json"),
        JSON.stringify(state.calls, null, 2),
      );
      await page.screenshot({
        path: info.outputPath("after-resize.png"),
        animations: "disabled",
      });
      expect(after.draft).toBe(draft);
      for (const stage of [before, after])
        for (const control of stage.controls) {
          expect(
            control.centerVisible,
            `${control.selector} center in ${stage.viewport.height}px viewport`,
          ).toBe(true);
          expect(
            control.centerHit,
            `${control.selector} center unobstructed in ${stage.viewport.height}px viewport`,
          ).toBe(true);
          expect(control.disabled, `${control.selector} enabled`).toBe(false);
        }
      expect(after.controls[0].focused).toBe(true);
      expect(state.calls.every((call) => call.method === "GET")).toBe(true);
      const send = after.controls[1];
      state.chatHold = true;
      await page.mouse.click(send.x, send.y);
      await expect.poll(() => state.chatCalls).toBe(1);
      expect(state.lastRequest.message).toBe(draft);
      expect(state.lastRequest.sessionId).toBe(session === "empty" ? 803 : 801);
      if (session === "empty") {
        await expect(page).toHaveURL(/session=803/);
        expect(
          state.calls.filter(
            (call) =>
              call.method === "POST" &&
              call.path === "/api/ai/assistant/sessions",
          ),
        ).toHaveLength(1);
      }
      await expect.poll(() => Boolean(state.held)).toBe(true);
      await expect(page.locator(".composer-stop")).toBeVisible();
      await expect
        .poll(async () => {
          const observation = await inspect();
          writeFileSync(
            info.outputPath("busy-viewport.json"),
            JSON.stringify(observation, null, 2),
          );
          return observation.controls.every(
            (control) => control.centerVisible && control.centerHit,
          );
        })
        .toBe(true);
      const busy = await inspect();
      writeFileSync(
        info.outputPath("busy-viewport.json"),
        JSON.stringify(busy, null, 2),
      );
      expect(
        busy.controls.every(
          (control) => control.centerVisible && control.centerHit,
        ),
      ).toBe(true);
      await page.screenshot({
        path: info.outputPath("busy-resized.png"),
        animations: "disabled",
      });
      await page.mouse.click(busy.controls[1].x, busy.controls[1].y);
      await expect.poll(() => state.stops.length).toBe(1);
      await fulfillApi(state.held, {
        answer: "LATE STOPPED SYNTHETIC ANSWER",
        evidence: [],
      });
      await expect(page.locator(".composer-stop")).toHaveCount(0);
      await expect(page.locator(".assistant-messages")).not.toContainText(
        "LATE STOPPED SYNTHETIC ANSWER",
      );
      expect(state.chatCalls).toBe(1);
      writeFileSync(
        info.outputPath("requests.json"),
        JSON.stringify(state.calls, null, 2),
      );
    });

test("Assistant 200 percent English reduced motion keyboard and reduced viewport", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 768, height: 900 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await ready(page);
  const textSizes = await page.evaluate(() => {
    const keys = [
      ".message-text",
      ".dropdown-label",
      ".composer-input textarea",
      ".assistant-memory-panel__header p",
      ".evidence-cards__item small",
    ];
    const baseline = keys.map((selector) => ({
      selector,
      before: parseFloat(
        window.getComputedStyle(document.querySelector(selector)).fontSize,
      ),
    }));
    const nodes = [...document.querySelectorAll(".assistant-page *")]
      .filter(
        (el) =>
          !el.closest("svg") &&
          (el.matches("textarea,select,input") ||
            [...el.childNodes].some(
              (n) =>
                n.nodeType === window.Node.TEXT_NODE && n.textContent.trim(),
            )),
      )
      .map((el) => ({
        el,
        size: parseFloat(window.getComputedStyle(el).fontSize),
        line: parseFloat(window.getComputedStyle(el).lineHeight),
      }));
    document.documentElement.style.fontSize = "32px";
    for (const { el, size, line } of nodes) {
      el.style.fontSize = `${size * 2}px`;
      if (Number.isFinite(line)) el.style.lineHeight = `${line * 2}px`;
    }
    return baseline.map((item) => ({
      ...item,
      after: parseFloat(
        window.getComputedStyle(document.querySelector(item.selector)).fontSize,
      ),
    }));
  });
  for (const sample of textSizes)
    expect(sample.after, sample.selector).toBeCloseTo(sample.before * 2, 1);
  writeFileSync(
    `${folder}/text200-measurements.json`,
    JSON.stringify(textSizes, null, 2),
  );
  await noOverflow(page);
  const inputGeometry = await page
    .locator(".composer-input textarea")
    .evaluate((el) => {
      const style = window.getComputedStyle(el);
      return {
        clientHeight: el.clientHeight,
        required:
          parseFloat(style.lineHeight) +
          parseFloat(style.paddingTop) +
          parseFloat(style.paddingBottom),
        minHeight: style.minHeight,
      };
    });
  writeFileSync(
    `${folder}/text200-input-geometry.json`,
    JSON.stringify(inputGeometry, null, 2),
  );
  expect(inputGeometry.clientHeight).toBeGreaterThanOrEqual(
    inputGeometry.required - 1,
  );
  await page.locator(".dropdown-trigger").focus();
  await page.keyboard.press("ArrowDown");
  await expect(page.getByRole("listbox")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.locator(".dropdown-trigger")).toBeFocused();
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.screenshot({
    path: `${folder}/assistant-english-text200-reduced.png`,
    fullPage: true,
    animations: "disabled",
  });
  await page.reload();
  await expect(page.locator(".assistant-memory-list")).toBeVisible();
  await page.setViewportSize({ width: 390, height: 500 });
  const input = page.locator(".composer-input textarea");
  await input.fill("Draft retained in reduced viewport");
  await input.scrollIntoViewIfNeeded();
  await expect(input).toBeInViewport();
  await noOverflow(page);
  await page.screenshot({
    path: `${folder}/assistant-reduced-viewport.png`,
    fullPage: true,
    animations: "disabled",
  });
});

test("Assistant course switch invalidates outstanding answer", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  state.chatHold = true;
  await ask(page);
  await expect.poll(() => !!state.held).toBe(true);
  await page.locator(".dropdown-trigger").click();
  await page
    .getByRole("option", { name: "Second course", exact: true })
    .click();
  await fulfillApi(state.held, {
    answer: "WRONG COURSE PRIVATE ANSWER",
    evidence: [],
  });
  await expect(page.locator(".assistant-messages")).not.toContainText(
    "WRONG COURSE PRIVATE",
  );
  await expect(page.locator(".composer-stop")).toHaveCount(0);
});

test("Assistant strict selected text contrast in both themes", async ({
  page,
}) => {
  await setup(page);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await ready(page);
  const evidence = [];
  for (const mode of ["light", "dark"]) {
    await theme(page, mode);
    await page.waitForTimeout(400);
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
            throw new Error(
              `Unsupported ancestor opacity ${el.className} ${style.opacity}`,
            );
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
        ".student-course-context__description",
        ".dropdown-label",
        ".workflow-step__copy strong",
        ".workflow-step__copy p",
        ".assistant-insight-card strong",
        ".assistant-insight-card p",
        ".assistant-side-card__header h3",
        ".evidence-cards__item strong",
        ".evidence-cards__item small",
        ".evidence-cards__item em",
        ".message-text",
        ".session-item__main strong",
        ".session-item__main span",
        ".composer-hint",
        ".assistant-saved-assets h3",
        ".assistant-saved-assets__empty strong",
        ".assistant-memory-panel__eyebrow",
        ".assistant-memory-panel h3",
        ".assistant-memory-panel__header p",
        ".assistant-memory-list__status",
        ".assistant-memory-list dt",
        ".assistant-memory-list dd",
      ];
      return selectors.flatMap((selector) => {
        const elements = [...document.querySelectorAll(selector)].filter(
          (el) =>
            el.getClientRects().length &&
            el.textContent.trim() &&
            !el.closest('[aria-hidden="true"]') &&
            window.getComputedStyle(el).visibility !== "hidden",
        );
        if (!elements.length)
          throw new Error(`Missing visible contrast target: ${selector}`);
        return elements.map((el) => ({
          selector,
          text: el.textContent.trim(),
          ratio: ratio(
            blend(rgba(window.getComputedStyle(el).color), bg(el)),
            bg(el),
          ),
        }));
      });
    });
    evidence.push({ theme: mode, values });
  }
  writeFileSync(
    `${folder}/contrast-final.json`,
    JSON.stringify(evidence, null, 2),
  );
  expect(
    evidence.flatMap(({ theme, values }) =>
      values.filter((x) => x.ratio < 4.5).map((x) => ({ theme, ...x })),
    ),
  ).toEqual([]);
});

test("Assistant invalid citation stays put and valid resource retains course scope", async ({
  page,
}) => {
  await setup(page);
  await ready(page);
  await page.locator(".evidence-cards__item.is-invalid").click();
  await expect(page).toHaveURL(/assistant\?session=801/);
  await expect(page.locator(".el-message")).toBeVisible();
  await page.locator(".evidence-cards__item").first().click();
  await expect(page).toHaveURL(/course\/501\?section=41&resourceId=62/);
});

test("Assistant saved answer locks duplicate writes and retries with same idempotency key", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  await ask(page);
  await expect(page.locator(".message-text").last()).toHaveText(
    "NEW SYNTHETIC ANSWER",
  );
  const save = page.locator("[data-save-asset-trigger]");
  state.saveHold = true;
  await save.click();
  await expect.poll(() => !!state.heldSave).toBe(true);
  await expect(save).toBeDisabled();
  await save.evaluate((el) => el.click());
  expect(state.saves).toHaveLength(1);
  await fulfillApi(state.heldSave, null, 503);
  await expect(
    page.locator(".assistant-saved-assets [role=alert]"),
  ).toBeVisible();
  expect(state.saves).toHaveLength(1);
  state.saveHold = false;
  await save.click();
  await expect(page.locator(".assistant-saved-assets__list")).toContainText(
    "Saved evidence",
  );
  expect(state.saves).toHaveLength(2);
  expect(state.saves[0].key).toBe(state.saves[1].key);
  expect(state.saves[0].body).toEqual(state.saves[1].body);
  expect(state.saves[0].body.sourceTurnId).toBe(7001);
});
test("Assistant empty save result does not report successful persistence", async ({
  page,
}) => {
  const state = await setup(page);
  await ready(page);
  await ask(page);
  await expect(page.locator(".message-text").last()).toHaveText(
    "NEW SYNTHETIC ANSWER",
  );
  state.saveEmpty = true;
  await page.locator("[data-save-asset-trigger]").click();
  await expect(
    page.locator(".assistant-saved-assets [role=alert]"),
  ).toBeVisible();
  await expect(
    page.locator(".assistant-saved-assets__state.is-success"),
  ).toHaveCount(0);
  expect(state.saves).toHaveLength(1);
});
