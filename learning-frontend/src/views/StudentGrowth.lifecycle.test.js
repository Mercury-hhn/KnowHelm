import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Achievements from "./Achievements.vue";
import Leaderboard from "@/components/Leaderboard.vue";
const { get, auth } = vi.hoisted(() => ({ get: vi.fn(), auth: {} }));
vi.mock("@/api/http", () => ({ default: { get } }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth.state }));
vi.mock("@/hooks/useStudentLeadCourse", () => ({
  useStudentLeadCourse: () => ({ loadLeadCourse: vi.fn() }),
}));
vi.mock("@/utils/notify", () => ({ default: { warning: vi.fn() } }));
const apps = [];
const ok = (data) => ({ data: { code: 0, data } });
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const flush = async () => {
  for (let i = 0; i < 10; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const mount = async (component, props = {}) => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(component, props);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.component("router-link", { template: "<a><slot /></a>" });
  app.config.warnHandler = () => {};
  app.mount(host);
  apps.push(app);
  await flush();
  return host;
};
const award = (name) => ({
  achievements: [{ id: 1, name, unlocked: true, points: 5 }],
  unlockedCount: 1,
  totalCount: 1,
  totalPoints: 5,
});
const ranking = (username) => ({
  rankings: [{ userId: 1, username, rank: 1, value: 20 }],
  currentUser: null,
});
beforeEach(() => {
  get.mockReset();
  auth.state = reactive({
    isAuthenticated: true,
    accountRevision: 0,
    profile: { id: 1 },
  });
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
});
describe("student growth account and request isolation", () => {
  it("ignores achievements from a previous account and clears on logout", async () => {
    const old = deferred();
    get.mockImplementation((url) =>
      url.endsWith("/all") ? Promise.resolve(ok([])) : old.promise,
    );
    const host = await mount(Achievements);
    get.mockImplementation((url) =>
      Promise.resolve(ok(url.endsWith("/all") ? [] : award("Current award"))),
    );
    auth.state.accountRevision++;
    await flush();
    expect(host.textContent).toContain("Current award");
    old.resolve(ok(award("Old secret")));
    await flush();
    expect(host.textContent).not.toContain("Old secret");
    auth.state.isAuthenticated = false;
    await flush();
    expect(host.textContent).not.toContain("Current award");
  });
  it("does not invent locked awards when only the public catalog succeeds", async () => {
    get.mockImplementation((url) =>
      url.endsWith("/all")
        ? Promise.resolve(ok([{ id: 1, name: "Catalog award", threshold: 10 }]))
        : Promise.reject(new Error("403")),
    );
    const host = await mount(Achievements);
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    expect(host.querySelectorAll(".achievement-card")).toHaveLength(0);
    expect(host.querySelector(".overview-note").textContent.trim()).toBe("--");
    const hints = host.querySelectorAll(".student-metric-rail__hint");
    expect(hints[0].textContent.trim()).toBe("--");
    expect(hints[1].textContent.trim()).toBe("--");
  });
  it("keeps the latest leaderboard filter and displays missing values as unknown", async () => {
    const old = deferred();
    let calls = 0;
    get.mockImplementation((url) =>
      url.includes("leaderboard")
        ? ++calls === 1
          ? old.promise
          : Promise.resolve(
              ok({
                rankings: [
                  { userId: 2, username: "Latest", rank: null, value: null },
                ],
                currentUser: { rank: null, value: null, trend: null },
              }),
            )
        : Promise.resolve(ok({})),
    );
    const host = await mount(Leaderboard, { type: "global" });
    host.querySelectorAll(".leaderboard-shell__chip")[1].click();
    await flush();
    expect(host.textContent).toContain("Latest");
    expect(
      host.querySelector(".leaderboard-podium__score").textContent.trim(),
    ).toBe("--");
    expect(
      host
        .querySelectorAll(".leaderboard-side-card__metric strong")[2]
        .textContent.trim(),
    ).toBe("--");
    old.resolve(ok(ranking("Old period")));
    await flush();
    expect(host.textContent).not.toContain("Old period");
  });
  it("rejects the previous account ranking and ignores responses after unmount", async () => {
    const old = deferred();
    get.mockImplementation((url) =>
      url.includes("leaderboard") ? old.promise : Promise.resolve(ok({})),
    );
    const host = await mount(Leaderboard, { type: "global" });
    get.mockImplementation((url) =>
      Promise.resolve(
        ok(url.includes("leaderboard") ? ranking("Current account") : {}),
      ),
    );
    auth.state.accountRevision++;
    await flush();
    expect(host.textContent).toContain("Current account");
    old.resolve(ok(ranking("Previous account")));
    await flush();
    expect(host.textContent).not.toContain("Previous account");
    const late = deferred();
    get.mockImplementation(() => late.promise);
    host.querySelectorAll(".leaderboard-shell__chip")[1].click();
    await flush();
    apps.pop().unmount();
    late.resolve(ok(ranking("Unmounted")));
    await flush();
    expect(host.textContent).toBe("");
  });
  it("distinguishes forbidden leaderboard reads from an empty successful ranking", async () => {
    get.mockImplementation((url) =>
      url.includes("leaderboard")
        ? Promise.reject(new Error("403"))
        : Promise.resolve(ok({ hours: 0 })),
    );
    const host = await mount(Leaderboard, { type: "global" });
    expect(host.querySelector(".leaderboard-empty--error")).not.toBeNull();
    expect(host.querySelector(".leaderboard-empty__cards")).toBeNull();
  });
});
