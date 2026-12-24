import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/p3-courses-screenshots";
const courses = Array.from({ length: 25 }, (_, i) => ({
  id: i + 1,
  title: `可信学习：证据实践与反馈 ${i + 1}`,
  description: "阅读章节、完成练习并查看真实提交反馈。",
  teacherName: "林老师",
  status: 1,
  tags: "计算机",
  enrollCount: 31,
  viewCount: 20,
}));
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  let enrolled = false,
    writes = 0;
  const calls = [];
  await page.route("**/*", async (route) => {
    const req = route.request(),
      url = new URL(req.url()),
      p = url.pathname;
    if (!p.startsWith("/api/")) return route.continue();
    calls.push(`${req.method()} ${p}`);
    if (p === "/api/courses") {
      const kw = url.searchParams.get("kw") || "",
        n = Number(url.searchParams.get("page") || 1),
        size = Number(url.searchParams.get("size") || 12),
        list = courses.filter((c) =>
          [c.title, c.teacherName, c.description].some((value) =>
            String(value).includes(kw),
          ),
        );
      return fulfillApi(route, {
        records: list.slice((n - 1) * size, n * size),
        total: list.length,
        current: n,
        size,
      });
    }
    if (p === "/api/enrollments")
      return options.enrollmentError
        ? fulfillApi(route, {}, 500)
        : fulfillApi(route, [{ id: 1, title: courses[0].title, progress: 42 }]);
    if (/^\/api\/courses\/\d+$/.test(p)) {
      if (options.detailError)
        return fulfillApi(route, {}, options.detailError);
      const id = Number(p.split("/").at(-1));
      return fulfillApi(route, {
        course: { ...courses[id - 1], enrollCount: enrolled ? 47 : 31 },
        sections: [
          {
            id: 101,
            title: "第一章：学习与实践",
            resources: [
              {
                id: 501,
                name: "课程阅读材料",
                type: "PDF",
                url: "/resources/course-note.pdf",
              },
            ],
          },
        ],
        unassignedResources: [],
      });
    }
    if (p === "/api/enroll/1/status")
      return options.statusError
        ? fulfillApi(route, {}, 500)
        : fulfillApi(route, { enrolled });
    if (p === "/api/enroll/1" && req.method() === "POST") {
      writes++;
      enrolled = true;
      return options.unknownWrite
        ? route.abort("failed")
        : fulfillApi(route, {});
    }
    if (p === "/api/stats/course/1")
      return fulfillApi(route, {
        enrollCount: enrolled ? 47 : 31,
        finishRate: null,
      });
    if (p.endsWith("/comments"))
      return fulfillApi(route, { items: [], total: 0 });
    if (p.endsWith("/rating"))
      return fulfillApi(route, { average: 4.5, count: 2, userScore: null });
    if (p.includes("learning-paths")) return fulfillApi(route, null);
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    return fulfillApi(route, []);
  });
  return { calls, writes: () => writes };
}
test("URL paging and return context, no implicit AI, unknown enrollment", async ({
  page,
}) => {
  const state = await setup(page, { enrollmentError: true });
  await page.goto("/courses?page=2&sort=hot&tag=计算机");
  await expect(page.locator(".course-card")).toHaveCount(12);
  await expect(
    page.getByText("报名状态加载失败，当前状态未知。"),
  ).toBeVisible();
  await expect(page.locator(".course-card").first()).toContainText("13");
  expect(state.calls.some((c) => c.includes("rerank"))).toBe(false);
  await page.locator(".course-card__open").first().click();
  await expect(page).toHaveURL(/returnTo=/);
  await page.locator(".back-link").click();
  await expect(page).toHaveURL(/page=2/);
  await expect(page.locator(".el-pager .number").nth(1)).toHaveClass(/is-active/);
  await page.goBack();
  await page.goForward();
  await expect(page.locator(".course-card")).toHaveCount(12);
});
test("unknown enrollment write rereads authoritative state without duplicate", async ({
  page,
}) => {
  const state = await setup(page, { unknownWrite: true });
  await page.goto("/course/1");
  const button = page.getByRole("button", { name: "加入课程", exact: true });
  await expect(button).toBeEnabled();
  await button.click();
  await expect(
    page.getByRole("button", { name: "已加入课程", exact: true }),
  ).toBeDisabled();
  expect(state.writes()).toBe(1);
  await expect(page.locator(".course-stats")).toContainText("47");
});
for (const error of [403, 404])
  test(`detail ${error}`, async ({ page }) => {
    await setup(page, { detailError: error });
    await page.goto("/course/1");
    await expect(
      page.getByText(error === 403 ? "无权访问此课程" : "课程已删除或不存在"),
    ).toBeVisible();
    await expect(page.locator(".content-wrapper")).toHaveCount(0);
  });
test("unknown status disables write", async ({ page }) => {
  await setup(page, { statusError: true });
  await page.goto("/course/1");
  await expect(page.getByText("报名状态未知，请先刷新确认。")).toBeVisible();
  await expect(
    page.getByRole("button", { name: "加入课程", exact: true }),
  ).toBeDisabled();
});
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`visual ${width} ${theme}`, async ({ page }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 1000 });
      for (const path of ["/courses", "/course/1"]) {
        await page.goto(path);
        await expect(
          page
            .locator(path === "/courses" ? ".course-card" : ".resource-item")
            .first(),
        ).toBeVisible();
        await page.evaluate(
          (value) => (document.documentElement.dataset.theme = value),
          theme,
        );
        await expect(page.locator(".el-loading-mask")).toHaveCount(0);
        expect(
          await page.evaluate(
            () => document.documentElement.scrollWidth <= window.innerWidth + 1,
          ),
        ).toBe(true);
        await page.screenshot({
          path: `${folder}/${path === "/courses" ? "courses" : "detail"}-${width}-${theme}.png`,
          fullPage: true,
          animations: "disabled",
        });
      }
    });
test("English long text at 200 percent and reduced motion", async ({
  page,
}) => {
  await setup(page);
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  await page.setViewportSize({ width: 768, height: 1100 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  for (const path of ["/courses", "/course/1"]) {
    await page.goto(path);
    await expect(
      page
        .locator(path === "/courses" ? ".course-card" : ".resource-item")
        .first(),
    ).toBeVisible();
    await page.evaluate(() => {
      document.documentElement.style.fontSize = "32px";
      document.querySelector("main h1").textContent =
        "Evidence based learning for interdisciplinary research and responsible practical application with extensive feedback";
    });
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth + 1,
      ),
    ).toBe(true);
    await page.screenshot({
      path: `${folder}/${path === "/courses" ? "courses" : "detail"}-english-200.png`,
      fullPage: true,
      animations: "disabled",
    });
  }
});

test("search empty then clear restores actual collection and keyboard focus", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/courses");
  await expect(page.locator(".course-card")).toHaveCount(12);
  await page.getByLabel("搜索课程", { exact: true }).fill("not-present");
  await page.getByRole("button", { name: "查找课程", exact: true }).click();
  await expect(page).toHaveURL(/kw=not-present/);
  await expect(page.locator(".course-card")).toHaveCount(0);
  await page.getByRole("button", { name: "清除筛选" }).click();
  await expect(page.locator(".course-card")).toHaveCount(12);
  await page.getByRole("button", { name: "已加入", exact: true }).click();
  await expect(page.locator(".course-card")).toHaveCount(1);
  await expect(page.locator(".course-card")).toContainText("42%");
  await page.locator(".course-card__open").focus();
  await expect(page.locator(".course-card__open")).toBeFocused();
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/\/course\/1/);
});
test("failed enrollment confirmed false can retry once; success refreshes count", async ({
  page,
}) => {
  const state = await setup(page);
  let failed = true;
  await page.route("**/api/enroll/1", (route) =>
    failed ? fulfillApi(route, {}, 500) : route.fallback(),
  );
  await page.goto("/course/1");
  const button = page.getByRole("button", { name: "加入课程", exact: true });
  await expect(button).toBeEnabled();
  await button.click();
  await expect(button).toBeEnabled();
  await expect(page.locator(".course-stats")).toContainText("31");
  failed = false;
  await button.click();
  await expect(
    page.getByRole("button", { name: "已加入课程", exact: true }),
  ).toBeDisabled();
  expect(state.writes()).toBe(1);
  await expect(page.locator(".course-stats")).toContainText("47");
});
test("comments and ratings local failures preserve course with retry", async ({
  page,
}) => {
  await setup(page);
  await page.route("**/api/courses/1/comments*", (route) =>
    fulfillApi(route, {}, 500),
  );
  await page.route("**/api/courses/1/rating", (route) =>
    fulfillApi(route, {}, 500),
  );
  await page.goto("/course/1");
  await expect(
    page.getByRole("heading", { name: courses[0].title, exact: true }),
  ).toBeVisible();
  await expect(page.getByText("评分暂不可用。")).toBeVisible();
  await page.getByRole("button", { name: "打开讨论" }).click();
  await expect(page.getByText("评论加载失败。").last()).toBeVisible();
});

test("rendered course text and keyboard focus meet contrast targets", async ({
  page,
}) => {
  await setup(page);
  const evidence = [];
  for (const theme of ["light", "dark"])
    for (const path of ["/courses", "/course/1"]) {
      await page.goto(path);
      await expect(
        page
          .locator(path === "/courses" ? ".course-card" : ".resource-item")
          .first(),
      ).toBeVisible();
      await expect(page.locator(".el-loading-mask")).toHaveCount(0);
      await page.evaluate(
        (theme) => (document.documentElement.dataset.theme = theme),
        theme,
      );
      await page.waitForTimeout(350);
      const values = await page.evaluate((path) => {
        const rgba = (value) => {
          const numbers = value.match(/[\d.]+/g)?.map(Number) || [0, 0, 0];
          return [numbers[0], numbers[1], numbers[2], numbers[3] ?? 1];
        };
        const blend = (a, b) => [
          ...a.slice(0, 3).map((v, i) => v * a[3] + b[i] * (1 - a[3])),
          1,
        ];
        const bg = (element) => {
          let result = [255, 255, 255, 1];
          const parents = [];
          for (let el = element; el; el = el.parentElement) parents.unshift(el);
          for (const el of parents)
            result = blend(
              rgba(window.getComputedStyle(el).backgroundColor),
              result,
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
        const selectors =
          path === "/courses"
            ? [
                ".courses-page h1",
                ".courses-page header p",
                ".course-card h2",
                ".course-card p",
                ".course-result",
                ".courses-page .el-button--primary",
              ]
            : [
                ".course-title",
                ".course-desc",
                ".back-link",
                ".teacher-label",
                ".category-tag",
                ".course-detail-page .el-button--primary",
              ];
        const values = selectors.map((selector) => {
          const el = document.querySelector(selector);
          return {
            selector,
            ratio: ratio(
              blend(rgba(window.getComputedStyle(el).color), bg(el)),
              bg(el),
            ),
          };
        });
        const focus = document.querySelector(
          path === "/courses" ? ".course-card__open" : ".back-link",
        );
        focus.focus();
        values.push({
          selector: "focus",
          ratio: ratio(
            rgba(window.getComputedStyle(focus).outlineColor),
            bg(focus),
          ),
        });
        return values;
      }, path);
      for (const item of values)
        expect(
          item.ratio,
          `${theme} ${path} ${item.selector}`,
        ).toBeGreaterThanOrEqual(item.selector === "focus" ? 3 : 4.5);
      const link = page
        .locator(path === "/courses" ? ".course-card__open" : ".back-link")
        .first();
      await link.focus();
      await expect(link).toBeFocused();
      expect(
        await link.evaluate((el) => window.getComputedStyle(el).outlineWidth),
      ).toBe("3px");
      evidence.push({ theme, path, values });
    }
  await test.info().attach("rendered-contrast.json", {
    body: JSON.stringify(evidence, null, 2),
    contentType: "application/json",
  });
});

test("unpublished discussion draft blocks leaving and survives drawer close", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/course/1");
  await page.getByRole("button", { name: "打开讨论" }).click();
  await page.locator("#course-comment-input").fill("draft remains");
  await page.keyboard.press("Escape");
  await expect(page.locator("#course-comment-input")).not.toBeVisible();
  page.once("dialog", (dialog) => dialog.dismiss());
  await page.locator(".back-link").click();
  await expect(page).toHaveURL(/\/course\/1$/);
  await page.getByRole("button", { name: "打开讨论" }).click();
  await expect(page.locator("#course-comment-input")).toHaveValue(
    "draft remains",
  );
});

for (const code of [403, 404, 500])
  test(`fix1 post enrollment detail ${code} clears stale body and avoids success`, async ({
    page,
  }) => {
    const state = await setup(page);
    let fail = true;
    await page.route("**/api/courses/1", (route) =>
      state.writes() > 0 && fail
        ? fulfillApi(route, {}, code)
        : route.fallback(),
    );
    await page.goto("/course/1");
    await expect(
      page.getByRole("button", { name: "加入课程", exact: true }),
    ).toBeEnabled();
    await page.getByRole("button", { name: "加入课程", exact: true }).click();
    await expect(
      page.getByText(
        code === 403
          ? "无权访问此课程"
          : code === 404
            ? "课程已删除或不存在"
            : "报名已确认，详情同步失败。请刷新详情后继续。",
      ),
    ).toBeVisible();
    await expect(page.locator(".resource-item")).toHaveCount(0);
    await expect(
      page.getByRole("heading", { name: courses[0].title, exact: true }),
    ).toHaveCount(0);
    await expect(page.locator(".el-message--success")).toHaveCount(0);
    fail = false;
    await page.getByRole("button", { name: /重\s*试/, exact: true }).click();
    await expect(
      page.getByRole("heading", { name: courses[0].title, exact: true }),
    ).toBeVisible();
    await expect(
      page.getByRole("button", { name: "已加入课程", exact: true }),
    ).toBeDisabled();
    expect(state.writes()).toBe(1);
  });
test("fix1 teacher and description searches preserve server paging and clear enrollment filter", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/courses?kw=林老师&page=2");
  await expect(page.locator(".course-card")).toHaveCount(12);
  await expect(page.locator(".course-result")).toContainText("25");
  await page.goto("/courses?kw=阅读章节&page=3");
  await expect(page.locator(".course-card")).toHaveCount(1);
  await expect(page.locator(".course-result")).toContainText("25");
  await page.goto("/courses?filter=enrolled&kw=not-present");
  await expect(page.locator(".course-card")).toHaveCount(0);
  await page.getByRole("button", { name: "清除筛选", exact: true }).click();
  await expect(page).not.toHaveURL(/filter=/);
  await expect(page.locator(".course-card")).toHaveCount(12);
});
test("fix1 section retry preserves unpublished closed drawer draft", async ({
  page,
}) => {
  await setup(page);
  await page.route("**/api/courses/1", (route) =>
    fulfillApi(route, {
      course: courses[0],
      sections: [],
      unassignedResources: [],
    }),
  );
  let attempts = 0;
  await page.route("**/api/courses/1/sections", (route) =>
    ++attempts === 1
      ? fulfillApi(route, {}, 500)
      : fulfillApi(route, [
          { id: 101, title: "Recovered section", resources: [] },
        ]),
  );
  await page.goto("/course/1");
  await expect(
    page.getByText("章节加载失败，无法确认资源是否为空。"),
  ).toBeVisible();
  await page.getByRole("button", { name: "打开讨论" }).click();
  await page
    .locator("#course-comment-input")
    .fill("do not discard on section retry");
  await page.keyboard.press("Escape");
  await expect(page.locator("#course-comment-input")).not.toBeVisible();
  await page
    .locator(".sections-container")
    .getByRole("button", { name: /重\s*试/ })
    .click();
  await expect(
    page.getByRole("heading", { name: "Recovered section" }),
  ).toBeVisible();
  await page.getByRole("button", { name: "打开讨论" }).click();
  await expect(page.locator("#course-comment-input")).toHaveValue(
    "do not discard on section retry",
  );
  expect(attempts).toBe(2);
});
test("fix1 missing progress is unavailable while server-backed progress supports actual lifecycle", async ({
  page,
}) => {
  await setup(page);
  await page.route("**/api/enrollments", (route) =>
    fulfillApi(route, [{ ...courses[0], progress: null }]),
  );
  await page.goto("/courses?filter=completed");
  await expect(
    page.getByText(
      "部分课程个人进度不可用，无法确认当前筛选结果。请清除筛选或重试。",
    ),
  ).toBeVisible();
  await expect(page.locator(".el-empty")).toHaveCount(0);
});

test("fix1 authoritative enrollment progress 0/50/100 drives lifecycle filters and true count", async ({
  page,
}) => {
  await setup(page);
  await page.route("**/api/enrollments", (route) =>
    fulfillApi(route, [
      { ...courses[0], progress: 0 },
      { ...courses[1], progress: 50 },
      { ...courses[2], progress: 100 },
    ]),
  );
  await page.goto("/courses?filter=ongoing");
  await expect(page.locator(".course-card")).toHaveCount(2);
  await expect(page.locator(".course-card").first()).toContainText("0%");
  await expect(page.locator(".course-card").nth(1)).toContainText("50%");
  await page.getByRole("button", { name: "已完成", exact: true }).click();
  await expect(page.locator(".course-card")).toHaveCount(1);
  await expect(page.locator(".course-card")).toContainText("100%");
  await expect(page.locator(".course-result")).toContainText("1");
});

for (const writeOutcome of ["unknown", "failed"])
  for (const statusOutcome of ["false", "failed"])
    test(`fix2 ${writeOutcome} write, ${statusOutcome} status and detail 500 stays unconfirmed`, async ({
      page,
    }) => {
      await setup(page);
      let posted = false;
      await page.route("**/api/enroll/1", (route) => {
        posted = true;
        return writeOutcome === "unknown"
          ? route.abort("failed")
          : fulfillApi(route, {}, 500);
      });
      await page.route("**/api/enroll/1/status", (route) =>
        posted && statusOutcome === "failed"
          ? fulfillApi(route, {}, 500)
          : fulfillApi(route, { enrolled: false }),
      );
      await page.route("**/api/courses/1", (route) =>
        posted ? fulfillApi(route, {}, 500) : route.fallback(),
      );
      await page.goto("/course/1");
      await page.getByRole("button", { name: "加入课程", exact: true }).click();
      await expect(
        page.getByText(
          "报名结果尚未确认，详情读取失败。请刷新详情核实报名状态。",
        ),
      ).toBeVisible();
      await expect(
        page.getByText("报名已确认，详情同步失败。请刷新详情后继续。"),
      ).toHaveCount(0);
      await expect(page.locator(".el-message--success")).toHaveCount(0);
    });
test("fix2 enrollment detail 500 and read-only retry preserve closed discussion draft", async ({
  page,
}) => {
  const state = await setup(page);
  let fail = true;
  await page.route("**/api/courses/1", (route) =>
    state.writes() > 0 && fail ? fulfillApi(route, {}, 500) : route.fallback(),
  );
  await page.goto("/course/1");
  await page.getByRole("button", { name: "打开讨论" }).click();
  await page
    .locator("#course-comment-input")
    .fill("draft survives enrollment sync failure");
  await page.keyboard.press("Escape");
  await page.getByRole("button", { name: "加入课程", exact: true }).click();
  await expect(
    page.getByText("报名已确认，详情同步失败。请刷新详情后继续。"),
  ).toBeVisible();
  fail = false;
  await page.getByRole("button", { name: /重\s*试/, exact: true }).click();
  await page.getByRole("button", { name: "打开讨论" }).click();
  await expect(page.locator("#course-comment-input")).toHaveValue(
    "draft survives enrollment sync failure",
  );
  expect(state.writes()).toBe(1);
});
