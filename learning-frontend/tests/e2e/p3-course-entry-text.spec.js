import { expect, test } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

// Keep the original p3-home/p3-courses API shapes; vary only synthetic text.
const title =
  "合成课程：证据学习与反馈 Synthetic evidence and feedback ".repeat(2);
const body =
  "合成长正文用于检查实际文字放大和换行。 Read the course evidence, complete the task, and review the recorded feedback. ".repeat(
    2,
  );
const teacher = "合成教师 Synthetic interdisciplinary teacher";
const account = {
  id: 9457,
  username: "synthetic-course-entry",
  nickname: "合成学习者 Synthetic learner",
  role: "STUDENT",
};
const courses = Array.from({ length: 13 }, (_, index) => ({
  id: index + 1,
  title: index === 0 ? title : `合成课程 Synthetic course ${index + 1}`,
  description: index === 0 ? body : "Read the recorded learning evidence.",
  teacherName: teacher,
  status: 1,
  tags: "合成课程 Synthetic course",
  enrollCount: 31,
  viewCount: 20,
}));

async function install(page, theme) {
  await seedSession(page, account);
  await page.addInitScript((value) => {
    localStorage.setItem("app-theme", value);
    localStorage.setItem("locale", "en-US");
  }, theme);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const requests = [];
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    requests.push({ path, method: request.method(), query: url.search });
    if (request.method() !== "GET") {
      await route.abort();
      throw new Error(
        `Unexpected write in text acceptance: ${request.method()} ${path}`,
      );
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, account);
    if (path === "/api/dashboard/stats")
      return fulfillApi(route, {
        studyHours: 0,
        pendingAssignments: 1,
        courseProgress: null,
        ranking: null,
      });
    if (path === "/api/dashboard/todos")
      return fulfillApi(route, [
        {
          id: 42,
          type: "assignment",
          name: title,
          urgency: "urgent-today",
          deadline: "2026-11-07",
        },
      ]);
    if (path === "/api/dashboard/chart-data")
      return fulfillApi(route, {
        weeklyStudyHours: [
          { date: "2026-11-01", hours: 0 },
          { date: "2026-11-07", hours: 2 },
        ],
        courseCompletion: [{ name: "In progress", value: 1 }],
        timezone: "Asia/Shanghai",
      });
    if (path === "/api/dashboard/recent-courses")
      return fulfillApi(route, [
        {
          id: 1,
          name: title,
          teacherName: teacher,
          progress: null,
          studentCount: 0,
        },
      ]);
    if (path === "/api/courses") {
      const pageNumber = Number(url.searchParams.get("page") || 1);
      const size = Number(url.searchParams.get("size") || 12);
      return fulfillApi(route, {
        records: courses.slice((pageNumber - 1) * size, pageNumber * size),
        total: courses.length,
        current: pageNumber,
        size,
      });
    }
    if (path === "/api/enrollments")
      return fulfillApi(route, [{ id: 1, title, progress: 42 }]);
    if (path === "/api/courses/1")
      return fulfillApi(route, {
        course: courses[0],
        sections: [
          {
            id: 101,
            title,
            resources: [
              {
                id: 501,
                name: title,
                title,
                type: "PDF",
                url: "/resources/course-note.pdf",
              },
            ],
          },
        ],
        unassignedResources: [],
      });
    if (path === "/api/enroll/1/status")
      return fulfillApi(route, { enrolled: false });
    if (path === "/api/stats/course/1")
      return fulfillApi(route, { enrollCount: 31, finishRate: null });
    if (path === "/api/assignments/learning")
      return fulfillApi(route, [
        {
          id: 42,
          courseId: 1,
          title,
          deadline: "2026-11-20T18:00:00",
        },
      ]);
    if (path === "/api/courses/1/comments")
      return fulfillApi(route, {
        items: [
          {
            id: 71,
            userId: account.id,
            nickname: teacher,
            username: teacher,
            content: body,
            createdAt: "2026-11-07T09:00:00",
          },
        ],
        total: 1,
      });
    if (path === "/api/courses/1/rating")
      return fulfillApi(route, { average: 4.5, count: 2, userScore: null });
    if (path.includes("learning-paths")) return fulfillApi(route, null);
    return fulfillApi(route, []);
  });
  return requests;
}

const pages = {
  home: {
    path: "/",
    root: ".home-page",
    ready: ".recent-courses .course-name",
    selectors: [
      ".greeting-section h1",
      ".greeting-section p",
      ".quick-actions .ant-btn",
      ".dashboard-stats dt",
      ".stat-value",
      ".stat-context",
      ".todo-title",
      ".todo-header .ant-btn",
      ".todo-name",
      ".todo-type",
      ".todo-action",
      ".todo-deadline",
      ".chart-title",
      ".chart-tabs button",
      ".chart-scope",
      ".courses-title",
      ".all-courses-link",
      ".course-name",
      ".course-teacher span",
      ".course-stats .stat-item",
      ".progress-text",
      ".capability-note",
    ],
  },
  courses: {
    path: "/courses",
    root: ".courses-page",
    ready: ".course-card__body h2",
    selectors: [
      ".eyebrow",
      "header h1",
      "header p:last-child",
      ".course-toolbar label",
      ".course-toolbar .ant-input",
      ".course-toolbar .ant-select-selection-item",
      ".course-toolbar .ant-btn",
      ".course-filter .ant-btn",
      ".course-result",
      ".course-card__tag",
      ".course-card__body h2",
      ".course-card__body p",
      ".course-card__meta",
      ".course-card__progress",
      ".ant-pagination-item a",
    ],
  },
  detail: {
    path: "/course/1",
    root: ".course-detail-page",
    ready: ".resource-name",
    selectors: [
      ".back-link",
      ".course-kicker",
      ".category-tag",
      ".status-tag",
      ".course-title",
      ".course-desc",
      ".course-stats .stat-item",
      ".enroll-actions .ant-tag",
      ".join-course-btn",
      ".teacher-card__eyebrow",
      ".teacher-label",
      ".teacher-name",
      ".teacher-note",
      ".panel-kicker",
      ".section-title",
      ".section-name",
      ".resource-name",
      ".resource-type",
      ".sidebar-title",
      ".rating-summary strong",
      ".rating-summary span",
      ".rating-helper",
      ".rating-submit-btn",
      ".assignment-title",
      ".assignment-deadline",
      ".discussion-entry-desc",
      ".discussion-entry-btn",
      ".community-rail__headline",
      ".community-rail__excerpt",
      ".community-rail__action",
    ],
  },
};

async function sample(root, selectors) {
  const rows = [];
  for (const selector of selectors) {
    const [elementSelector, pseudoElement] = selector.split("::");
    const node = root.locator(`${elementSelector}:visible`).first();
    await expect(node, `${selector} exists`).toBeVisible();
    rows.push(
      await node.evaluate(
        (element, { currentSelector, pseudo }) => {
          const style = window.getComputedStyle(
            element,
            pseudo ? `::${pseudo}` : null,
          );
          const rect = element.getBoundingClientRect();
          return {
            selector: currentSelector,
            text: pseudo
              ? style.content
              : element.textContent.trim().slice(0, 100),
            font: parseFloat(style.fontSize),
            lineHeight: style.lineHeight,
            left: rect.left,
            right: rect.right,
            top: rect.top,
            bottom: rect.bottom,
            width: element.clientWidth,
            scroll: element.scrollWidth,
            height: element.clientHeight,
            scrollHeight: element.scrollHeight,
            isInput: element.matches("input, textarea"),
            isPseudo: Boolean(pseudo),
            display: style.display,
            overflowX: style.overflowX,
            overflowY: style.overflowY,
          };
        },
        { currentSelector: selector, pseudo: pseudoElement },
      ),
    );
  }
  return rows;
}

async function checkText(page, info, root, selectors, label) {
  const before = await sample(root, selectors);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  await page.evaluate(
    () =>
      new Promise((resolve) =>
        window.requestAnimationFrame(() =>
          window.requestAnimationFrame(resolve),
        ),
      ),
  );
  const after = await sample(root, selectors);
  const rows = after.map((row, index) => ({
    ...row,
    before: before[index].font,
    ratio: row.font / before[index].font,
  }));
  writeFileSync(
    info.outputPath(`${label}-fonts.json`),
    JSON.stringify(rows, null, 2),
  );
  for (const row of rows) {
    expect
      .soft(row.ratio, `${label} ${row.selector} actual font ratio`)
      .toBeGreaterThanOrEqual(1.95);
    if (
      !row.isInput &&
      !row.isPseudo &&
      row.width > 0 &&
      row.display !== "inline"
    ) {
      expect
        .soft(row.scroll, `${label} ${row.selector} horizontal text`)
        .toBeLessThanOrEqual(row.width + 1);
      if (row.overflowY !== "visible")
        expect
          .soft(row.scrollHeight, `${label} ${row.selector} vertical text`)
          .toBeLessThanOrEqual(row.height + 1);
    }
  }
  const geometry = await page.evaluate(() => ({
    rootFont: parseFloat(
      window.getComputedStyle(document.documentElement).fontSize,
    ),
    documentWidth: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
  }));
  writeFileSync(
    info.outputPath(`${label}-geometry.json`),
    JSON.stringify(geometry, null, 2),
  );
  expect.soft(geometry.rootFont).toBe(32);
  expect
    .soft(geometry.documentWidth)
    .toBeLessThanOrEqual(geometry.viewport + 1);
  if (label === "discussion-drawer") {
    await page.screenshot({
      path: info.outputPath(`${label}-viewport.png`),
      animations: "disabled",
    });
  }
  await page.screenshot({
    path: info.outputPath(`${label}-text200.png`),
    fullPage: true,
    animations: "disabled",
  });
}

async function focusHit(control) {
  await control.evaluate((element) =>
    element.scrollIntoView({ block: "center", behavior: "instant" }),
  );
  await control.focus();
  await expect(control).toBeFocused();
  expect(
    await control.evaluate((element) => {
      const box = element.getBoundingClientRect();
      const hit = document.elementFromPoint(
        box.left + box.width / 2,
        box.top + box.height / 2,
      );
      return hit === element || element.contains(hit);
    }),
  ).toBe(true);
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    for (const [name, config] of Object.entries(pages))
      test(`${name} text200 ${width} ${theme}`, async ({ page }, info) => {
        const requests = await install(page, theme);
        await page.setViewportSize({ width, height: 950 });
        await page.goto(config.path);
        const root = page.locator(config.root);
        await expect(root.locator(config.ready).first()).toBeVisible();
        await checkText(page, info, root, config.selectors, name);
        const control =
          name === "home"
            ? root.locator(".all-courses-link")
            : name === "courses"
              ? root.locator(".course-card__open").first()
              : root.locator(".section-header").first();
        await focusHit(control);
        if (name === "detail") {
          await page.keyboard.press("Enter");
          await expect(control).toHaveAttribute("aria-expanded", "false");
          await page.keyboard.press("Enter");
          await expect(control).toHaveAttribute("aria-expanded", "true");
        }
        expect(requests.every((request) => request.method === "GET")).toBe(
          true,
        );
        writeFileSync(
          info.outputPath("requests.json"),
          JSON.stringify(requests, null, 2),
        );
      });

    test(`courses sort popup text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      const requests = await install(page, theme);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/courses");
      await expect(page.locator(".course-card__body h2").first()).toBeVisible();
      const input = page.locator(".course-toolbar input[role=combobox]");
      await input.focus();
      await page.keyboard.press("ArrowDown");
      const popup = page.locator(".ant-select-dropdown:visible");
      await expect(popup).toBeVisible();
      await checkText(
        page,
        info,
        popup,
        [".ant-select-item-option-content"],
        "sort-popup",
      );
      const box = await popup.boundingBox();
      expect.soft(box.x).toBeGreaterThanOrEqual(0);
      expect.soft(box.x + box.width).toBeLessThanOrEqual(width + 1);
      await page.keyboard.press("Escape");
      await expect(popup).toBeHidden();
      expect(requests.every((request) => request.method === "GET")).toBe(true);
    });

    test(`detail discussion drawer text200 ${width} ${theme}`, async ({
      page,
    }, info) => {
      const requests = await install(page, theme);
      await page.setViewportSize({ width, height: 950 });
      await page.goto("/course/1");
      const open = page.locator(".community-rail__action");
      await focusHit(open);
      await page.keyboard.press("Enter");
      const drawer = page.locator(".ant-drawer-content:visible");
      await expect(drawer).toBeVisible();
      await checkText(
        page,
        info,
        drawer,
        [
          ".ant-drawer-title",
          ".panel-kicker",
          ".section-title",
          ".community-subtitle",
          ".ant-tag",
          ".comment-composer__label",
          "textarea",
          ".ant-input-textarea-show-count::after",
          ".comment-composer__count",
          ".community-tip",
          ".comment-submit-btn",
          ".comment-meta strong",
          ".comment-meta span",
          ".comment-content",
          ".comment-delete",
        ],
        "discussion-drawer",
      );
      const box = await drawer.boundingBox();
      expect.soft(box.x).toBeGreaterThanOrEqual(0);
      expect.soft(box.x + box.width).toBeLessThanOrEqual(width + 1);
      const textarea = drawer.locator("textarea");
      await focusHit(textarea);
      await textarea.fill("Synthetic unsent draft");
      await page.keyboard.press("Escape");
      await expect(drawer).toBeHidden();
      await open.click();
      await expect(drawer.locator("textarea")).toHaveValue(
        "Synthetic unsent draft",
      );
      expect(requests.every((request) => request.method === "GET")).toBe(true);
      writeFileSync(
        info.outputPath("requests.json"),
        JSON.stringify(requests, null, 2),
      );
    });
  }
