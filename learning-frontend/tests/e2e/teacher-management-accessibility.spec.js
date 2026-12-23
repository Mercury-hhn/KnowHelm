import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";
test.use({ serviceWorkers: "block" });
const profile = { id: 2, role: "TEACHER", username: "synthetic_teacher" };
const courses = Array.from({ length: 23 }, (_, i) => ({
  id: 31 + i,
  title: `合成课程 ${String(i + 1).padStart(2, "0")}`,
  description: "隔离测试",
  teacherId: 2,
  status: i < 15 ? 1 : 0,
  enrollCount: 0,
  sectionCount: 1,
}));
async function setup(page, theme) {
  await seedSession(page, profile);
  await page.addInitScript(
    (theme) => localStorage.setItem("app-theme", theme),
    theme,
  );
  await page.emulateMedia({ reducedMotion: "reduce", colorScheme: theme });
  await page.route("**/api/**", async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/courses/teaching") return fulfillApi(route, courses);
    if (path.endsWith("/sections"))
      return fulfillApi(route, [{ id: 51, title: "合成章节", sort: 1 }]);
    if (path === "/api/classes/teaching")
      return fulfillApi(route, [
        { id: 41, name: "合成班级", memberCount: 0, courseCount: 0 },
      ]);
    if (path.endsWith("/members")) return fulfillApi(route, []);
    return fulfillApi(route, {});
  });
}
for (const width of [390, 768, 1440])
  for (const theme of ["light", "dark"])
    for (const target of ["courses", "classes", "sections"])
      for (const scale of width === 1440 ? ["zoom"] : ["zoom", "text"]) {
        test(`${target} controls keyboard 200 percent reduced motion ${width} ${theme} ${scale}`, async ({
          page,
        }, testInfo) => {
          await page.setViewportSize({ width, height: 1000 });
          await setup(page, theme);
          await page.goto(
            target === "sections"
              ? "/teach/courses/31/sections"
              : `/teach/${target}`,
          );
          await page.locator("main h1").waitFor();
          const before = await page
            .locator("main h1")
            .evaluate((el) => parseFloat(window.getComputedStyle(el).fontSize));
          await page.evaluate((scale) => {
            if (scale === "zoom") document.documentElement.style.zoom = "2";
            else document.documentElement.style.fontSize = "200%";
          }, scale);
          if (scale === "text")
            expect(
              await page
                .locator("main h1")
                .evaluate((el) =>
                  parseFloat(window.getComputedStyle(el).fontSize),
                ),
            ).toBeGreaterThanOrEqual(before * 1.99);
          if (target === "courses") {
            const search = page.getByRole("searchbox", { name: "搜索课程" });
            await search.focus();
            await page.keyboard.type("23");
            await expect(page.locator(".course-row")).toHaveCount(1);
            await expect(page.locator(".course-row__title")).toHaveText(
              "合成课程 23",
            );
            await search.fill("");
            await expect(page.locator(".course-row")).toHaveCount(10);
            const next = page.getByRole("button", {
              name: "下一页",
              exact: true,
            });
            await next.focus();
            await page.keyboard.press("Enter");
            await expect(
              page.locator(".course-pagination [role=status]"),
            ).toContainText("第 2 / 3 页");
            await search.fill("不存在");
            await expect(
              page.getByText("没有匹配课程", { exact: true }),
            ).toBeVisible();
            await page
              .getByRole("button", { name: "清除搜索与筛选", exact: true })
              .click();
            await expect(
              page.locator(".course-pagination [role=status]"),
            ).toContainText("第 1 / 3 页");
            const create = page
              .getByRole("button", { name: "创建课程", exact: true })
              .first();
            await create.focus();
            await page.keyboard.press("Enter");
          } else if (target === "classes") {
            const create = page.getByRole("button", {
              name: "创建班级",
              exact: true,
            });
            await create.focus();
            await page.keyboard.press("Enter");
          } else {
            const edit = page.getByRole("button", {
              name: "编辑",
              exact: true,
            });
            await edit.focus();
            await page.keyboard.press("Enter");
          }
          const dialog = page.getByRole("dialog").filter({ visible: true });
          await expect(dialog).toBeVisible();
          if (target === "classes") {
            const colors = await dialog.evaluate((el) => {
              const body = el.querySelector(".el-dialog__body"),
                label = el.querySelector(".dialog-label");
              const probe = document.createElement("span");
              probe.style.color = "var(--surface-1)";
              document.body.append(probe);
              const surface = window.getComputedStyle(probe).color;
              probe.remove();
              return {
                background: window.getComputedStyle(body).backgroundColor,
                surface,
                label: window.getComputedStyle(label).color,
              };
            });
            expect(colors.background).toBe(colors.surface);
            const luminance = (color) => {
              const rgb = color
                .match(/[\d.]+/g)
                .slice(0, 3)
                .map((x) => Number(x) / 255)
                .map((x) =>
                  x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4,
                );
              return rgb[0] * 0.2126 + rgb[1] * 0.7152 + rgb[2] * 0.0722;
            };
            const a = luminance(colors.background),
              b = luminance(colors.label);
            expect(
              (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05),
            ).toBeGreaterThanOrEqual(4.5);
          }

          await page.keyboard.press("Tab");
          expect(
            await dialog.evaluate((el) => el.contains(document.activeElement)),
          ).toBe(true);
          const input = dialog.locator("input:not([type=file])").first();
          await input.focus();
          await expect(input).toBeFocused();
          await page.screenshot({
            path: testInfo.outputPath(
              `${target}-${width}-${theme}-${scale}-200.png`,
            ),
            fullPage: true,
          });
          await page.keyboard.press("Escape");
          await expect(dialog).not.toBeVisible();
          await expect
            .poll(() =>
              page.evaluate(
                () =>
                  document.documentElement.scrollWidth <=
                  document.documentElement.clientWidth + 1,
              ),
            )
            .toBe(true);
        });
      }

test("class creation editing members retry nickname removal and deletion use existing contracts", async ({
  page,
}, testInfo) => {
  await seedSession(page, profile);
  let classes = [],
    members = [],
    rejectMembers = true,
    writes = [];
  await page.route("**/api/**", async (route) => {
    const req = route.request(),
      path = new URL(req.url()).pathname,
      method = req.method();
    if (path === "/api/auth/profile") return fulfillApi(route, profile);
    if (path === "/api/classes/teaching") return fulfillApi(route, classes);
    if (method !== "GET") writes.push({ method, path });
    if (path === "/api/classes" && method === "POST") {
      classes = [
        {
          ...req.postDataJSON(),
          id: 41,
          teacherId: 2,
          memberCount: 0,
          courseCount: 0,
        },
      ];
      return fulfillApi(route, classes[0]);
    }
    if (path === "/api/classes/41" && method === "PUT") {
      classes[0] = { ...classes[0], ...req.postDataJSON() };
      return fulfillApi(route, classes[0]);
    }
    if (path === "/api/classes/41" && method === "DELETE") {
      classes = [];
      return fulfillApi(route, null);
    }
    if (path === "/api/classes/41/members" && method === "GET") {
      if (rejectMembers) {
        rejectMembers = false;
        return route.fulfill({
          status: 403,
          contentType: "application/json",
          body: JSON.stringify({ code: 403, msg: "合成权限拒绝" }),
        });
      }
      return fulfillApi(route, members);
    }
    if (path === "/api/classes/41/members" && method === "POST") {
      members = [
        {
          id: 61,
          userId: 11,
          username: "synthetic_student",
          nickname: "",
          role: "STUDENT",
        },
      ];
      classes[0].memberCount = 1;
      return fulfillApi(route, members[0]);
    }
    if (path.endsWith("/nickname")) {
      members[0].nickname = req.postDataJSON().nickname;
      return fulfillApi(route, members[0]);
    }
    if (path === "/api/classes/41/members/61" && method === "DELETE") {
      members = [];
      classes[0].memberCount = 0;
      return fulfillApi(route, null);
    }
    return fulfillApi(route, {});
  });
  await page.goto("/teach/classes");
  await page
    .getByRole("button", { name: "创建班级", exact: true })
    .first()
    .click();
  let dialog = page.getByRole("dialog", { name: "创建班级", exact: true });
  await dialog.getByPlaceholder("请输入班级名称").fill("合成班级");
  await dialog.getByRole("button", { name: "保存班级", exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByRole("button", { name: "编辑班级", exact: true }).click();
  dialog = page.getByRole("dialog", { name: "编辑班级", exact: true });
  await dialog.getByPlaceholder("请输入班级名称").fill("合成班级已编辑");
  await dialog.getByRole("button", { name: "保存班级", exact: true }).click();
  await expect(dialog).toBeHidden();
  await page.getByRole("button", { name: "管理成员", exact: true }).click();
  dialog = page.getByRole("dialog", {
    name: "合成班级已编辑 · 班级成员",
    exact: true,
  });
  await expect(dialog.getByRole("alert")).toBeVisible();
  await expect(
    dialog.getByRole("button", { name: "添加成员", exact: true }),
  ).toBeDisabled();
  await dialog.getByRole("button", { name: "重试", exact: true }).click();
  await dialog.getByPlaceholder("输入用户 ID").fill("11");
  await dialog.getByRole("button", { name: "添加成员", exact: true }).click();
  await expect(
    dialog.getByText("synthetic_student", { exact: true }),
  ).toBeVisible();
  await dialog.getByRole("button", { name: "修改昵称", exact: true }).click();
  let confirm = page.locator(".el-message-box:visible");
  await confirm.locator("input").fill("合成昵称");
  await confirm.locator(".el-message-box__btns button").last().click();
  await expect(dialog.getByText("合成昵称", { exact: true })).toBeVisible();
  await page.screenshot({
    path: testInfo.outputPath("class-members.png"),
    fullPage: true,
  });
  await dialog.getByRole("button", { name: "移除成员", exact: true }).click();
  await page
    .locator(".el-message-box:visible .el-message-box__btns button")
    .last()
    .click();
  await expect(
    dialog.getByText("当前班级还没有成员。", { exact: true }),
  ).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();
  await page.locator(".more-btn").click();
  await page.getByRole("menuitem", { name: "删除班级", exact: true }).click();
  await page
    .locator(".el-message-box:visible .el-message-box__btns button")
    .last()
    .click();
  await expect(page.locator(".class-card")).toHaveCount(0);
  expect(writes).toHaveLength(6);
});
