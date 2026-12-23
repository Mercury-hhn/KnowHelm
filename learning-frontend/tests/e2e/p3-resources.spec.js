import { test, expect } from "@playwright/test";
import { readFileSync, mkdirSync, writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/p3-resources-screenshots";
const media = readFileSync(
  "D:/biyesheji/xuexitong/.local/teaching-core/p3-resources-synthetic.mp4",
);
mkdirSync(folder, { recursive: true });
async function setup(page, options = {}) {
  await seedSession(page, { id: 2, username: "student01", role: "STUDENT" });
  const calls = [];
  let comments = [],
    sectionProgress = 0;
  await page.addInitScript(() => {
    window.__revoked = [];
    const revoke = URL.revokeObjectURL.bind(URL);
    URL.revokeObjectURL = (url) => {
      window.__revoked.push(url);
      revoke(url);
    };
  });
  await page.route("**/*", async (route) => {
    const req = route.request(),
      p = new URL(req.url()).pathname;
    if (p.startsWith("/files/")) {
      calls.push(`${req.method()} ${p}`);
      expect(req.headers().authorization).toBe("Bearer playwright-token");
      if (options.missing)
        return route.fulfill({ status: 404, body: "missing" });
      if (options.corrupt)
        return route.fulfill({
          contentType: "video/mp4",
          body: "invalid media",
        });
      if (p.endsWith(".pdf"))
        return route.fulfill({
          contentType: "application/pdf",
          body: "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF",
        });
      if (options.denied) return route.fulfill({ status: 403, body: "denied" });
      if (p.endsWith(".mp4"))
        return route.fulfill({ contentType: "video/mp4", body: media });
      if (p.endsWith(".mp3"))
        return route.fulfill({ contentType: "audio/mp4", body: media });
      return route.fulfill({
        contentType: "text/plain",
        body: "Trusted text <script>alert(1)</script>.",
      });
    }
    if (!p.startsWith("/api/")) return route.continue();
    calls.push(`${req.method()} ${p}`);
    if (p === "/api/auth/me")
      return fulfillApi(route, {
        id: 2,
        username: "student01",
        role: "STUDENT",
      });
    if (p === "/api/progress") {
      if (options.failCompletion) return fulfillApi(route, null, 500);
      sectionProgress = req.postDataJSON().progress;
      return fulfillApi(route, null);
    }
    if (p === "/api/progress/course/1")
      return fulfillApi(route, { 101: sectionProgress });
    if (p === "/api/enrollments")
      return fulfillApi(route, [{ id: 1, progress: sectionProgress }]);
    if (p === "/api/quizzes/course/1")
      return options.quizFailed
        ? fulfillApi(route, null, 500)
        : fulfillApi(route, [
            {
              id: 9,
              title: "Published course assessment",
              status: "PUBLISHED",
            },
            { id: 10, title: "Hidden draft", status: "DRAFT" },
          ]);
    if (p === "/api/learn/video/501/progress")
      return fulfillApi(route, {
        currentTime: 0,
        duration: 3,
        completed: false,
      });
    if (/^\/api\/comments\/\d+\/like$/.test(p)) {
      const liked = req.method() === "POST";
      if (comments[0]) {
        comments[0].isLiked = liked;
        comments[0].likes = liked ? 1 : 0;
      }
      return fulfillApi(route, { liked, likes: liked ? 1 : 0 });
    }
    if (p.startsWith("/api/study-sessions"))
      return fulfillApi(route, {
        sessionId: 11,
        status: p.endsWith("/pause")
          ? "PAUSED"
          : p.endsWith("/finish")
            ? "COMPLETED"
            : "ACTIVE",
        durationSeconds: 2,
      });
    if (/^\/api\/courses\/\d+$/.test(p))
      return fulfillApi(route, {
        title: "Resource course",
        sections: [
          {
            id: 101,
            resources: [
              {
                id: 501,
                name: "First video",
                url: "/files/courseware/lesson.mp4",
              },
              { id: 502, name: "Text reading", url: "/files/note.txt" },
            ],
          },
        ],
      });
    if (
      /^\/api\/courses\/\d+\/comments\/\d+$/.test(p) &&
      req.method() === "DELETE"
    ) {
      comments = [];
      return fulfillApi(route, null);
    }
    if (/^\/api\/courses\/\d+\/comments$/.test(p)) {
      if (req.method() === "POST") {
        if (options.failPost) return fulfillApi(route, null, 500);
        comments.unshift({
          id: 1,
          userId: 2,
          username: "student01",
          content: req.postDataJSON().content,
          likes: 0,
        });
        return fulfillApi(route, comments[0]);
      }
      return fulfillApi(route, { items: comments, total: comments.length });
    }
    if (
      p.startsWith("/api/notifications") ||
      p.startsWith("/api/messages") ||
      p.startsWith("/api/notices") ||
      p.startsWith("/api/dashboard") ||
      p.startsWith("/api/assistant") ||
      p.startsWith("/api/calendar") ||
      p.startsWith("/api/todos")
    )
      return fulfillApi(route, []);
    throw new Error(`Unexpected API ${req.method()} ${p}`);
  });
  return calls;
}
const resource =
  "/resources/courseware/lesson.mp4?courseId=1&sectionId=101&resourceId=501&from=%2Fcourse%2F1";
test("authenticated MP4 actually plays; ended payload and revoke on SPA navigation", async ({
  page,
}) => {
  const calls = await setup(page);
  await page.goto(resource);
  const video = page.locator("video.resource-video");
  await expect(video).toHaveAttribute("src", /^blob:/);
  await video.evaluate((v) => v.play());
  await expect
    .poll(() => video.evaluate((v) => v.currentTime))
    .toBeGreaterThan(0.15);
  await expect(
    page.getByRole("link", { name: "Published course assessment" }),
  ).toHaveAttribute("href", "/quiz/9/attempt");
  await expect(page.getByText("Hidden draft")).toHaveCount(0);
  await video.evaluate((v) => {
    v.currentTime = v.duration - 0.1;
  });
  await expect
    .poll(
      () =>
        calls.filter((c) => c === "POST /api/learn/video/501/progress").length,
    )
    .toBeGreaterThan(0);
  await page.getByRole("link", { name: "Text reading", exact: true }).click();
  await expect(page.locator(".text-preview")).toBeVisible();
  await expect
    .poll(() => page.evaluate(() => window.__revoked.length))
    .toBeGreaterThan(0);
  expect(calls.some((c) => c.startsWith("HEAD"))).toBe(false);
});
test("403 retry and failed completion never display confirmed success", async ({
  page,
}) => {
  await setup(page, { denied: true, failCompletion: true, quizFailed: true });
  await page.goto(resource);
  await expect(
    page.getByText("没有资源访问权限（403），请检查报名或联系教师。"),
  ).toBeVisible();
  await expect(page.getByText("课程测验加载失败。")).toBeVisible();
  await page.getByRole("button", { name: "自报本节完成" }).click();
  await expect(
    page.getByText("结果尚未确认，请重新加载后再试。"),
  ).toBeVisible();
  await expect(page.locator(".hero-stats")).not.toContainText("100%");
  await expect(page.locator(".quiz-option")).toHaveCount(0);
});
test("text safely rendered, external safe link, course return is guarded", async ({
  page,
}) => {
  await setup(page);
  await page.goto(
    "/resources/note.txt?courseId=1&sourceUrl=%2Ffiles%2Fnote.txt&from=https%3A%2F%2Fevil.example",
  );
  await expect(page.locator(".text-preview")).toContainText(
    "<script>alert(1)</script>",
  );
  await expect(page.locator(".back-link")).toHaveAttribute("href", "/courses");
  await page.goto(
    "/resources/reference.url?sourceUrl=https%3A%2F%2Fexample.com%2Farticle",
  );
  await expect(
    page.getByRole("link", { name: "在新窗口打开外部资源" }),
  ).toHaveAttribute("rel", "noopener noreferrer");
});
test("discussion failed post retains draft across course navigation and real post uses plain text", async ({
  page,
}) => {
  await setup(page, { failPost: true });
  await page.goto("/course/1/discussion");
  await page.locator("textarea.compose-input").fill("My unsent <b>draft</b>");
  await page.getByRole("button", { name: "发布", exact: true }).click();
  await expect(page.locator("textarea.compose-input")).toHaveValue(
    "My unsent <b>draft</b>",
  );
  await page.goto("/course/2/discussion");
  await expect(page.locator("textarea.compose-input")).toHaveValue("");
  await page.goto("/course/1/discussion");
  await expect(page.locator("textarea.compose-input")).toHaveValue(
    "My unsent <b>draft</b>",
  );
});
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`screens ${width} ${theme}`, async ({ page }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 900 });
      await page.goto(resource);
      await page.evaluate((theme) => {
        document.documentElement.dataset.theme = theme;
      }, theme);
      await expect(page.locator("video.resource-video")).toHaveAttribute(
        "src",
        /^blob:/,
      );
      await page.screenshot({
        path: `${folder}/resource-${width}-${theme}.png`,
        fullPage: true,
      });
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth,
        ),
      ).toBe(true);
      await page.goto("/course/1/discussion");
      await page.locator("textarea.compose-input").fill("Draft keyboard check");
      await page.evaluate((theme) => {
        document.documentElement.dataset.theme = theme;
      }, theme);
      await page.locator("textarea.compose-input").focus();
      await page.screenshot({
        path: `${folder}/discussion-${width}-${theme}.png`,
        fullPage: true,
      });
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth,
        ),
      ).toBe(true);
    });
test("English 200 percent, reduced motion and forced colors remain keyboard usable", async ({
  page,
}) => {
  await setup(page);
  await page.emulateMedia({ reducedMotion: "reduce", forcedColors: "active" });
  await page.setViewportSize({ width: 390, height: 700 });
  await page.goto("/course/1/discussion");
  await page.evaluate(async () => {
    const module = await import("/src/i18n.js");
    module.i18n.global.locale.value = "en-US";
  });
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "200%";
  });
  await page
    .locator("textarea.compose-input")
    .fill(
      "A long English discussion draft that remains available while keyboard focus moves through controls.",
    );
  await page.locator("textarea.compose-input").press("Tab");
  await expect(page.locator("textarea.compose-input")).not.toBeFocused();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: `${folder}/discussion-english-200-forced.png`,
    fullPage: true,
  });
});

test("audio plays, PDF uses authenticated blob, and decode error can retry", async ({
  page,
}) => {
  const options = {};
  await setup(page, options);
  await page.goto(
    "/resources/lesson.mp3?courseId=1&sourceUrl=%2Ffiles%2Flesson.mp3",
  );
  const audio = page.locator("audio");
  await expect(audio).toHaveAttribute("src", /^blob:/);
  await audio.evaluate((a) => a.play());
  await expect
    .poll(() => audio.evaluate((a) => a.currentTime))
    .toBeGreaterThan(0.1);
  await page.goto(
    "/resources/lesson.pdf?courseId=1&sourceUrl=%2Ffiles%2Flesson.pdf",
  );
  await expect(page.locator("iframe.resource-pdf")).toHaveAttribute(
    "src",
    /^blob:/,
  );
  options.corrupt = true;
  await page.goto(resource);
  await expect(page.locator(".preview-empty--warning")).toBeVisible();
  options.corrupt = false;
  await page.getByRole("button", { name: /重\s*试/ }).click();
  await expect(page.locator("video")).toHaveAttribute("src", /^blob:/);
  await page.locator("video").evaluate((v) => v.play());
  await expect
    .poll(() => page.locator("video").evaluate((v) => v.currentTime))
    .toBeGreaterThan(0.1);
});
test("missing file retry, successful self-report reload and real discussion actions", async ({
  page,
}) => {
  const options = { missing: true };
  const calls = await setup(page, options);
  await page.goto(resource);
  await expect(page.locator(".preview-empty--warning")).toBeVisible();
  options.missing = false;
  await page.getByRole("button", { name: /重\s*试/ }).click();
  await expect(page.locator("video")).toHaveAttribute("src", /^blob:/);
  await page.getByRole("button", { name: "自报本节完成", exact: true }).click();
  await expect(page.locator(".hero-stats")).toContainText("100%");
  expect(
    calls.filter((c) => c === "GET /api/progress/course/1").length,
  ).toBeGreaterThan(1);
  await page.goto("/course/1/discussion");
  await page.locator("textarea.compose-input").fill("Plain <b>discussion</b>");
  await page.getByRole("button", { name: "发布", exact: true }).click();
  await expect(page.locator(".comment-body")).toHaveText(
    "Plain <b>discussion</b>",
  );
  await expect(page.locator(".comment-body b")).toHaveCount(0);
  await page.getByRole("button", { name: "点赞讨论", exact: true }).click();
  await expect(page.locator(".like-btn")).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await page.getByRole("button", { name: "点赞讨论", exact: true }).click();
  await expect(page.locator(".like-btn")).toHaveAttribute(
    "aria-pressed",
    "false",
  );
  await page.getByRole("button", { name: "删除讨论", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await page
    .getByRole("dialog")
    .getByRole("button", { name: /取\s*消/ })
    .click();
  await expect(page.locator(".comment-body")).toHaveCount(1);
  expect(
    calls.filter((c) => c.startsWith("DELETE /api/courses/1/comments/1")),
  ).toHaveLength(0);
  await page.getByRole("button", { name: "删除讨论", exact: true }).click();
  await page
    .getByRole("dialog")
    .getByRole("button", { name: /确\s*认/ })
    .click();
  await expect(page.locator(".comment-body")).toHaveCount(0);
  expect(
    calls.filter((c) => c.startsWith("DELETE /api/courses/1/comments/1")),
  ).toHaveLength(1);
});

test("computed text and focus contrast in both themes, resource English 200 and landscape keyboard", async ({
  page,
}) => {
  await setup(page);
  const results = [];
  for (const theme of ["light", "dark"]) {
    await page.goto(resource);
    await page.evaluate((theme) => {
      document.documentElement.dataset.theme = theme;
    }, theme);
    await expect(page.locator(".panel").first()).toBeVisible();
    const contrast = await page.evaluate(() => {
      const linear = (value) => {
        const n = value / 255;
        return n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4;
      };
      const luminance = (color) => {
        const rgb = color
          .match(/[\d.]+/g)
          .slice(0, 3)
          .map(Number)
          .map(linear);
        return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
      };
      const ratio = (a, b) => {
        const x = luminance(a),
          y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
      };
      const panel = window.getComputedStyle(document.querySelector(".panel"));
      const text = window.getComputedStyle(
        document.querySelector(".panel-subtitle"),
      );
      const link = window.getComputedStyle(
        document.querySelector(".back-link"),
      );
      const pageStyle = window.getComputedStyle(
        document.querySelector(".resource-study-page"),
      );
      return {
        body: ratio(text.color, panel.backgroundColor),
        link: ratio(link.color, pageStyle.backgroundColor),
        focus: ratio(link.color, panel.backgroundColor),
      };
    });
    results.push({ theme, ...contrast });
    expect(contrast.body).toBeGreaterThanOrEqual(4.5);
    expect(contrast.link).toBeGreaterThanOrEqual(4.5);
    expect(contrast.focus).toBeGreaterThanOrEqual(3);
  }
  writeFileSync(`${folder}/contrast.json`, JSON.stringify(results, null, 2));
  await page.setViewportSize({ width: 390, height: 700 });
  await page.goto(
    "/resources/a-long-English-learning-resource-with-context-and-reflection.mp4?courseId=1&resourceId=501&sourceUrl=%2Ffiles%2Flesson.mp4",
  );
  await page.evaluate(async () => {
    const { i18n } = await import("/src/i18n.js");
    i18n.global.locale.value = "en-US";
    document.documentElement.style.fontSize = "200%";
  });
  await expect(page.locator(".quiz-panel")).toBeVisible();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.locator("textarea.notes-input").focus();
  await page.screenshot({
    path: `${folder}/resource-english-200.png`,
    fullPage: true,
  });
  await page.setViewportSize({ width: 844, height: 390 });
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "100%";
  });
  await page.locator("video").scrollIntoViewIfNeeded();
  await page.screenshot({
    path: `${folder}/resource-landscape.png`,
    fullPage: true,
  });
});
