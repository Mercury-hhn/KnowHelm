import { test, expect } from "@playwright/test";
import { writeFileSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const teacher = {
  id: 9407,
  username: "synthetic-state-teacher",
  role: "TEACHER",
};
const course = { id: 7, title: "合成课程 Synthetic course" };
const draft = {
  id: null,
  courseId: 7,
  enabled: false,
  personaName: "合成课程智能助教",
  tone: "专业且亲和，鼓励式反馈",
  knowledgeOutline: "暂无章节",
  expertiseLevel: 85,
  friendlinessLevel: 70,
  citationPreference: 60,
};

async function install(page, target, mode, theme) {
  await seedSession(page, teacher);
  await page.addInitScript(
    (value) => localStorage.setItem("app-theme", value),
    theme,
  );
  await page.route("**/ws/**", (route) => route.abort());
  const calls = [];
  let release;
  const gate = new Promise((resolve) => {
    release = resolve;
  });
  const state = { mode, release };
  const endpoint =
    target === "resources" ? "/api/resources" : "/api/courses/7/ai-profile";
  await page.route("**/api/**", async (route) => {
    const request = route.request(),
      path = new URL(request.url()).pathname;
    calls.push({ path, method: request.method() });
    if (request.method() !== "GET")
      throw new Error(`Unexpected write: ${path}`);
    if (path === "/api/auth/me" || path === "/api/auth/profile")
      return fulfillApi(route, teacher);
    if (path === "/api/courses/teaching")
      return fulfillApi(
        route,
        target === "ai" && state.mode === "empty" ? [] : [course],
      );
    if (path.endsWith("/sections")) return fulfillApi(route, []);
    if (path === endpoint) {
      if (state.mode === "loading") await gate;
      if (typeof state.mode === "number")
        return route.fulfill({
          status: state.mode,
          contentType: "application/json",
          body: JSON.stringify({
            code: state.mode,
            msg: state.mode === 403 ? "无权访问合成课程" : "合成加载失败",
            data: null,
          }),
        });
      if (target === "ai") return fulfillApi(route, draft);
      return fulfillApi(
        route,
        state.mode === "empty"
          ? []
          : [
              {
                id: 41,
                courseId: 7,
                fileName: "合成资料.pdf",
                url: "/files/synthetic.pdf",
                type: "pdf",
                size: 32,
              },
            ],
      );
    }
    return fulfillApi(route, []);
  });
  return { calls, state, endpoint };
}

async function reachable(control) {
  await control.scrollIntoViewIfNeeded();
  await expect(control).toBeVisible();
  expect(
    await control.evaluate((element) => {
      const rect = element.getBoundingClientRect();
      const hit = document.elementFromPoint(
        rect.left + rect.width / 2,
        rect.top + rect.height / 2,
      );
      return hit === element || element.contains(hit);
    }),
  ).toBe(true);
  await control.focus();
  await expect(control).toBeFocused();
}

async function capture(page, root, info, label) {
  const geometry = await root.evaluate((element) => ({
    content: element.scrollWidth,
    column: element.clientWidth,
    page: document.documentElement.scrollWidth,
    viewport: window.innerWidth,
  }));
  expect(geometry.content).toBeLessThanOrEqual(geometry.column + 1);
  expect(geometry.page).toBeLessThanOrEqual(geometry.viewport + 1);
  writeFileSync(
    info.outputPath(`${label}.json`),
    JSON.stringify(geometry, null, 2),
  );
  await page.screenshot({
    path: info.outputPath(`${label}.png`),
    fullPage: true,
    animations: "disabled",
  });
}

for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"]) {
    for (const target of ["resources", "ai"]) {
      for (const mode of target === "ai"
        ? ["loading", "empty", 403, 500, "draft"]
        : ["loading", "empty", 403, 500]) {
        test(`mock ${target} ${mode} state ${width} ${theme}`, async ({
          page,
        }, info) => {
          await page.setViewportSize({ width, height: 1000 });
          const { calls, state, endpoint } = await install(
            page,
            target,
            mode,
            theme,
          );
          try {
            await page.goto(
              target === "resources"
                ? "/teach/resources"
                : "/teach/courses/7/assistant",
            );
            await expect(page.locator("html")).toHaveAttribute(
              "data-theme",
              theme,
            );
            const root = page.locator(
              target === "resources"
                ? ".teach-resources-page"
                : ".teach-course-workspace",
            );
            if (target === "resources") {
              if (mode === "loading")
                await expect(
                  root.locator(".content-container > [role=status]"),
                ).toBeVisible();
              else if (mode === "empty")
                await expect(root.locator(".empty-state")).toBeVisible();
              else
                await expect(
                  root.locator(".content-container > [role=alert]"),
                ).toContainText(mode === 403 ? /权限|访问/ : /失败/);
              await expect(root.locator(".resource-card")).toHaveCount(0);
              await expect(
                root.locator(".metric-chip strong").first(),
              ).toHaveText(mode === "empty" ? "0" : "--");
              if (mode !== "empty")
                await expect(root.locator(".empty-state")).toHaveCount(0);
            } else if (mode !== "draft") {
              await expect(root.locator(".task-state-panel")).toBeVisible();
              await expect(
                root.locator(".ai-edit-boundary, .hero-summary"),
              ).toHaveCount(0);
              if (mode === "loading")
                await expect(root.locator(".task-state-panel")).toContainText(
                  /加载/,
                );
              else if (mode === "empty")
                await expect(root.locator(".task-state-panel")).toContainText(
                  /课程/,
                );
              else
                await expect(root.locator(".task-state-panel")).toContainText(
                  mode === 403 ? /权限|访问/ : /不可用|没有成功加载/,
                );
              if (mode === "loading")
                await expect(root.locator(".task-state-panel")).toHaveAttribute(
                  "role",
                  "status",
                );
              else if (typeof mode === "number")
                await expect(root.locator(".task-state-panel")).toHaveAttribute(
                  "role",
                  "alert",
                );
            } else {
              await expect(root.locator(".ai-edit-boundary")).toBeVisible();
              await expect(root.getByRole("switch")).not.toBeChecked();
              await expect(
                root.locator(".ai-edit-boundary input.el-input__inner").first(),
              ).toHaveValue(draft.personaName);
              await expect(root.locator(".provider-state")).toContainText(
                /尚未核实模型服务是否可用/,
              );
              await expect(
                root.getByRole("spinbutton", { name: "专业程度", exact: true }),
              ).toHaveValue("85");
              await expect(
                root.getByRole("spinbutton", { name: "亲和程度", exact: true }),
              ).toHaveValue("70");
              await expect(
                root.getByRole("spinbutton", { name: "引用偏好", exact: true }),
              ).toHaveValue("60");
              await expect(
                root.getByRole("button", { name: "刷新", exact: true }),
              ).toBeEnabled();
            }
            await capture(page, root, info, "initial-state");
            if (mode === "empty") {
              if (target === "resources") {
                const action = root.locator(".empty-upload-btn");
                await reachable(action);
                const chooser = page.waitForEvent("filechooser");
                await page.keyboard.press("Enter");
                await chooser;
              } else {
                await reachable(
                  root.locator(".task-state-panel__btn--primary"),
                );
                await page.keyboard.press("Enter");
                await expect(page).toHaveURL(/\/teach\/courses$/);
              }
            } else if (mode !== "draft") {
              state.mode = "ready";
              if (mode === "loading") state.release();
              else {
                const retry =
                  target === "resources"
                    ? root
                        .locator(".content-container > [role=alert]")
                        .getByRole("button")
                    : root.locator(".task-state-panel__btn--primary");
                await reachable(retry);
                await page.keyboard.press("Enter");
              }
              await expect(
                root.locator(
                  target === "resources"
                    ? ".resource-card"
                    : ".ai-edit-boundary",
                ),
              ).toHaveCount(1);
              await capture(page, root, info, "resolved-state");
            }
            expect(calls.every(({ method }) => method === "GET")).toBe(true);
            expect(calls.filter(({ path }) => path === endpoint)).toHaveLength(
              typeof mode === "number"
                ? 2
                : target === "ai" && mode === "empty"
                  ? 0
                  : 1,
            );
          } finally {
            state.release();
          }
        });
      }
    }
  }

for (const status of [403, 503])
  for (const theme of ["light", "dark"])
    test(`mock AI refresh and accepted-save readback recovery ${status} ${theme}`, async ({
      page,
    }, info) => {
      await page.setViewportSize({ width: 390, height: 1000 });
      const { state, endpoint } = await install(page, "ai", "draft", theme);
      await page.goto("/teach/courses/7/assistant");
      const root = page.locator(".teach-course-workspace");
      const name = root
        .locator(".ai-edit-boundary input.el-input__inner")
        .first();
      await expect(name).toHaveValue(draft.personaName);
      state.mode = status;
      await root.getByRole("button", { name: "刷新", exact: true }).click();
      await expect(root.locator("[role=alert].task-state-panel")).toBeVisible();
      state.mode = "draft";
      await root.locator(".task-state-panel__btn--primary").click();
      await expect(name).toHaveValue(draft.personaName);
      const calls = [];
      let readStatus = status;
      const submittedName = "合成已提交配置 retained draft";
      await page.route(`**${endpoint}`, async (route) => {
        const method = route.request().method();
        calls.push(method);
        if (method === "PUT")
          return fulfillApi(route, {
            ...draft,
            id: 9,
            personaName: submittedName,
          });
        expect(method).toBe("GET");
        if (readStatus !== 200)
          return route.fulfill({
            status: readStatus,
            contentType: "application/json",
            body: JSON.stringify({
              code: readStatus,
              msg: "合成回读失败",
              data: null,
            }),
          });
        return fulfillApi(route, {
          ...draft,
          id: 9,
          personaName: submittedName,
        });
      });
      await name.fill(submittedName);
      const save = root.getByRole("button", { name: "保存配置", exact: true });
      await save.click();
      const alert = root.locator(".workspace-panel > [role=alert]");
      await expect(alert).toContainText("配置保存请求已成功，但重新读取失败");
      await expect(name).toHaveValue(submittedName);
      await expect(save).toBeDisabled();
      expect(calls).toEqual(["PUT", "GET"]);
      await capture(page, root, info, "accepted-save-readback-failed");
      readStatus = 200;
      await alert.getByRole("button").click();
      const confirm = page.getByRole("dialog");
      await expect(confirm).toBeVisible();
      await expect(alert.locator("pre")).toContainText(submittedName);
      await confirm.getByRole("button", { name: /取消|Cancel/ }).click();
      await expect(save).toBeDisabled();
      await alert.getByRole("button").click();
      await confirm.getByRole("button", { name: /确定|OK/ }).click();
      await expect(alert).toHaveCount(0);
      await expect(save).toBeEnabled();
      await expect(name).toHaveValue(submittedName);
      expect(calls).toEqual(["PUT", "GET", "GET", "GET"]);
      await capture(page, root, info, "reviewed-without-repeat-write");
    });
