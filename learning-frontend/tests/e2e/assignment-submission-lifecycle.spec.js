import { test, expect } from "@playwright/test";
import { Buffer } from "node:buffer";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const assignments = [
  {
    id: 1,
    title: "第一份作业",
    courseId: 10,
    courseTitle: "课程甲",
    submitted: true,
    graded: false,
    content: "原提交正文",
    attachment: "/files/assignments/original.txt",
  },
  {
    id: 2,
    title: "第二份作业",
    courseId: 20,
    courseTitle: "课程乙",
    submitted: true,
    graded: false,
    content: "第二份原正文",
  },
];
const install = async (page, extra = async () => false) => {
  await seedSession(page, { id: 3, role: "STUDENT" });
  await page.route("**/api/**", async (route) => {
    if (await extra(route)) return;
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/assignments/learning")
      return fulfillApi(route, assignments);
    return fulfillApi(
      route,
      path === "/api/auth/profile" ? { id: 3, role: "STUDENT" } : [],
    );
  });
};
const openSubmit = async (page, title) => {
  await page
    .locator(".assignment-row")
    .filter({ hasText: title })
    .getByRole("button", { name: "打开提交流程", exact: true })
    .click();
  return page.getByRole("dialog", { name: `提交作业 · ${title}`, exact: true });
};

test("下载自己的原附件携带认证，拒绝时保留反馈弹窗", async ({ page }) => {
  await install(page);
  let requests = 0;
  let reject = false;
  await page.route("**/files/assignments/original.txt", async (route) => {
    expect(route.request().headers().authorization).toBe(
      "Bearer playwright-token",
    );
    requests++;
    await route.fulfill({
      status: reject ? 403 : 200,
      contentType: "text/plain",
      body: reject ? "forbidden" : "原附件正文",
    });
  });
  await page.goto("/assignments?assignmentId=1");
  await page
    .locator(".assignment-row")
    .filter({ hasText: "第一份作业" })
    .getByRole("button", { name: "查看提交与反馈", exact: true })
    .click();
  const dialog = page.getByRole("dialog");
  const downloadPromise = page.waitForEvent("download");
  await dialog.getByRole("button", { name: "下载原附件", exact: true }).click();
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toBe("original.txt");
  expect(requests).toBe(1);
  reject = true;
  await dialog.getByRole("button", { name: "下载原附件", exact: true }).click();
  await expect(
    page.getByText("附件下载失败，请重试", { exact: true }),
  ).toBeVisible();
  await expect(dialog).toBeVisible();
  expect(requests).toBe(2);
});

test("未提交修改取消关闭时保留，确认放弃后回填原正文", async ({ page }) => {
  await install(page);
  await page.goto("/assignments?assignmentId=1");
  const dialog = await openSubmit(page, "第一份作业");
  await dialog.locator("textarea").fill("尚未提交的修改");
  await dialog.getByRole("button", { name: "取消", exact: true }).click();
  await page.getByRole("button", { name: "继续编辑", exact: true }).click();
  await expect(
    page.getByRole("dialog", { name: "放弃未提交修改？", exact: true }),
  ).toHaveCount(0);
  await expect(dialog.locator("textarea")).toHaveValue("尚未提交的修改");
  // Exercise the other row's handler while a draft is open, without bypassing its confirmation.
  const otherAction = page
    .locator(".assignment-row")
    .filter({ hasText: "第二份作业" })
    .getByRole("button", { name: "打开提交流程", exact: true });
  await otherAction.evaluate((element) => element.click());
  await page.getByRole("button", { name: "继续编辑", exact: true }).click();
  await expect(
    page.getByRole("dialog", { name: "放弃未提交修改？", exact: true }),
  ).toHaveCount(0);
  await expect(dialog.locator("textarea")).toHaveValue("尚未提交的修改");
  await page.keyboard.press("Escape");
  await page.getByRole("button", { name: "放弃修改", exact: true }).click();
  await expect(dialog).toBeHidden();
  await openSubmit(page, "第一份作业");
  await expect(dialog.locator("textarea")).toHaveValue("原提交正文");
  await dialog.locator("textarea").fill("另一份未提交修改");
  await otherAction.evaluate((element) => element.click());
  await page.getByRole("button", { name: "放弃修改", exact: true }).click();
  const nextDialog = page.getByRole("dialog", {
    name: "提交作业 · 第二份作业",
    exact: true,
  });
  await expect(nextDialog.locator("textarea")).toHaveValue("第二份原正文");
  await expect(page).toHaveURL(/assignmentId=2$/);
});

test("提交快照只写一次，切作业后迟到响应不刷新新作业", async ({ page }) => {
  let release;
  const pending = new Promise((resolve) => {
    release = resolve;
  });
  let writes = 0;
  let reads = 0;
  await install(page, async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/assignments/learning") reads++;
    if (path !== "/api/submissions") return false;
    writes++;
    const body = route.request().postData();
    expect(body).toContain('name="assignmentId"\r\n\r\n1');
    expect(body).toContain("第一份待提交正文");
    await pending;
    await fulfillApi(route, { id: 9 });
    return true;
  });
  await page.goto("/assignments?assignmentId=1");
  const dialog = await openSubmit(page, "第一份作业");
  await dialog.locator("textarea").fill("第一份待提交正文");
  await dialog.getByRole("button", { name: "提交作业", exact: true }).click();
  await expect(dialog.locator("textarea")).toBeDisabled();
  await expect(
    dialog.getByRole("button", { name: "取消", exact: true }),
  ).toBeDisabled();
  await expect(
    dialog.getByRole("button", { name: "提交作业", exact: true }),
  ).toBeDisabled();
  await page.keyboard.press("Escape");
  await expect(dialog).toBeVisible();
  await expect.poll(() => writes).toBe(1);
  const readsBeforeSwitch = reads;
  await page.evaluate(() => {
    window.history.pushState({}, "", "/assignments?assignmentId=2");
    window.dispatchEvent(
      new window.PopStateEvent("popstate", { state: window.history.state }),
    );
  });
  await expect(dialog).toBeHidden();
  const responsePromise = page.waitForResponse(
    (response) => new URL(response.url()).pathname === "/api/submissions",
  );
  release();
  await responsePromise;
  const secondDialog = await openSubmit(page, "第二份作业");
  await expect(secondDialog.locator("textarea")).toHaveValue("第二份原正文");
  expect(writes).toBe(1);
  expect(reads).toBe(readsBeforeSwitch);
  await expect(page.getByText("提交成功", { exact: true })).toHaveCount(0);
});

test("提交失败保留正文与附件，明确重试后成功提交", async ({ page }) => {
  let writes = 0;
  await install(page, async (route) => {
    if (new URL(route.request().url()).pathname !== "/api/submissions")
      return false;
    writes++;
    expect(route.request().postData()).toContain("需要保留的正文");
    expect(route.request().postData()).toContain('filename="answer.txt"');
    if (writes === 1)
      await route.fulfill({
        status: 422,
        contentType: "application/json",
        body: '{"code":422,"msg":"attachment validation rejected"}',
      });
    else await fulfillApi(route, { id: 9 });
    return true;
  });
  await page.goto("/assignments?assignmentId=1");
  const dialog = await openSubmit(page, "第一份作业");
  await dialog.locator("textarea").fill("需要保留的正文");
  await dialog.locator('input[type="file"]').setInputFiles({
    name: "answer.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("附件正文"),
  });
  await dialog.getByRole("button", { name: "提交作业", exact: true }).click();
  await expect(
    dialog.getByRole("button", { name: "提交作业", exact: true }),
  ).toBeEnabled();
  await expect(dialog.locator("textarea")).toHaveValue("需要保留的正文");
  await expect(dialog).toContainText("answer.txt");
  expect(writes).toBe(1);
  await dialog.getByRole("button", { name: "提交作业", exact: true }).click();
  await expect(dialog).toBeHidden();
  expect(writes).toBe(2);
});

test("网关失败视为未知，核对不能确认时保留附件且不盲重提", async ({ page }) => {
  let writes = 0;
  let reads = 0;
  await install(page, async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === "/api/assignments/learning") reads++;
    if (path !== "/api/submissions") return false;
    writes++;
    await route.fulfill({
      status: 503,
      contentType: "application/json",
      body: '{"code":503,"msg":"gateway unavailable"}',
    });
    return true;
  });
  await page.goto("/assignments?assignmentId=1");
  const dialog = await openSubmit(page, "第一份作业");
  await dialog.locator("textarea").fill("不确定是否已保存的正文");
  await dialog.locator('input[type="file"]').setInputFiles({
    name: "pending.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("合成附件"),
  });
  await dialog.getByRole("button", { name: "提交作业", exact: true }).click();
  await expect(dialog.getByRole("alert")).toContainText("提交结果未知");
  await expect(
    dialog.getByRole("button", { name: "提交作业", exact: true }),
  ).toBeDisabled();
  await expect(dialog.locator("textarea")).toHaveValue(
    "不确定是否已保存的正文",
  );
  await expect(dialog).toContainText("pending.txt");
  await dialog
    .getByRole("button", { name: "核对提交状态", exact: true })
    .click();
  await expect(
    dialog.getByRole("button", { name: "提交作业", exact: true }),
  ).toBeDisabled();
  expect(writes).toBe(1);
  expect(reads).toBeGreaterThanOrEqual(3);
});
