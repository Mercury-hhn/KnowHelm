import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

test.use({ serviceWorkers: "block" });

test("course creation with an unknown outcome reads back and blocks duplicate POST", async ({ page }) => {
  await seedSession(page, {id:2,role:"TEACHER",username:"synthetic_teacher"});
  let writes=0;
  let reads=0;
  await page.route("**/api/**", async route => {
    const path=new URL(route.request().url()).pathname;
    if(path==="/api/auth/profile") return fulfillApi(route,{id:2,role:"TEACHER",username:"synthetic_teacher"});
    if(path==="/api/courses/teaching") { reads++; return fulfillApi(route,writes ? [{id:91,title:"结果未知课程",teacherId:2,status:0}] : []); }
    if(path==="/api/courses" && route.request().method()==="POST") { writes++; return route.fulfill({status:502,contentType:"application/json",body:JSON.stringify({code:502,msg:"响应丢失",data:null})}); }
    return fulfillApi(route,{});
  });
  await page.goto("/teach/courses");
  await page.getByRole("button",{name:"创建课程",exact:true}).first().click();
  const dialog=page.getByRole("dialog",{name:"创建课程",exact:true});
  await dialog.getByPlaceholder("请输入课程名称").fill("结果未知课程");
  await dialog.getByRole("button",{name:"保存",exact:true}).click();
  await expect(dialog.getByRole("alert").first()).toContainText("操作结果暂时未知");
  await expect(dialog.getByRole("button",{name:"保存",exact:true})).toBeDisabled();
  await expect(dialog.getByPlaceholder("请输入课程名称")).toHaveValue("结果未知课程");
  expect(writes).toBe(1); expect(reads).toBeGreaterThan(1);
});

for (const width of [390, 768, 1440]) {
  test(`section failure retains draft and loads without false missing state at ${width}px`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 1000 });
    await seedSession(page, {
      id: 2,
      role: "TEACHER",
      username: "synthetic_teacher",
    });
    await page.addInitScript(
      (theme) => localStorage.setItem("app-theme", theme),
      width === 768 ? "dark" : "light",
    );
    let releaseCourses;
    let writes = 0;
    let sections = [];
    await page.route("**/api/**", async (route) => {
      const { pathname: path } = new URL(route.request().url());
      if (path === "/api/auth/profile")
        return fulfillApi(route, {
          id: 2,
          role: "TEACHER",
          username: "synthetic_teacher",
        });
      if (path === "/api/courses/teaching") {
        await new Promise((resolve) => {
          releaseCourses = resolve;
        });
        return fulfillApi(route, [
          {
            id: 31,
            title: "合成章节课程",
            teacherId: 2,
            status: "UNRECOGNIZED",
          },
        ]);
      }
      if (path === "/api/courses/31/sections")
        return fulfillApi(route, sections);
      if (path === "/api/sections" && route.request().method() === "POST") {
        writes++;
        expect(route.request().postDataJSON()).toMatchObject({
          courseId: 31,
          title: "保留章节草稿",
          sort: 1,
        });
        if (writes === 1)
          return route.fulfill({
            status: 403,
            contentType: "application/json",
            body: JSON.stringify({ code: 403, msg: "合成拒绝", data: null }),
          });
        sections = [{ id: 51, title: "保留章节草稿", sort: 1 }];
        return fulfillApi(route, sections[0]);
      }
      return fulfillApi(route, {});
    });
    await page.goto("/teach/courses/31/sections");
    await expect.poll(() => Boolean(releaseCourses)).toBe(true);
    await expect(page.locator(".task-state-panel")).not.toContainText(
      "课程不存在",
    );
    releaseCourses();
    await expect(
      page.getByRole("heading", { name: "合成章节课程" }),
    ).toBeVisible();
    await expect(
      page.getByText("未知状态", { exact: true }).first(),
    ).toBeVisible();
    await page
      .getByRole("button", { name: "新增章节", exact: true })
      .first()
      .click();
    const dialog = page.getByRole("dialog", { name: "新增章节", exact: true });
    await dialog.getByPlaceholder("如：绪论 / 第 1 章").fill("保留章节草稿");
    await dialog.getByRole("button", { name: "保存", exact: true }).click();
    await expect(page.getByText("章节保存失败", { exact: true })).toBeVisible();
    await expect(dialog.getByPlaceholder("如：绪论 / 第 1 章")).toHaveValue(
      "保留章节草稿",
    );
    expect(writes).toBe(1);
    await dialog.getByRole("button", { name: "保存", exact: true }).click();
    await expect(dialog).not.toBeVisible();
    await expect(page.getByText("保留章节草稿", { exact: true })).toBeVisible();
    await expect
      .poll(() =>
        page.evaluate(
          () => document.documentElement.scrollWidth <= window.innerWidth + 1,
        ),
      )
      .toBe(true);
    await page.screenshot({
      path: testInfo.outputPath(`sections-${width}.png`),
      fullPage: true,
    });
  });
}
