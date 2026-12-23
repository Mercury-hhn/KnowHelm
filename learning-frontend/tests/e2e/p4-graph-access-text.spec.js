import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });

const teacher = {
  id: 9421,
  username: "synthetic-graph-access-teacher",
  role: "TEACHER",
};
const courseTitle = "合成图谱课程";
const longCourseTitle =
  "合成课程 Synthetic course with readable options ".repeat(8);
const resourceTitle =
  "合成资源 Synthetic resource with readable options ".repeat(8) + ".pdf";
const sectionTitle = "合成章节 Synthetic section";
const graphPath = "/api/knowledge-graph/data";
const graph = {
  nodes: [
    {
      id: 1,
      name: "合成长知识点 Synthetic concept with a descriptive name for wrapping",
      type: "CONCEPT",
      description:
        "合成长描述用于核对字号和可读性。 Synthetic details remain readable at enlarged text sizes. ".repeat(
          4,
        ),
      sectionId: 77,
    },
    {
      id: 2,
      name: "合成技能 Synthetic skill",
      type: "SKILL",
      description: "合成技能描述 Synthetic skill description",
      resourceId: 41,
    },
  ],
  links: [{ source: 1, target: 2, label: "requires" }],
};
const pageText = [
  ".page-title",
  ".page-subtitle",
  ".header-insights > span",
  ".panel-kicker",
  ".panel-heading h2",
  ".panel-heading p",
  ".control-field > span",
  ".control-field .el-select__placeholder",
  ".control-field--search input",
  ".extract-btn",
  ".graph-card__heading h2",
  ".graph-status",
  ".graph-list__head h3",
  ".graph-list__head > span",
  ".graph-list__copy strong",
  ".graph-list__copy p",
  ".graph-list__meta .el-tag",
  ".graph-list__meta small",
  ".legend-item",
  ".side-card-header h3",
  ".node-detail-title strong",
  ".node-detail-desc",
  ".node-source-grid span",
  ".node-source-grid strong",
  ".node-relations__label",
  ".node-relation strong",
  ".qa-header h3",
  ".qa-input-row input",
];
const dialogText = [
  ".el-dialog__title",
  ".dialog-intro strong",
  ".dialog-intro span",
  ".source-limit",
  ".extract-form .el-form-item__label",
  ".extract-form .el-select__placeholder",
  ".extract-form textarea",
  ".el-dialog__footer .el-button",
];

async function install(page, mode, theme, longCourse = false) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.route("**/ws/**", (route) => route.abort());
  const calls = [];
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { mode, release };
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const call = {
      path,
      method: request.method(),
      params: Object.fromEntries(url.searchParams),
    };
    calls.push(call);
    if (request.method() !== "GET") {
      await route.abort();
      throw new Error(
        `Unexpected write or Provider request: ${request.method()} ${path}`,
      );
    }
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, teacher);
    if (path === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 10, title: longCourse ? longCourseTitle : courseTitle },
      ]);
    if (path === "/api/sections")
      return fulfillApi(route, {
        records: [{ id: 77, courseId: 10, title: sectionTitle }],
      });
    if (path === "/api/resources")
      return fulfillApi(route, {
        records: [
          {
            id: 41,
            courseId: 10,
            sectionId: 77,
            fileName: resourceTitle,
            type: "pdf",
          },
        ],
      });
    if (path === graphPath) {
      if (state.mode === "loading") await gate;
      const status = typeof state.mode === "number" ? state.mode : 200;
      call.status = status;
      if (status !== 200)
        return route.fulfill({
          status,
          contentType: "application/json",
          body: JSON.stringify({
            code: status,
            msg: status === 403 ? "无权读取合成图谱" : "合成图谱读取失败",
            data: null,
          }),
        });
      return fulfillApi(
        route,
        state.mode === "empty" ? { nodes: [], links: [] } : graph,
      );
    }
    if (path === "/api/knowledge-graph/search")
      return fulfillApi(route, [graph.nodes[0]]);
    return fulfillApi(route, []);
  });
  return { calls, state };
}

async function openPage(page, theme) {
  await page.goto("/teach/knowledge-graph");
  await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  await page.getByTestId("knowledge-course-select").click();
  const option = page.getByRole("option", { name: courseTitle, exact: true });
  await option.click();
  await expect(option).toBeHidden();
}

async function ready(page) {
  await expect(page.locator(".graph-list__item")).toHaveCount(2);
  await expect(page.locator("circle.graph-node")).toHaveCount(2);
  await expect(page.locator(".header-insights > span").nth(1)).toHaveText(
    "节点 2",
  );
  await expect(page.locator(".control-field--search input")).toBeEnabled();
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  const hit = await control.evaluate((element) => {
    const rect = element.getBoundingClientRect();
    const target = document.elementFromPoint(
      rect.left + rect.width / 2,
      rect.top + rect.height / 2,
    );
    return target === element || element.contains(target);
  });
  expect.soft(hit, "control center receives a pointer hit").toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function capture(page, root, info, label) {
  const geometry = await root.evaluate((element) => {
    const rect = element.getBoundingClientRect();
    return {
      left: rect.left,
      right: rect.right,
      content: element.scrollWidth,
      column: element.clientWidth,
      document: document.documentElement.scrollWidth,
      viewport: window.innerWidth,
    };
  });
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
  expect
    .soft(geometry.content, `${label} content width`)
    .toBeLessThanOrEqual(geometry.column + 1);
  expect
    .soft(geometry.document, `${label} document width`)
    .toBeLessThanOrEqual(geometry.viewport + 1);
  expect.soft(geometry.left, `${label} left edge`).toBeGreaterThanOrEqual(-1);
  expect
    .soft(geometry.right, `${label} right edge`)
    .toBeLessThanOrEqual(geometry.viewport + 1);
}

function auditRequests(calls, info) {
  writeFileSync(
    info.outputPath("requests.json"),
    JSON.stringify(calls, null, 2),
  );
  expect(calls.every(({ method }) => method === "GET")).toBe(true);
  expect(calls.some(({ path }) => /\/(extract|save|qa)$/.test(path))).toBe(
    false,
  );
  for (const call of calls.filter(({ path }) =>
    [graphPath, "/api/sections", "/api/resources"].includes(path),
  )) {
    expect(call.params.courseId).toBe("10");
    if (call.path !== graphPath)
      expect(call.params).toMatchObject({ page: "1", size: "100" });
  }
}

async function sizes(root, selectors) {
  return Promise.all(
    selectors.map(async (selector) => {
      const node = root.locator(selector).first();
      await expect(node).toBeVisible();
      return node.evaluate((element) =>
        parseFloat(window.getComputedStyle(element).fontSize),
      );
    }),
  );
}

async function resizeText(page, enlarged) {
  await page.evaluate((value) => {
    document.documentElement.style.fontSize = value ? "200%" : "";
  }, enlarged);
}

function assertSizes(selectors, before, after, info, label) {
  const measurements = selectors.map((selector, index) => ({
    selector,
    before: before[index],
    after: after[index],
  }));
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(measurements, null, 2),
  );
  for (const row of measurements)
    expect
      .soft(row.after, row.selector)
      .toBeGreaterThanOrEqual(row.before * 1.95);
}

async function optionGeometry(option) {
  return option.evaluate((element) => {
    const popup = element.closest(".el-select__popper");
    const rect = popup.getBoundingClientRect();
    return {
      left: rect.left,
      right: rect.right,
      width: rect.width,
      viewport: window.innerWidth,
      document: document.documentElement.scrollWidth,
      fontSize: parseFloat(window.getComputedStyle(element).fontSize),
      content: element.scrollWidth,
      column: element.clientWidth,
      height: element.clientHeight,
      contentHeight: element.scrollHeight,
    };
  });
}

async function checkOpenOption(page, option, info, label) {
  await expect(option).toBeVisible();
  const before = await optionGeometry(option);
  await resizeText(page, true);
  const after = await optionGeometry(option);
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify({ before, after }, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    animations: "disabled",
  });
  for (const row of [before, after]) {
    expect.soft(row.left, `${label} left edge`).toBeGreaterThanOrEqual(0);
    expect
      .soft(row.right, `${label} right edge`)
      .toBeLessThanOrEqual(row.viewport + 1);
    expect
      .soft(row.document, `${label} document width`)
      .toBeLessThanOrEqual(row.viewport + 1);
    expect
      .soft(row.content, `${label} unclipped text width`)
      .toBeLessThanOrEqual(row.column + 1);
    expect
      .soft(row.contentHeight, `${label} unclipped text height`)
      .toBeLessThanOrEqual(row.height + 1);
  }
  expect
    .soft(after.fontSize, `${label} actual text resize`)
    .toBeGreaterThanOrEqual(before.fontSize * 1.95);
}

for (const width of [390, 768, 1440]) {
  for (const theme of ["light", "dark"]) {
    for (const mode of ["loading", "empty", 403, 500]) {
      test(`mock graph ${mode} ${width} ${theme}`, async ({ page }, info) => {
        await page.setViewportSize({ width, height: 1000 });
        const { calls, state } = await install(page, mode, theme);
        try {
          await openPage(page, theme);
          const root = page.locator(".knowledge-graph-page");
          if (mode === "loading")
            await expect(
              root.locator(".graph-card .loading-state"),
            ).toBeVisible();
          else if (mode === "empty") {
            await expect(
              root.locator(".graph-card > .empty-state"),
            ).toContainText("暂无知识图谱数据");
            await expect(root.locator(".graph-card [role=alert]")).toHaveCount(
              0,
            );
          } else
            await expect(
              root.locator(".graph-card [role=alert]"),
            ).toContainText("当前节点数量未知");
          await expect(root.locator(".graph-list__item")).toHaveCount(0);
          await expect(root.locator("circle.graph-node")).toHaveCount(0);
          await expect(
            root.locator(".header-insights > span").nth(1),
          ).toHaveText(mode === "empty" ? "节点 0" : "节点 —");
          if (mode !== "empty")
            await expect(
              root.locator(".control-field--search input"),
            ).toBeDisabled();
          await capture(page, root, info, "initial-state");
          if (mode !== "empty") {
            state.mode = "ready";
            if (mode === "loading") state.release();
            else {
              await reachable(
                root
                  .locator(".graph-card [role=alert]")
                  .getByRole("button", { name: "重试", exact: true }),
              );
              await page.keyboard.press("Enter");
            }
            await ready(page);
            await reachable(root.locator(".graph-list__item").first());
            await page.keyboard.press("Enter");
            await expect(root.locator(".node-detail-title strong")).toHaveText(
              graph.nodes[0].name,
            );
            await capture(page, root, info, "recovered-state");
          }
          if (typeof mode === "number")
            expect(calls.some(({ status }) => status === mode)).toBe(true);
        } finally {
          state.release();
          auditRequests(calls, info);
        }
      });
    }

    test(`mock graph text200 ${width} ${theme}`, async ({ page }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const { calls } = await install(page, "ready", theme);
      try {
        await openPage(page, theme);
        await ready(page);
        const root = page.locator(".knowledge-graph-page");
        await reachable(root.locator(".graph-list__item").first());
        await page.keyboard.press("Enter");
        await expect(root.locator(".node-detail-title strong")).toHaveText(
          graph.nodes[0].name,
        );
        const before = await sizes(root, pageText);
        await resizeText(page, true);
        const after = await sizes(root, pageText);
        assertSizes(pageText, before, after, info, "page-text-sizes");
        await capture(page, root, info, "page-text200");
        await reachable(root.locator(".graph-list__item").last());
        await page.keyboard.press("Enter");
        await expect(root.locator(".node-detail-title strong")).toHaveText(
          graph.nodes[1].name,
        );
        await reachable(page.getByTestId("knowledge-extract-button"));
        await page.keyboard.press("Enter");
        const dialog = page.getByRole("dialog", {
          name: "提取知识点",
          exact: true,
        });
        await expect(dialog).toBeVisible();
        await expect
          .poll(
            () => calls.filter(({ path }) => path === "/api/resources").length,
          )
          .toBe(1);
        await resizeText(page, false);
        const dialogBefore = await sizes(dialog, dialogText);
        await resizeText(page, true);
        const dialogAfter = await sizes(dialog, dialogText);
        assertSizes(
          dialogText,
          dialogBefore,
          dialogAfter,
          info,
          "dialog-text-sizes",
        );
        await capture(page, dialog, info, "dialog-text200");
        const textarea = dialog.locator("textarea");
        await reachable(textarea);
        await textarea.fill("合成内容只核对可输入，不调用提取服务。");
        await expect(textarea).toHaveValue(
          "合成内容只核对可输入，不调用提取服务。",
        );
        await reachable(
          dialog.getByRole("button", { name: "取消", exact: true }),
        );
        await page.keyboard.press("Enter");
        await expect(dialog).toBeHidden();
      } finally {
        auditRequests(calls, info);
      }
    });

    test(`mock graph course long option ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const { calls } = await install(page, "ready", theme, true);
      try {
        await page.goto("/teach/knowledge-graph");
        await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
        const control = page.getByRole("combobox", {
          name: "选择课程",
          exact: true,
        });
        await control.focus();
        await expect(control).toBeFocused();
        await page.keyboard.press("Enter");
        const option = page.getByRole("option", {
          name: longCourseTitle,
          exact: true,
        });
        await checkOpenOption(page, option, info, "course-options");
        await page.keyboard.press("Escape");
        await expect(option).toBeHidden();
        await expect(control).toHaveAttribute("aria-expanded", "false");
        await expect(control).toBeFocused();
        expect(calls.filter(({ path }) => path === graphPath)).toHaveLength(0);
      } finally {
        auditRequests(calls, info);
      }
    });

    test(`mock graph resource long option ${width} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width, height: 1100 });
      const { calls } = await install(page, "ready", theme);
      try {
        await openPage(page, theme);
        await ready(page);
        await reachable(page.getByTestId("knowledge-extract-button"));
        await page.keyboard.press("Enter");
        const dialog = page.getByRole("dialog", {
          name: "提取知识点",
          exact: true,
        });
        await expect(dialog).toBeVisible();
        await expect
          .poll(
            () => calls.filter(({ path }) => path === "/api/resources").length,
          )
          .toBe(1);
        const control = dialog
          .locator(".extract-form .el-select")
          .nth(1)
          .getByRole("combobox");
        await reachable(control);
        await page.keyboard.press("Enter");
        const option = page.getByRole("option", {
          name: resourceTitle,
          exact: true,
        });
        await checkOpenOption(page, option, info, "resource-options");
        await page.keyboard.press("Escape");
        await expect(option).toBeHidden();
        await expect(control).toHaveAttribute("aria-expanded", "false");
        await expect(control).toBeFocused();
        await reachable(
          dialog.getByRole("button", { name: "取消", exact: true }),
        );
        await page.keyboard.press("Enter");
        await expect(dialog).toBeHidden();
      } finally {
        auditRequests(calls, info);
      }
    });
  }
}
