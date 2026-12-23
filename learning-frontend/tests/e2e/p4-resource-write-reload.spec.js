import { Buffer } from "node:buffer";
import { writeFileSync } from "node:fs";
import { test, expect } from "@playwright/test";
import { seedSession, fulfillApi } from "./helpers";

test.use({ serviceWorkers: "block" });
const account = {
  id: 9472,
  username: "synthetic-write-reload",
  role: "TEACHER",
};
const file = {
  name: "synthetic-reload.wav",
  mimeType: "audio/wav",
  buffer: Buffer.from("synthetic-resource-write-bytes"),
};

async function setup(
  page,
  {
    committed = true,
    failedRead = false,
    selectedFile = file,
    retryStatus = null,
  } = {},
) {
  await seedSession(page, account);
  const evidence = { posts: [], receipts: [], calls: [], errors: [] };
  let savedKey;
  page.on("pageerror", (error) => evidence.errors.push(error.message));
  await page.context().route("**/ws/**", (route) => route.abort());
  await page.context().route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    evidence.calls.push({ method: request.method(), path: url.pathname });
    if (url.pathname === "/api/auth/me") return fulfillApi(route, account);
    if (url.pathname === "/api/courses/teaching")
      return fulfillApi(route, [
        { id: 7, title: "Synthetic course" },
        { id: 8, title: "Synthetic other course" },
      ]);
    if (url.pathname.endsWith("/sections"))
      return fulfillApi(route, [{ id: 71, title: "Synthetic section" }]);
    if (url.pathname === "/api/resources") return fulfillApi(route, []);
    if (url.pathname === "/api/resources/upload") {
      savedKey = request.headers()["idempotency-key"];
      evidence.posts.push({ key: savedKey });
      if (evidence.posts.length > 1 && retryStatus)
        return fulfillApi(
          route,
          retryStatus === 200 ? { id: 81 } : null,
          retryStatus,
        );
      return route.abort("failed");
    }
    if (url.pathname.startsWith("/api/teaching-writes/")) {
      const requestKey = url.pathname.split("/").at(-1);
      evidence.receipts.push(requestKey);
      if (failedRead) return fulfillApi(route, null, 503);
      return fulfillApi(route, {
        requestKey,
        state: committed ? "COMPLETED" : "UNCONFIRMED",
        operation: committed ? "RESOURCE_UPLOAD" : null,
        resultKind: committed ? "RESOURCE" : null,
        resultId: committed ? 81 : null,
      });
    }
    if (request.method() !== "GET")
      throw Error(`Unexpected ${request.method()} ${url.pathname}`);
    return fulfillApi(route, []);
  });
  await page.goto("/teach/resources");
  await expect(
    page.locator(".header-actions .el-select").first(),
  ).toContainText("Synthetic course");
  await page.locator("input[type=file]").first().setInputFiles(selectedFile);
  await expect(page.locator(".upload-queue li")).toContainText("结果待确认");
  expect(savedKey).toMatch(/^[0-9a-f-]{36}$/i);
  page.on("dialog", (dialog) => dialog.accept());
  return { evidence, savedKey };
}

for (const width of [390, 1440]) {
  test(`resource upload restores committed ID by GET after actual reload at ${width}`, async ({
    page,
  }, testInfo) => {
    await page.setViewportSize({ width, height: 900 });
    const { evidence, savedKey } = await setup(page);
    await page.reload();
    await expect(page.locator(".upload-queue li")).toContainText("文件已保存");
    expect(evidence.posts).toEqual([{ key: savedKey }]);
    expect(evidence.receipts).toContain(savedKey);
    expect(evidence.errors).toEqual([]);
    await page.screenshot({
      path: testInfo.outputPath("recovery.png"),
      fullPage: true,
    });
    writeFileSync(
      testInfo.outputPath("evidence.json"),
      JSON.stringify(evidence, null, 2),
    );
  });
}

test("unconfirmed resource upload stays available after actual reload without automatic POST", async ({
  page,
}, testInfo) => {
  const { evidence, savedKey } = await setup(page, { committed: false });
  await page.reload();
  await expect(page.locator(".upload-queue li")).toContainText("结果待确认");
  expect(evidence.posts).toEqual([{ key: savedKey }]);
  expect(evidence.receipts).toContain(savedKey);
  expect(evidence.errors).toEqual([]);
  writeFileSync(
    testInfo.outputPath("evidence.json"),
    JSON.stringify(evidence, null, 2),
  );
});

test("failed receipt GET preserves unresolved upload on reload", async ({
  page,
}, testInfo) => {
  const { evidence, savedKey } = await setup(page, { failedRead: true });
  await page.reload();
  await expect(page.locator(".upload-queue li")).toContainText("结果待确认");
  expect(evidence.posts).toEqual([{ key: savedKey }]);
  expect(evidence.receipts).toContain(savedKey);
  expect(evidence.errors).toEqual([]);
  writeFileSync(
    testInfo.outputPath("evidence.json"),
    JSON.stringify(evidence, null, 2),
  );
});

test("an explicit reselected file retries the persisted upload key after reload", async ({
  page,
}, testInfo) => {
  const selectedFile = testInfo.outputPath(file.name);
  writeFileSync(selectedFile, file.buffer);
  const { evidence, savedKey } = await setup(page, {
    committed: false,
    selectedFile,
    retryStatus: 200,
  });
  await page.reload();
  const recovered = page.locator(
    `[data-testid=teaching-write-recovery] [data-request-key="${savedKey}"]`,
  );
  await expect(recovered).toHaveAttribute("data-state", "UNCONFIRMED");
  expect(evidence.posts).toHaveLength(1);
  await recovered.locator("input[type=file]").setInputFiles(selectedFile);
  await expect(recovered).toHaveAttribute("data-state", "COMPLETED");
  await expect(recovered.locator("[data-result-id]")).toHaveAttribute(
    "data-result-id",
    "81",
  );
  await expect(page.locator(".upload-queue li")).toContainText("文件已保存");
  expect(evidence.posts).toEqual([{ key: savedKey }, { key: savedKey }]);
  expect(evidence.errors).toEqual([]);
  writeFileSync(
    testInfo.outputPath("evidence.json"),
    JSON.stringify(evidence, null, 2),
  );
});

test("a conflict during explicit upload retry retains the same unresolved key on another reload", async ({
  page,
}, testInfo) => {
  const selectedFile = testInfo.outputPath(file.name);
  writeFileSync(selectedFile, file.buffer);
  const { evidence, savedKey } = await setup(page, {
    committed: false,
    selectedFile,
    retryStatus: 409,
  });
  await page.reload();
  const recovered = page.locator(
    `[data-testid=teaching-write-recovery] [data-request-key="${savedKey}"]`,
  );
  await expect(recovered).toHaveAttribute("data-state", "UNCONFIRMED");
  await recovered.locator("input[type=file]").setInputFiles(selectedFile);
  await expect(recovered.locator("[role=alert]")).toHaveCount(1);
  await expect(recovered).toHaveAttribute("data-state", "UNCONFIRMED");
  await page.reload();
  await expect(recovered).toHaveAttribute("data-state", "UNCONFIRMED");
  expect(evidence.posts).toEqual([{ key: savedKey }, { key: savedKey }]);
  expect(
    evidence.receipts.filter((key) => key === savedKey).length,
  ).toBeGreaterThanOrEqual(2);
  expect(evidence.errors).toEqual([]);
  writeFileSync(
    testInfo.outputPath("evidence.json"),
    JSON.stringify(evidence, null, 2),
  );
});
