import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

async function setup(page) {
  await seedSession(page, {
    id: 9215,
    username: "synthetic-draft",
    role: "STUDENT",
  });
  const state = { calls: [], turns: [], messages: [], assets: [] };
  const session = () => ({
    id: 801,
    courseId: 501,
    title: "Queue practice",
    messages: state.messages,
  });
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const request = route.request(),
      path = new URL(request.url()).pathname;
    state.calls.push({ path, method: request.method() });
    if (path === "/api/enrollments")
      return fulfillApi(route, [{ id: 501, title: "Queue course" }]);
    if (path === "/api/ai/assistant/sessions")
      return fulfillApi(route, [session()]);
    if (path === "/api/ai/assistant/sessions/801")
      return fulfillApi(route, session());
    if (path.endsWith("/quiz-drafts")) {
      const body = request.postDataJSON();
      const result = {
        kind: "QUIZ_DRAFT",
        status: "PERSISTED",
        courseId: 501,
        turnId: 881,
        requestId: body.requestId,
        answer: "Review this practice draft.",
        questions: Array.from({ length: body.count }, (_, i) => ({
          type: "choice",
          stem: `Question ${i + 1}: Which order does the queue use?`,
          options: ["A. First in", "B. Last in"],
          answer: "A",
          explanation: "The source describes first-in, first-out processing.",
          citationIds: ["e1"],
        })),
        evidence: [
          {
            evidenceId: "e1",
            title: "Queue source",
            snippet: "A queue is FIFO.",
            courseId: 501,
          },
        ],
      };
      state.turns = [
        {
          id: 881,
          sessionId: 801,
          requestId: body.requestId,
          status: "PERSISTED",
          answer: result.answer,
          resultPayload: JSON.stringify(result),
        },
      ];
      state.messages = [
        { role: "user", content: body.topic, turnId: 881 },
        {
          role: "assistant",
          content: result.answer,
          turnId: 881,
          evidence: result.evidence.map((item) => ({ ...item, valid: true })),
        },
      ];
      return fulfillApi(route, result);
    }
    if (path.endsWith("/turns")) return fulfillApi(route, state.turns);
    if (path.endsWith("/saved-assets") && request.method() === "POST") {
      const payload = request.postDataJSON();
      expect(payload).toMatchObject({
        sourceTurnId: 881,
        kind: "QUESTION_BANK_DRAFT",
        selectedText: null,
      });
      const asset = {
        id: 991,
        courseId: 501,
        sourceTurnId: 881,
        sourceRequestId: state.turns[0].requestId,
        kind: "QUESTION_BANK_DRAFT",
        status: "DRAFT",
        title: payload.title,
      };
      state.assets = [asset];
      return fulfillApi(route, asset);
    }
    if (path === "/api/ai/assistant/saved-assets")
      return fulfillApi(route, state.assets);
    if (request.method() !== "GET") throw Error(`Unexpected write ${path}`);
    return fulfillApi(route, []);
  });
  return state;
}

for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    test(`mock draft generation, explicit save and reload ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1000 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      const state = await setup(page);
      await page.goto("/assistant");
      await expect(
        page.getByRole("heading", { name: "Queue course" }),
      ).toBeVisible();
      await page.evaluate((value) => {
        document.documentElement.dataset.theme = value;
      }, theme);
      await page.locator(".assistant-draft-controls button").click();
      await page.locator(".assistant-draft-count select").selectOption("1");
      await page.locator(".composer-input textarea").fill("Queue practice");
      await page.locator(".composer-input textarea").press("Enter");
      await expect(page.locator("[data-quiz-draft]")).toContainText(
        "Which order does the queue use?",
      );
      expect(
        state.calls.filter(
          (call) =>
            call.path.endsWith("/saved-assets") && call.method === "POST",
        ),
      ).toHaveLength(0);
      const textSamples = [
        ".assistant-quiz-draft__question > strong",
        ".assistant-quiz-draft__question > ul",
        ".assistant-quiz-draft__question > p",
        "[data-quiz-draft] .evidence-cards__item strong",
        "[data-quiz-draft] .evidence-cards__item small",
      ];
      const before = await Promise.all(
        textSamples.map((selector) =>
          page
            .locator(selector)
            .first()
            .evaluate((element) =>
              parseFloat(window.getComputedStyle(element).fontSize),
            ),
        ),
      );
      await page.evaluate(() => {
        document.documentElement.style.fontSize = "200%";
      });
      for (const [index, selector] of textSamples.entries()) {
        expect(
          await page
            .locator(selector)
            .first()
            .evaluate((element) =>
              parseFloat(window.getComputedStyle(element).fontSize),
            ),
          selector,
        ).toBeCloseTo(before[index] * 2, 1);
      }
      await expect(
        page.locator("[data-quiz-draft] .evidence-cards__item").first(),
      ).toContainText("Queue source");
      const save = page.locator("[data-save-asset-trigger]");
      await save.scrollIntoViewIfNeeded();
      await save.focus();
      await expect(save).toBeFocused();
      await page.keyboard.press("Enter");
      await expect.poll(() => state.assets.length).toBe(1);
      expect(state.assets[0].status).toBe("DRAFT");
      expect(
        state.calls.some((call) => /\/quizzes|\/publish/.test(call.path)),
      ).toBe(false);
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await page.screenshot({
        path: info.outputPath("draft-200-percent.png"),
        fullPage: true,
      });
      await page.reload();
      await expect(page.locator("[data-quiz-draft]")).toContainText(
        "Which order does the queue use?",
      );
      expect(
        state.calls.filter(
          (call) =>
            call.path.endsWith("/quiz-drafts") && call.method === "POST",
        ),
      ).toHaveLength(1);
      await expect(page.locator("[data-save-asset-trigger]")).toHaveCount(1);
    });
  }
}
