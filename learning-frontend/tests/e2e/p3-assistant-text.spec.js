import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";
import { writeFileSync } from "node:fs";
test.use({ serviceWorkers: "block" });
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
    if (p.startsWith("/ws")) return route.abort();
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

const longText =
  "合成跨学科记忆与学习历史 Synthetic interdisciplinary evidence and observations ".repeat(
    5,
  );
const endMarker = "完整内容终点 END OF CONTENT";
const selectors = [
  ".assistant-toolbar__brand h2",
  ".assistant-toolbar__brand p",
  ".dropdown-label",
  ".toolbar-btn",
  ".assistant-workflow__eyebrow",
  ".assistant-workflow__header h3",
  ".assistant-workflow__header p",
  ".workflow-step__index",
  ".workflow-step__copy strong",
  ".workflow-step__copy p",
  ".assistant-insights__eyebrow",
  ".assistant-insights__header h3",
  ".assistant-insights__header p",
  ".assistant-insight-card__label",
  ".assistant-insight-card strong",
  ".assistant-insight-card p",
  ".message-section-label",
  ".message-text",
  ".message-time",
  ".evidence-cards__label",
  ".evidence-cards__item strong",
  ".evidence-cards__item small",
  ".evidence-cards__item em",
  ".composer-input textarea",
  ".composer-hint",
  ".assistant-side-card__eyebrow",
  ".assistant-side-card__header h3",
  ".assistant-side-btn",
  ".session-item__main strong",
  ".session-item__main span",
  ".feature-btn span",
  ".assistant-memory-panel__eyebrow",
  ".assistant-memory-panel__header h3",
  ".assistant-memory-panel__header p",
  ".assistant-memory-panel__filters span",
  ".assistant-memory-panel select",
  ".assistant-memory-list strong",
  ".assistant-memory-list__status",
  ".assistant-memory-list dt",
  ".assistant-memory-list dd",
  ".assistant-memory-list footer button",
  ".assistant-saved-assets__header h3",
  ".assistant-saved-assets__header p",
  ".assistant-saved-assets__empty strong",
  ".assistant-saved-assets__empty span",
];

async function ready(page, theme, long = false) {
  const state = await setup(page);
  if (long) {
    state.sessions[0].title = `${longText}${endMarker}`;
    state.sessions[0].messages[1].content = `${longText}\n\n${endMarker}`;
    state.memories[0].content = `${longText}${endMarker}`;
  }
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/assistant?session=801");
  await page.locator(".assistant-meta-drawer__summary").click();
  await page.getByRole("tab", { name: /Memory|记忆/ }).click();
  await expect(page.locator(".assistant-memory-list")).toBeVisible();
  await expect(page.locator(".message-text").first()).toBeVisible();
  await page.evaluate((value) => {
    localStorage.setItem("app-theme", value);
    window.dispatchEvent(
      new window.StorageEvent("storage", { key: "app-theme", newValue: value }),
    );
  }, theme);
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  return state;
}

async function measure(page, targets) {
  return page.evaluate((targets) => {
    return targets.flatMap((selector) => {
      const nodes = [...document.querySelectorAll(selector)].filter(
        (element) =>
          element.getBoundingClientRect().width > 0 &&
          element.getBoundingClientRect().height > 0,
      );
      if (!nodes.length) throw new Error(`Missing visible sample: ${selector}`);
      return nodes.map((element, index) => ({
        selector,
        index,
        size: parseFloat(window.getComputedStyle(element).fontSize),
      }));
    });
  }, targets);
}

async function reachable(locator) {
  await locator.scrollIntoViewIfNeeded();
  await expect(locator).toBeVisible();
  await expect
    .poll(() =>
      locator.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        const left = Math.max(0, rect.left);
        const right = Math.min(window.innerWidth, rect.right);
        const topEdge = Math.max(0, rect.top);
        const bottom = Math.min(window.innerHeight, rect.bottom);
        const top = document.elementFromPoint(
          (left + right) / 2,
          (topEdge + bottom) / 2,
        );
        return !!top && (element === top || element.contains(top));
      }),
    )
    .toBe(true);
  await locator.focus();
  await expect(locator).toBeFocused();
}

async function lastLineVisible(locator, info, name) {
  await locator.press("Control+End");
  const read = () =>
    locator.evaluate((element) => ({
      end: element.selectionEnd,
      length: element.value.length,
      remaining:
        element.scrollHeight - element.scrollTop - element.clientHeight,
      padding: parseFloat(window.getComputedStyle(element).paddingBottom),
      lineHeight: parseFloat(window.getComputedStyle(element).lineHeight),
      fontSize: parseFloat(window.getComputedStyle(element).fontSize),
    }));
  try {
    await expect
      .poll(async () => {
        const value = await read();
        // End exposes the caret/glyph, not the line's trailing half-leading.
        const trailingSpace =
          value.padding + Math.max(0, (value.lineHeight - value.fontSize) / 2);
        return (
          value.end === value.length && value.remaining <= trailingSpace + 2
        );
      })
      .toBe(true);
  } finally {
    writeFileSync(
      info.outputPath(`${name}-end.json`),
      JSON.stringify(await read()),
    );
  }
}

async function geometry(page, info, phase) {
  const result = await page.evaluate(() => ({
    viewport: window.innerWidth,
    width: document.documentElement.scrollWidth,
    targets: [
      ".assistant-toolbar",
      ".assistant-workflow",
      ".assistant-insights",
      ".assistant-chat",
      ".composer-shell",
      ".assistant-side",
      ".assistant-memory-panel",
    ].map((selector) => {
      const element = document.querySelector(selector);
      const rect = element.getBoundingClientRect();
      return { selector, left: rect.left, right: rect.right };
    }),
  }));
  writeFileSync(
    info.outputPath(`${phase}-geometry.json`),
    JSON.stringify(result),
  );
  expect(result.width).toBeLessThanOrEqual(result.viewport + 1);
  for (const item of result.targets) {
    expect(item.left, item.selector).toBeGreaterThanOrEqual(-1);
    expect(item.right, item.selector).toBeLessThanOrEqual(result.viewport + 1);
  }
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    test(`assistant actual text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const errors = [];
      page.on("pageerror", (error) => errors.push(error.message));
      const state = await ready(page, theme, true);
      const input = page.locator(".composer-input textarea");
      const baseline = await measure(page, selectors);
      const edit = page
        .locator(".assistant-memory-list")
        .getByRole("button", { name: "Edit", exact: true });
      await reachable(edit);
      await edit.press("Enter");
      const editSelectors = [
        ".assistant-memory-edit span",
        ".assistant-memory-edit textarea",
        ".assistant-memory-edit footer button",
      ];
      const editBaseline = await measure(page, editSelectors);
      await page
        .locator(".assistant-memory-edit")
        .getByRole("button", { name: "Cancel", exact: true })
        .click();
      // Only the root changes: never write font size to individual samples.
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      const enlarged = await measure(page, selectors);
      const pairs = enlarged.map((sample, index) => ({
        ...sample,
        before: baseline[index].size,
        ratio: sample.size / baseline[index].size,
      }));
      writeFileSync(info.outputPath("text-pairs.json"), JSON.stringify(pairs));
      for (const sample of pairs)
        expect
          .soft(sample.ratio, `${sample.selector}[${sample.index}]`)
          .toBeCloseTo(2, 1);
      await geometry(page, info, "enlarged");
      await reachable(input);
      await input.fill(`${longText}\n${endMarker}`);
      await lastLineVisible(input, info, "composer");
      await page.screenshot({
        path: info.outputPath("composer-text200.png"),
        animations: "disabled",
      });
      const trigger = page.locator(".dropdown-trigger");
      await reachable(trigger);
      await trigger.press("ArrowDown");
      await expect(page.getByRole("listbox")).toBeVisible();
      await page.keyboard.press("Escape");
      await expect(trigger).toBeFocused();
      await expect(input).toHaveValue(`${longText}\n${endMarker}`);
      const history = page.locator(".session-item__main").first();
      await reachable(history);
      await expect(history).toContainText(endMarker);
      await history.evaluate((element) =>
        element.scrollIntoView({ block: "end" }),
      );
      await page.screenshot({
        path: info.outputPath("history-text200.png"),
        animations: "disabled",
      });
      await reachable(edit);
      await edit.press("Enter");
      const editAfter = await measure(page, editSelectors);
      const editPairs = editAfter.map((sample, index) => ({
        ...sample,
        before: editBaseline[index].size,
        ratio: sample.size / editBaseline[index].size,
      }));
      writeFileSync(
        info.outputPath("edit-text-pairs.json"),
        JSON.stringify(editPairs),
      );
      for (const sample of editPairs)
        expect.soft(sample.ratio, sample.selector).toBeCloseTo(2, 1);
      const memoryInput = page.locator(".assistant-memory-edit textarea");
      await reachable(memoryInput);
      await memoryInput.fill(`${longText.slice(0, 350)}\n${endMarker}`);
      await lastLineVisible(memoryInput, info, "memory");
      const cancel = page
        .locator(".assistant-memory-edit")
        .getByRole("button", { name: "Cancel", exact: true });
      await reachable(cancel);
      await page.screenshot({
        path: info.outputPath("memory-text200.png"),
        animations: "disabled",
      });
      await cancel.press("Enter");
      await expect(page.locator(".assistant-memory-edit")).toHaveCount(0);
      await expect(page.locator(".assistant-memory-list strong")).toContainText(
        `${longText}${endMarker}`,
      );
      await geometry(page, info, "finished");
      expect(state.calls.filter(({ method }) => method !== "GET")).toEqual([]);
      expect(errors).toEqual([]);
      writeFileSync(
        info.outputPath("requests.json"),
        JSON.stringify(state.calls),
      );
    });

    test(`assistant busy completion and stop ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      const state = await ready(page, theme);
      const live = page.locator(".assistant-chat");
      await expect(live).toHaveAttribute("aria-live", "polite");
      await expect(live).toHaveAttribute("aria-busy", "false");
      state.chatHold = true;
      const input = page.locator(".composer-input textarea");
      await reachable(input);
      await input.fill("Synthetic completion request");
      await input.press("Enter");
      await expect.poll(() => !!state.held).toBe(true);
      await expect(live).toHaveAttribute("aria-busy", "true");
      await expect(page.locator(".composer-stop")).toBeVisible();
      expect(
        await page
          .locator(".dot")
          .first()
          .evaluate(
            (element) => window.getComputedStyle(element).animationName,
          ),
      ).toBe("none");
      await fulfillApi(state.held, {
        answer: "CONFIRMED SYNTHETIC ANSWER",
        evidence: [],
      });
      await expect(live).toHaveAttribute("aria-busy", "false");
      await expect(live).toContainText("CONFIRMED SYNTHETIC ANSWER");
      await expect(page.locator(".composer-stop")).toHaveCount(0);
      state.held = null;
      await input.fill("Synthetic stopped request");
      await input.press("Enter");
      await expect.poll(() => !!state.held).toBe(true);
      await expect(live).toHaveAttribute("aria-busy", "true");
      const stop = page.locator(".composer-stop");
      await reachable(stop);
      await stop.press("Enter");
      await expect.poll(() => state.stops.length).toBe(1);
      await expect(live).toHaveAttribute("aria-busy", "false");
      await fulfillApi(state.held, {
        answer: "LATE STOPPED ANSWER MUST NOT APPEAR",
        evidence: [],
      });
      await expect(live).not.toContainText("LATE STOPPED ANSWER");
      await expect(page.locator(".composer-stop")).toHaveCount(0);
      await input.fill("Unsubmitted draft after stop");
      await expect(page.locator(".composer-send")).toBeEnabled();
      expect(state.chatCalls).toBe(2);
      const writes = state.calls.filter(({ method }) => method !== "GET");
      expect(writes).toEqual([
        { path: "/api/ai/assistant/sessions/801", method: "PUT" },
        { path: "/api/ai/assistant/chat", method: "POST" },
        { path: "/api/ai/assistant/sessions/801", method: "PUT" },
        { path: "/api/ai/assistant/chat", method: "POST" },
        { path: state.stops[0], method: "POST" },
      ]);
      await page.screenshot({
        path: info.outputPath("busy-restored.png"),
        animations: "disabled",
      });
      writeFileSync(
        info.outputPath("requests.json"),
        JSON.stringify(state.calls),
      );
    });
  }
