import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

async function setup(page, teacher) {
  const profile = {
    id: teacher ? 7 : 2,
    username: "synthetic_focus",
    role: teacher ? "TEACHER" : "STUDENT",
  };
  await seedSession(page, profile);
  const errors = [];
  page.on("pageerror", (error) => errors.push(error.message));
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/files/note.txt", (route) =>
    route.fulfill({
      contentType: "text/plain",
      body: "Synthetic long reading for keyboard focus.\n".repeat(80),
    }),
  );
  await page.context().route("**/api/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (request.method() !== "GET")
      throw Error(`Unexpected write in focus regression: ${path}`);
    const course = { id: 1, title: "合成焦点课程", status: 1 };
    const routes = {
      "/api/auth/me": profile,
      "/api/auth/profile": profile,
      "/api/courses": { records: [course], total: 1, current: 1, size: 12 },
      "/api/enrollments": [{ ...course, progress: 42 }],
      "/api/courses/teaching": [course],
      "/api/classes/teaching": [
        { id: 41, name: "合成班级", memberCount: 0, courseCount: 0 },
      ],
      "/api/calendar/events": [],
      "/api/stats/heatmap": { data: [] },
      "/api/profile/me": null,
      "/api/stats/student/dashboard": null,
      "/api/peer-review/my-tasks": [],
      "/api/courses/1/ai-profile": {
        courseId: 1,
        enabled: false,
        personaName: "合成课程助教",
        expertiseLevel: 85,
        friendlinessLevel: 70,
        citationPreference: 60,
      },
      "/api/assignments/teaching": [
        {
          id: 10,
          title: "合成作业",
          courseId: 1,
          submissionCount: 1,
          gradedCount: 0,
          ungradedCount: 1,
        },
      ],
      "/api/resources": [
        {
          id: 41,
          courseId: 1,
          sectionId: 71,
          url: "/files/synthetic.pdf",
          fileName: "合成资源.pdf",
          type: "pdf",
          knowledgeStatus: "FAILED",
        },
      ],
    };
    if (Object.hasOwn(routes, path)) return fulfillApi(route, routes[path]);
    if (path.endsWith("/sections"))
      return fulfillApi(route, [{ id: 71, title: "合成章节" }]);
    if (path.endsWith("/submissions"))
      return fulfillApi(route, [
        { id: 11, userId: 2, content: "合成作答正文", score: null },
      ]);
    if (path.endsWith("/audits")) return fulfillApi(route, { records: [] });
    return fulfillApi(route, []);
  });
  return errors;
}

async function tabTo(page, target) {
  for (let step = 0; step < 90; step++) {
    await page.keyboard.press("Tab");
    if (await target.evaluate((node) => node === document.activeElement)) {
      await page.evaluate(
        () =>
          new Promise((resolve) =>
            requestAnimationFrame(() => requestAnimationFrame(resolve)),
          ),
      );
      return;
    }
  }
  throw Error("Target was not reached by the real Tab sequence");
}

async function visibleFocus(page, input, shell, label, info) {
  await expect(shell).toBeVisible();
  await tabTo(page, input);
  await expect(input).toBeFocused();
  expect(await input.evaluate((node) => node.matches(":focus-visible"))).toBe(
    true,
  );
  await expect(shell).toHaveCSS("outline-style", "solid");
  await expect(shell).toHaveCSS("outline-width", "2px");
  expect(
    await shell.evaluate((node) => {
      const rect = node.getBoundingClientRect();
      const hit = document.elementFromPoint(
        rect.left + rect.width / 2,
        rect.top + rect.height / 2,
      );
      return hit === node || node.contains(hit);
    }),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    animations: "disabled",
  });
}

const scenarios = [
  "calendar",
  "classes",
  "assessment",
  "resource-menu",
  "course-filter",
  "peer-tab",
  "me-switch",
  "study-notes",
  "course-ai-switch",
];
for (const variant of [
  { width: 390, theme: "light" },
  { width: 1440, theme: "dark" },
]) {
  for (const scenario of scenarios) {
    test(`forced colors focus ${scenario} ${variant.width} ${variant.theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width: variant.width, height: 950 });
      await page.emulateMedia({
        forcedColors: "active",
        reducedMotion: "reduce",
        colorScheme: variant.theme,
      });
      const errors = await setup(
        page,
        ![
          "calendar",
          "course-filter",
          "peer-tab",
          "me-switch",
          "study-notes",
        ].includes(scenario),
      );
      await page.addInitScript(
        (theme) => localStorage.setItem("app-theme", theme),
        variant.theme,
      );
      if (scenario === "calendar") {
        await page.goto("/calendar");
        const create = page.locator(".calendar-header__actions .btn-primary");
        await expect(create).toBeVisible();
        await tabTo(page, create);
        await page.keyboard.press("Enter");
        const title = page.locator("#calendar-event-title");
        await visibleFocus(
          page,
          title,
          title.locator(".."),
          "calendar-title",
          info,
        );
        const notes = page.locator(".form-group textarea");
        await visibleFocus(page, notes, notes, "calendar-notes", info);
      } else if (scenario === "classes") {
        await page.goto("/teach/classes");
        const edit = page.getByRole("button", {
          name: "编辑班级",
          exact: true,
        });
        await expect(edit).toBeVisible();
        await tabTo(page, edit);
        await page.keyboard.press("Enter");
        const input = page.getByRole("dialog").locator("input").first();
        await visibleFocus(
          page,
          input,
          input.locator(".."),
          "class-name",
          info,
        );
      } else if (scenario === "assessment") {
        await page.goto("/teach/assignments/10");
        const grade = page.getByRole("button", { name: "评分", exact: true });
        await expect(grade).toBeVisible();
        await tabTo(page, grade);
        await page.keyboard.press("Enter");
        const score = page.getByRole("dialog").getByRole("spinbutton");
        await visibleFocus(
          page,
          score,
          score.locator(".."),
          "score-input",
          info,
        );
      } else if (scenario === "resource-menu") {
        await page.goto("/teach/resources");
        const actions = page.locator(".more-btn");
        await expect(actions).toBeVisible();
        await tabTo(page, actions);
        await page.keyboard.press("Enter");
        const edit = page.getByRole("menuitem", { name: /编辑/ });
        await visibleFocus(page, edit, edit, "resource-menuitem", info);
      } else if (scenario === "peer-tab") {
        await page.goto("/peer-reviews");
        const tab = page.getByRole("tab").first();
        await visibleFocus(page, tab, tab, "peer-tab", info);
        await page.keyboard.press("ArrowRight");
        await expect(page.getByRole("tab").last()).toHaveAttribute(
          "aria-selected",
          "true",
        );
      } else if (scenario === "me-switch") {
        await page.goto("/me");
        await expect(page.locator(".me-page")).toHaveAttribute(
          "aria-busy",
          "false",
        );
        await tabTo(page, page.locator(".me-page .action-btn"));
        await page.keyboard.press("Enter");
        const dialog = page.getByRole("dialog").filter({ visible: true });
        await visibleFocus(
          page,
          dialog.getByRole("switch"),
          dialog.locator(".el-switch"),
          "me-switch",
          info,
        );
        await page.keyboard.press("Space");
        await expect(dialog.getByRole("switch")).toHaveAttribute(
          "aria-checked",
          String(variant.theme !== "dark"),
        );
      } else if (scenario === "course-ai-switch") {
        await page.goto("/teach/courses/1/assistant");
        const input = page.getByRole("switch");
        await expect(input).toHaveAttribute("aria-checked", "false");
        await visibleFocus(
          page,
          input,
          page.locator(".el-switch"),
          "course-ai-switch",
          info,
        );
        await page.keyboard.press("Space");
        await expect(input).toHaveAttribute("aria-checked", "true");
      } else if (scenario === "study-notes") {
        await page.goto("/resources/note.txt?sourceUrl=%2Ffiles%2Fnote.txt");
        await expect(page.locator(".text-preview")).toContainText(
          "Synthetic long reading",
        );
        const input = page.locator("textarea.notes-input");
        await visibleFocus(page, input, input, "study-notes", info);
        await page.keyboard.type("Synthetic local note");
        await tabTo(page, page.locator(".note-save-btn"));
        await page.keyboard.press("Enter");
        await expect(page.locator(".panel-tip")).toContainText(/保存|saved/i);
      } else {
        await page.goto("/courses");
        const filters = page.locator(".course-filter");
        const all = filters.getByRole("button", {
          name: "全部课程",
          exact: true,
        });
        const enrolled = filters.getByRole("button", {
          name: "已加入",
          exact: true,
        });
        await expect(all).toHaveAttribute("aria-pressed", "true");
        await expect(enrolled).toHaveAttribute("aria-pressed", "false");
        await visibleFocus(page, enrolled, enrolled, "course-filter", info);
        await page.keyboard.press("Enter");
        await expect(enrolled).toHaveAttribute("aria-pressed", "true");
        await expect(all).toHaveAttribute("aria-pressed", "false");
        await page.keyboard.press("Tab");
        await expect(enrolled).not.toBeFocused();
        await expect(filters.locator('[aria-pressed="true"]')).toHaveCount(1);
        const mark = enrolled.locator(".course-filter__check");
        await expect(mark).toBeVisible();
        await expect(mark).toHaveText("✓");
        await expect(mark).toHaveAttribute("aria-hidden", "true");
        await page.screenshot({
          path: info.outputPath("course-selected-without-focus.png"),
          animations: "disabled",
        });
      }
      const media = await page.evaluate(() => ({
        forced: window.matchMedia("(forced-colors: active)").matches,
        reduced: window.matchMedia("(prefers-reduced-motion: reduce)").matches,
        width: window.innerWidth,
        documentWidth: document.documentElement.scrollWidth,
      }));
      writeFileSync(
        info.outputPath("evidence.json"),
        JSON.stringify({ scenario, media, errors }, null, 2),
      );
      expect(media.forced).toBe(true);
      expect(media.reduced).toBe(true);
      expect(media.width).toBe(variant.width);
      expect(media.documentWidth).toBeLessThanOrEqual(variant.width + 1);
      expect(errors).toEqual([]);
    });
  }
}
