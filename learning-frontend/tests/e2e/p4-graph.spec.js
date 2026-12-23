import { test, expect } from "@playwright/test";
import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const output = resolve(
  process.cwd(),
  "../.local/teaching-core/p4-graph-browser",
);
mkdirSync(output, { recursive: true });
const entities = [
  {
    id: 1,
    name: "Synthetic concept with a very long descriptive name for wrapping",
    type: "CONCEPT",
    description:
      "Synthetic explanation that remains available in the keyboard accessible list.",
    sectionId: 77,
  },
  {
    id: 2,
    name: "Synthetic skill",
    type: "SKILL",
    description: "A second synthetic description.",
  },
];
const graph = {
  nodes: entities,
  links: [{ source: 1, target: 2, label: "requires" }],
};
async function setup(page, options = {}) {
  await seedSession(page, { id: 7, username: "teacher01", role: "TEACHER" });
  await page.addInitScript(() => localStorage.setItem("locale", "en-US"));
  const state = {
    deny: false,
    empty: false,
    saveBody: null,
    saveResponse: { entityCount: 1, relationCount: 0 },
    posts: [],
    ...options,
  };
  await page.route("**/api/**", async (route) => {
    const request = route.request(),
      url = new URL(request.url()),
      path = url.pathname;
    if (path === "/api/auth/me")
      return fulfillApi(route, {
        id: 7,
        username: "teacher01",
        role: "TEACHER",
      });
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 10, title: "Synthetic course A" },
        { id: 20, title: "Synthetic course B" },
      ]);
    if (path === "/api/sections")
      return fulfillApi(route, {
        records: [{ id: 77, courseId: 10, title: "Synthetic section" }],
      });
    if (path === "/api/resources") return fulfillApi(route, { records: [] });
    if (path === "/api/knowledge-graph/data") {
      const course = Number(url.searchParams.get("courseId"));
      if (state.delayCourse === course) {
        await new Promise((resolve) => {
          state.releaseGraph = resolve;
        });
        return fulfillApi(route, {
          nodes: [{ id: 99, name: "Stale old course", type: "CONCEPT" }],
          links: [],
        });
      }
      if (state.deny) return fulfillApi(route, null, 403);
      return fulfillApi(
        route,
        state.empty
          ? { nodes: [], links: [] }
          : state.large
            ? {
                nodes: Array.from({ length: 240 }, (_, index) => ({
                  id: index + 1,
                  name: `Synthetic large node ${String(index).padStart(3, "0")}`,
                  type: "CONCEPT",
                  description: "Synthetic large graph description",
                })),
                links: [],
              }
            : graph,
      );
    }
    if (path === "/api/knowledge-graph/search")
      return fulfillApi(route, [entities[0]]);
    if (path === "/api/knowledge-graph/extract") {
      state.posts.push(path);
      return fulfillApi(route, {
        mock: false,
        extractionToken: "synthetic-ticket",
        entities: [{ name: "Synthetic extracted concept", type: "CONCEPT" }],
        relations: [],
      });
    }
    if (path === "/api/knowledge-graph/save") {
      state.posts.push(path);
      state.saveBody = request.postDataJSON();
      return fulfillApi(route, state.saveResponse);
    }
    if (path === "/api/knowledge-graph/qa") {
      state.posts.push(path);
      if (state.delayQa)
        await new Promise((resolve) => {
          state.releaseQa = resolve;
        });
      return fulfillApi(route, {
        answer: "Synthetic late answer",
        relatedEntities: [],
      });
    }
    return fulfillApi(route, []);
  });
  return state;
}
async function choose(page, title = "Synthetic course A") {
  await page.getByTestId("knowledge-course-select").click();
  await page.getByRole("option", { name: title, exact: true }).click();
}
async function preview(page) {
  await page.getByTestId("knowledge-extract-button").click();
  const dialog = page.getByRole("dialog");
  await dialog
    .locator("textarea")
    .fill("Synthetic course text with a concept.");
  await dialog
    .getByRole("button", { name: "Start extraction", exact: true })
    .click();
  await expect(page.locator(".entities-preview")).toBeVisible();
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    test(`graph ${width} ${theme} list and keyboard`, async ({ page }) => {
      await setup(page);
      await page.setViewportSize({ width, height: 950 });
      await page.emulateMedia({ reducedMotion: "reduce" });
      await page.goto("/teach/knowledge-graph");
      await choose(page);
      await page.evaluate(
        (value) => (document.documentElement.dataset.theme = value),
        theme,
      );
      await expect(page.locator(".graph-list__item")).toHaveCount(2);
      await expect(page.locator("circle.graph-node")).toHaveCount(2);
      const row = page.locator(".graph-list__item").first();
      await row.focus();
      await page.keyboard.press("Enter");
      await expect(page.locator(".node-detail-title strong")).toContainText(
        "Synthetic concept",
      );
      await page.evaluate(() => window.scrollTo(0, 0));
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      ).toBe(true);
      await page.screenshot({
        path: resolve(output, `${width}-${theme}.png`),
        fullPage: true,
      });
    });
test("graph permission failure is unknown and GET retry restores the real list", async ({
  page,
}) => {
  const state = await setup(page, { deny: true });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await expect(page.locator(".graph-card [role=alert]")).toContainText(
    "could not be loaded",
  );
  await expect(page.locator(".header-insights")).toContainText("—");
  await expect(page.locator(".graph-list__item")).toHaveCount(0);
  state.deny = false;
  await page
    .locator(".graph-card")
    .getByRole("button", { name: "Retry", exact: true })
    .click();
  await expect(page.locator(".graph-list__item")).toHaveCount(2);
});
test("late old course response cannot populate another course", async ({
  page,
}) => {
  const state = await setup(page, { delayCourse: 10 });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await expect.poll(() => Boolean(state.releaseGraph)).toBe(true);
  await choose(page, "Synthetic course B");
  await expect(page.locator(".graph-list__item")).toHaveCount(2);
  state.releaseGraph();
  await expect(page.getByText("Stale old course", { exact: true })).toHaveCount(
    0,
  );
});
test("unknown save keeps preview and never repeats POST during GET verification", async ({
  page,
}) => {
  const state = await setup(page, { saveResponse: {} });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await preview(page);
  const dialog = page.getByRole("dialog");
  await dialog
    .getByRole("button", { name: "Save to graph", exact: true })
    .click();
  await expect(dialog.locator(".save-recovery")).toContainText("unknown");
  await expect(
    dialog.getByRole("button", { name: "Save to graph", exact: true }),
  ).toBeDisabled();
  await dialog.getByRole("button", { name: "Refresh", exact: true }).click();
  await expect(dialog.locator(".entities-preview")).toBeVisible();
  expect(state.posts.filter((path) => path.endsWith("/save"))).toHaveLength(1);
});
test("valid synthetic save sends scoped ticket and confirms actual counts", async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await preview(page);
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Save to graph", exact: true })
    .click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(state.saveBody).toMatchObject({
    courseId: 10,
    extractionToken: "synthetic-ticket",
    sectionId: null,
    resourceId: null,
  });
  expect(state.posts.filter((path) => path.endsWith("/save"))).toHaveLength(1);
});
test("QA stop ignores the late answer and keeps one request", async ({
  page,
}) => {
  const state = await setup(page, { delayQa: true });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await page.locator(".qa-input-row input").fill("Synthetic question");
  await page
    .locator(".qa-input-row")
    .getByRole("button", { name: "Ask", exact: true })
    .click();
  await expect.poll(() => Boolean(state.releaseQa)).toBe(true);
  await page.getByRole("button", { name: "Stop waiting", exact: true }).click();
  state.releaseQa();
  await expect(
    page.getByText("Synthetic late answer", { exact: true }),
  ).toHaveCount(0);
  expect(state.posts.filter((path) => path.endsWith("/qa"))).toHaveLength(1);
});
test("empty graph differs from failure and keyboard search uses real response", async ({
  page,
}) => {
  await setup(page, { empty: true });
  await page.setViewportSize({ width: 390, height: 800 });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await expect(page.locator(".graph-card [role=alert]")).toHaveCount(0);
  await expect(page.locator(".graph-card .empty-state")).toBeVisible();
  await page.locator(".control-field--search input").fill("Synthetic");
  await page.locator(".control-field--search input").press("Enter");
  await expect(page.locator(".result-item")).toHaveCount(1);
  await page.screenshot({
    path: resolve(output, "390-empty.png"),
    fullPage: true,
  });
});
test("actual 200 percent text remains scrollable with no horizontal overflow", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 390, height: 950 });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  const result = await page.evaluate(() => {
    const root = document.querySelector(".knowledge-graph-page");
    const snapshots = [...root.querySelectorAll("*")]
      .filter(
        (el) =>
          el.textContent.trim() &&
          el.getBoundingClientRect().width &&
          window.getComputedStyle(el).fontSize,
      )
      .map((el) => [
        el,
        window.getComputedStyle(el).fontSize,
        window.getComputedStyle(el).lineHeight,
      ]);
    const before = window.getComputedStyle(
      root.querySelector(".page-subtitle"),
    ).fontSize;
    for (const [el, size, line] of snapshots) {
      el.style.setProperty(
        "font-size",
        `${parseFloat(size) * 2}px`,
        "important",
      );
      if (line !== "normal")
        el.style.setProperty(
          "line-height",
          `${parseFloat(line) * 2}px`,
          "important",
        );
    }
    return {
      before,
      after: window.getComputedStyle(root.querySelector(".page-subtitle"))
        .fontSize,
    };
  });
  expect(parseFloat(result.after)).toBe(parseFloat(result.before) * 2);
  const geometry = await page.locator(".graph-list__item").evaluateAll((rows) =>
    rows.map((row) => ({
      rowBottom: row.getBoundingClientRect().bottom,
      contentBottom: row
        .querySelector(".graph-list__copy")
        .getBoundingClientRect().bottom,
      width: row.clientWidth,
      scrollWidth: row.scrollWidth,
    })),
  );
  for (const row of geometry) {
    expect(row.contentBottom).toBeLessThanOrEqual(row.rowBottom);
    expect(row.scrollWidth).toBeLessThanOrEqual(row.width + 1);
  }
  writeFileSync(
    resolve(output, "text200-geometry.json"),
    JSON.stringify(geometry),
  );
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth + 1,
    ),
  ).toBe(true);
  writeFileSync(resolve(output, "text200.json"), JSON.stringify(result));
  await page.screenshot({
    path: resolve(output, "390-text200.png"),
    fullPage: true,
  });
});

test("raw material is preserved when a course change is cancelled", async ({
  page,
}) => {
  await setup(page);
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await page.getByTestId("knowledge-extract-button").click();
  const input = page.getByRole("dialog").locator("textarea");
  await input.fill("Unsaved synthetic raw material");
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Cancel", exact: true })
    .click();
  await choose(page, "Synthetic course B");
  const confirm = page.getByRole("dialog");
  await expect(confirm).toContainText("discard this local preview");
  await confirm.getByRole("button", { name: "Cancel", exact: true }).click();
  await expect(page.getByTestId("knowledge-course-select")).toContainText(
    "Synthetic course A",
  );
  await page.getByTestId("knowledge-extract-button").click();
  await expect(page.getByRole("dialog").locator("textarea")).toHaveValue(
    "Unsaved synthetic raw material",
  );
});
test("reduced motion remains static after dragging a graph node", async ({
  page,
}) => {
  await setup(page);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  const node = page.locator("circle.graph-node").first();
  await expect(node).toBeVisible();
  const box = await node.boundingBox();
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(
    box.x + box.width / 2 + 45,
    box.y + box.height / 2 + 25,
    { steps: 3 },
  );
  await page.mouse.up();
  const positions = () =>
    page
      .locator("circle.graph-node")
      .evaluateAll((nodes) =>
        nodes.map((n) => [n.getAttribute("cx"), n.getAttribute("cy")]),
      );
  const before = await positions();
  await page.waitForTimeout(350);
  expect(await positions()).toEqual(before);
});
test("large synthetic graph retains the full keyboard accessible semantic list", async ({
  page,
}) => {
  await setup(page, { large: true });
  await page.setViewportSize({ width: 1440, height: 950 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  await expect(page.locator(".graph-list__item")).toHaveCount(240);
  await expect(page.locator("circle.graph-node")).toHaveCount(240);
  const last = page.locator(".graph-list__item").last();
  await last.focus();
  await page.keyboard.press("Enter");
  await expect(page.locator(".node-detail-title strong")).toHaveText(
    "Synthetic large node 239",
  );
  await page.screenshot({
    path: resolve(output, "1440-large.png"),
    fullPage: true,
  });
});
test("selected visible text has sufficient contrast in both graph themes", async ({
  page,
}) => {
  await setup(page);
  await page.setViewportSize({ width: 1440, height: 950 });
  await page.goto("/teach/knowledge-graph");
  await choose(page);
  const reports = [];
  for (const theme of ["light", "dark"]) {
    await page.evaluate(
      (value) => (document.documentElement.dataset.theme = value),
      theme,
    );
    await page.waitForTimeout(350);
    const samples = await page.evaluate(() => {
      const parse = (color) => {
        const v = (color.match(/[\d.]+/g) || []).map(Number);
        return [v[0] || 0, v[1] || 0, v[2] || 0, v.length === 4 ? v[3] : 1];
      };
      const blend = (a, b) => [
        a[0] * a[3] + b[0] * (1 - a[3]),
        a[1] * a[3] + b[1] * (1 - a[3]),
        a[2] * a[3] + b[2] * (1 - a[3]),
        1,
      ];
      const lum = (c) =>
        c
          .slice(0, 3)
          .map((v) => v / 255)
          .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
          .reduce((a, v, i) => a + v * [0.2126, 0.7152, 0.0722][i], 0);
      return [
        ...document.querySelectorAll(
          ".knowledge-graph-page .page-title,.knowledge-graph-page .page-subtitle,.header-insights span,.panel-kicker,.panel-heading h2,.panel-heading p,.control-field > span,.graph-status,.graph-list__copy strong,.graph-list__copy p,.graph-list__head span,.graph-list__meta .el-tag__content,.qa-kicker,.qa-header h3,.node-detail-empty p,.legend-item > span:last-child",
        ),
      ]
        .filter(
          (el) =>
            el.textContent.trim() &&
            el.getBoundingClientRect().width &&
            el.getBoundingClientRect().height,
        )
        .map((el) => {
          let bg = [255, 255, 255, 1];
          const parents = [];
          for (let item = el; item; item = item.parentElement)
            parents.push(item);
          for (const item of parents.reverse())
            bg = blend(
              parse(window.getComputedStyle(item).backgroundColor),
              bg,
            );
          const fg = blend(parse(window.getComputedStyle(el).color), bg);
          const values = [lum(fg), lum(bg)].sort((a, b) => b - a);
          return {
            text: el.textContent.trim(),
            foreground: window.getComputedStyle(el).color,
            background: bg,
            rowBackground: el.closest("button")
              ? window.getComputedStyle(el.closest("button")).background
              : null,
            surface: window
              .getComputedStyle(el)
              .getPropertyValue("--surface-1"),
            ratio: (values[0] + 0.05) / (values[1] + 0.05),
          };
        });
    });
    reports.push({ theme, samples });
    writeFileSync(
      resolve(output, "contrast.json"),
      JSON.stringify(reports, null, 2),
    );
    for (const sample of samples)
      expect(sample.ratio, `${theme}: ${sample.text}`).toBeGreaterThanOrEqual(
        4.5,
      );
  }
  writeFileSync(
    resolve(output, "contrast.json"),
    JSON.stringify(reports, null, 2),
  );
});
