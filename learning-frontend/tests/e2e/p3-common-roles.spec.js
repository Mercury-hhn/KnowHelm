import { test, expect } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { seedSession, fulfillApi } from "./helpers";
test.use({ serviceWorkers: "block" });
const folder =
  "D:/biyesheji/xuexitong/.local/teaching-core/p3-common-roles-browser";
mkdirSync(folder, { recursive: true });
async function setup(page, role) {
  const profile = {
    id: 9300 + ["STUDENT", "TEACHER", "ADMIN"].indexOf(role),
    username: `synthetic-common-${role.toLowerCase()}`,
    role,
  };
  await seedSession(page, profile);
  const state = { calls: [], deny: false };
  await page.context().route("**/api/**", async (route) => {
    const r = route.request(),
      p = new URL(r.url()).pathname;
    state.calls.push({ path: p, method: r.method() });
    if (p === "/api/auth/me" || p === "/api/auth/profile")
      return fulfillApi(route, profile);
    if (r.method() !== "GET" && r.method() !== "PUT")
      throw Error(`Unexpected ${r.method()} ${p}`);
    if (p === "/api/messages/conversations")
      return fulfillApi(
        route,
        state.deny
          ? null
          : [
              {
                peerId: 3,
                peerName: "Synthetic authorized peer",
                unread: 0,
                lastMessage: "Synthetic message",
              },
            ],
        state.deny ? 403 : 200,
      );
    if (p === "/api/messages/conversation/3")
      return fulfillApi(route, [
        {
          id: 1,
          senderId: 3,
          receiverId: profile.id,
          content: `Synthetic ${role} message`,
          createdAt: "2026-10-31T10:00:00",
        },
      ]);
    if (p === "/api/notifications/history")
      return fulfillApi(
        route,
        state.deny
          ? null
          : [
              {
                id: 1,
                title: `Synthetic ${role} notification`,
                content: "Synthetic notification body",
                type: "SYSTEM",
                read: true,
                createdAt: "2026-10-31T10:00:00",
              },
            ],
        state.deny ? 403 : 200,
      );
    if (p === "/api/notifications/unread-count")
      return fulfillApi(route, { count: 0 });
    if (p === "/api/notifications/missed") return fulfillApi(route, []);
    if (p === "/api/notices")
      return fulfillApi(route, [
        {
          id: 1,
          title: "Synthetic published announcement",
          content: "Synthetic published body",
          createdAt: "2026-10-31T10:00:00",
          priority: "NORMAL",
        },
      ]);
    if (p === "/api/profile/me")
      return fulfillApi(
        route,
        state.deny
          ? null
          : {
              totalStudySeconds: 0,
              streakDays: 0,
              aiSessionCount: 0,
              activeDays7d: 0,
              activeDays30d: 0,
            },
        state.deny ? 403 : 200,
      );
    if (p === "/api/stats/student/dashboard")
      return fulfillApi(route, {
        submittedAssignments: 0,
        studyDates: [],
        studyHours: [],
      });
    if (p === "/api/assignments/learning" || p === "/api/enrollments")
      return fulfillApi(route, []);
    if (p === "/api/podcast/list")
      return fulfillApi(
        route,
        state.deny
          ? null
          : [{ id: 1, title: `Synthetic ${role} audio`, status: "processing" }],
        state.deny ? 403 : 200,
      );
    return fulfillApi(route, []);
  });
  return state;
}
for (const role of ["STUDENT", "TEACHER", "ADMIN"]) {
  test(`mock ${role} shared messages preserve authorized content and recover from refusal`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 950 });
    const state = await setup(page, role);
    await page.goto("/messages");
    await expect(page).toHaveURL(/\/messages$/);
    await page.locator(".conv-item").click();
    await expect(page.locator(".chat-bubble")).toContainText(
      `Synthetic ${role} message`,
    );
    await page.screenshot({
      path: `${folder}/${role}-messages.png`,
      fullPage: true,
    });
    state.deny = true;
    await page.reload();
    await expect(page.locator(".messages-page [role=alert]")).toBeVisible();
    await expect(page.locator(".conv-item")).toHaveCount(0);
    state.deny = false;
    await page.locator(".messages-page [role=alert] button").click();
    await expect(page.locator(".conv-item")).toHaveCount(1);
    expect(state.calls.some((c) => c.method === "POST")).toBe(false);
  });
  test(`mock ${role} shared notices render real zero and published announcement`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 950 });
    const state = await setup(page, role);
    await page.goto("/notices");
    await expect(page).toHaveURL(/\/notices$/);
    await expect(page.locator(".notice-card")).toHaveCount(1);
    await expect(page.locator(".notice-title")).toHaveText(
      `Synthetic ${role} notification`,
    );
    await page.locator(".system-pill-tabs button").nth(1).click();
    await expect(page.locator(".announcement-title")).toHaveText(
      "Synthetic published announcement",
    );
    await page.screenshot({
      path: `${folder}/${role}-notices.png`,
      fullPage: true,
    });
    expect(state.calls.every((c) => c.method === "GET")).toBe(true);
  });
  test(`mock ${role} shared personal page omits student-only requests for other roles`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 950 });
    const state = await setup(page, role);
    await page.goto("/me");
    await expect(page).toHaveURL(/\/me$/);
    await expect(page.locator(".me-page")).toHaveAttribute(
      "aria-busy",
      "false",
    );
    await expect(page.locator(".profile-content")).toBeVisible();
    expect(
      state.calls.some((c) => c.path === "/api/stats/student/dashboard"),
    ).toBe(role === "STUDENT");
    expect(
      state.calls.some((c) => c.path === "/api/assignments/learning"),
    ).toBe(role === "STUDENT");
    await page.screenshot({ path: `${folder}/${role}-me.png`, fullPage: true });
    expect(state.calls.every((c) => c.method === "GET")).toBe(true);
  });
  test(`mock ${role} podcast route follows existing access contract without generation`, async ({
    page,
  }) => {
    const state = await setup(page, role);
    await page.goto("/podcasts");
    if (role === "ADMIN") {
      await expect(page).toHaveURL(/\/admin\/dashboard$/);
      expect(state.calls.some((c) => c.path === "/api/podcast/list")).toBe(
        false,
      );
    } else {
      await expect(page).toHaveURL(/\/podcasts$/);
      await expect(page.locator(".podcasts-page")).toContainText(
        `Synthetic ${role} audio`,
      );
      await expect(page.locator(".loading-list")).toHaveCount(0);
      await page.screenshot({
        path: `${folder}/${role}-podcasts.png`,
        fullPage: true,
      });
    }
    expect(state.calls.every((c) => c.method === "GET")).toBe(true);
  });
}
