/* eslint-disable vue/one-component-per-file */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive, ref } from "vue";
import { createI18n } from "vue-i18n";
import Me from "./Me.vue";
import en from "@/locales/en-US.json";
const get = vi.fn(),
  post = vi.fn(),
  push = vi.fn(),
  toggle = vi.fn(),
  dark = ref(false);
let auth, app, host;
vi.mock("../api/http", () => ({
  default: { get: (...a) => get(...a), post: (...a) => post(...a) },
}));
vi.mock("../store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("vue-router", () => ({ useRouter: () => ({ push }) }));
vi.mock("../hooks/useTheme", () => ({
  useTheme: () => ({ isDark: dark, toggleTheme: toggle }),
}));
const response = (data) => ({ data: { code: 0, data } });
const flush = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const deferred = () => {
  let resolve;
  const promise = new Promise((a) => {
    resolve = a;
  });
  return { promise, resolve };
};
const normalGet = (url) =>
  Promise.resolve(
    response(
      {
        "/api/profile/me": {
          totalStudySeconds: 7200,
          streakDays: 0,
          aiSessionCount: 0,
          aiSessionRatio: 0,
          activeDays7d: 0,
          activeDays30d: 0,
          createdAt: "2020-01-01",
          topCourseTags: ["Private course"],
        },
        "/api/enrollments": [{ id: 3 }],
        "/api/stats/student/dashboard": {
          submittedAssignments: 0,
          studyDates: ["2026-10-29", "2026-10-30"],
          studyHours: [0, 1.5],
        },
        "/api/assignments/learning": [
          { id: 1, title: "Essay", deadline: null },
        ],
      }[url],
    ),
  );
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Me);
  app.use(
    createI18n({ legacy: false, locale: "en-US", messages: { "en-US": en } }),
  );
  app.component("RouterLink", {
    props: { to: String },
    template: '<a :href="to"><slot /></a>',
  });
  app.component("ElIcon", { template: "<span><slot /></span>" });
  app.component("ElDialog", {
    props: { modelValue: Boolean },
    template: '<div v-if="modelValue" role="dialog"><slot /></div>',
  });
  app.component("ElSwitch", {
    props: { modelValue: Boolean },
    emits: ["change"],
    template:
      '<button role="switch" @click="$emit(\'change\',!modelValue)">theme</button>',
  });
  app.mount(host);
  await flush();
};
const click = async (selector) => {
  host.querySelector(selector).click();
  await flush();
};
beforeEach(() => {
  auth = reactive({
    token: "synthetic",
    profile: { id: 1, username: "First", role: "STUDENT" },
    accountRevision: 0,
    isStudent: true,
    logout: vi.fn(),
  });
  get.mockReset().mockImplementation(normalGet);
  post.mockReset().mockResolvedValue(response(null));
  push.mockReset();
  toggle.mockReset();
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Me truthful data and account boundaries", () => {
  it("uses dated observations, real zero and no invented registration date or score", async () => {
    await mount();
    expect(
      [...host.querySelectorAll(".card-value")].map((x) => x.textContent),
    ).toEqual(["2h", "1", "0", "0"]);
    expect(
      [...host.querySelectorAll(".chart-label")].map((x) => x.textContent),
    ).toEqual(["10/29", "10/30"]);
    expect(host.querySelector(".summary-value").textContent).toBe("1.5");
    expect(host.textContent).toContain("0.0%");
    expect(host.querySelector(".score")).toBeNull();
    expect(host.textContent).toContain(en.me.desk.meta.joinedPending);
  });
  it("does not distribute aggregate weekly seconds into fictional daily hours", async () => {
    get.mockImplementation((url) =>
      url === "/api/profile/me"
        ? Promise.resolve(
            response({ weeklyStudySeconds: 25200, activeDays7d: 3 }),
          )
        : url === "/api/stats/student/dashboard"
          ? Promise.resolve(response({}))
          : normalGet(url),
    );
    await mount();
    expect(host.querySelector(".card-value").textContent).toBe("--h");
    expect(host.querySelector(".chart-bars")).toBeNull();
    expect(host.textContent).not.toContain("undefined");
  });
  it("shows permission/read failures and GET retry restores data", async () => {
    get.mockImplementation((url) =>
      url === "/api/profile/me" || url === "/api/enrollments"
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    expect(host.querySelectorAll(".card-value")[1].textContent).toBe("--");
    get.mockImplementation(normalGet);
    await click(".page-alert__action");
    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(host.querySelector(".profile-content")).not.toBeNull();
  });
  it("renders absent profile empty and rejects malformed assignment array", async () => {
    get.mockImplementation((url) =>
      url === "/api/profile/me"
        ? Promise.resolve(response(null))
        : url === "/api/assignments/learning"
          ? Promise.resolve(response({}))
          : normalGet(url),
    );
    await mount();
    expect(host.querySelector(".empty-profile--guided")).not.toBeNull();
    expect(host.querySelector(".activity-list")).toBeNull();
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
  });
  it("keeps independent successful data when the profile is explicitly absent", async () => {
    get.mockImplementation((url) =>
      url === "/api/profile/me"
        ? Promise.resolve(response(null))
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector(".empty-profile--guided")).not.toBeNull();
    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(
      [...host.querySelectorAll(".card-value")].map((node) => node.textContent),
    ).toEqual(["--h", "1", "0", "--"]);
    expect(host.querySelector(".activity-title").textContent).toBe("Essay");
    expect(host.querySelector(".summary-value").textContent).toBe("1.5");
    expect(host.querySelector(".me-page").getAttribute("aria-busy")).toBe(
      "false",
    );
    expect(post).not.toHaveBeenCalled();
  });
  it("does not present partial or invalid dated samples as a calculated total", async () => {
    get.mockImplementation((url) =>
      url === "/api/stats/student/dashboard"
        ? Promise.resolve(
            response({
              studyDates: ["2026-10-30", "invalid", "2026-10-31"],
              studyHours: [1, 99, null],
            }),
          )
        : normalGet(url),
    );
    await mount();
    expect(
      [...host.querySelectorAll(".chart-value")].map((x) => x.textContent),
    ).toEqual(["1", "--", "--"]);
    expect(host.querySelector(".summary-value").textContent).toBe("--");
  });
  it.each(["TEACHER", "ADMIN"])("avoids student APIs as %s", async (role) => {
    auth.isStudent = false;
    auth.profile.role = role;
    await mount();
    expect(
      get.mock.calls.some(
        ([url]) => url.includes("/student/") || url.includes("/assignments/"),
      ),
    ).toBe(false);
    expect(host.querySelector(".chart-bars")).toBeNull();
  });
  it("ignores delayed previous-account reads and clears private data on signout", async () => {
    const old = deferred();
    get.mockImplementation(() => old.promise);
    await mount();
    get.mockImplementation(normalGet);
    auth.profile = { id: 2, username: "Second", role: "STUDENT" };
    auth.accountRevision++;
    await flush();
    old.resolve(
      response({ topCourseTags: ["OLD PRIVATE"], totalStudySeconds: 999999 }),
    );
    await flush();
    expect(host.textContent).not.toContain("OLD PRIVATE");
    expect(host.querySelector(".card-value").textContent).toBe("2h");
    auth.token = null;
    await flush();
    expect(host.textContent).not.toContain("Private course");
    expect(host.querySelector(".card-value").textContent).toBe("--h");
  });
  it("refreshes once and rereads snapshot via GET", async () => {
    await mount();
    const pending = deferred();
    post.mockReturnValue(pending.promise);
    await click(".refresh-btn");
    await click(".refresh-btn");
    expect(post).toHaveBeenCalledTimes(1);
    get.mockClear();
    pending.resolve(response(null));
    await flush();
    expect(get).toHaveBeenCalledWith("/api/profile/me", {
      silentHttpError: true,
    });
    expect(host.querySelector(".refresh-btn").disabled).toBe(false);
  });
  it("locks uncertain refresh without repeating POST", async () => {
    await mount();
    post.mockRejectedValue(new Error("offline"));
    await click(".refresh-btn");
    expect(host.querySelector(".refresh-btn").disabled).toBe(true);
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    host.querySelector(".refresh-btn").click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    get.mockImplementation((url) =>
      url === "/api/profile/me"
        ? Promise.reject(new Error("offline"))
        : normalGet(url),
    );
    await click(".page-alert__action");
    expect(host.querySelector(".refresh-btn").disabled).toBe(true);
    get.mockImplementation(normalGet);
    await click(".page-alert__action");
    expect(host.querySelector(".refresh-btn").disabled).toBe(false);
    expect(post).toHaveBeenCalledTimes(1);
  });
  it("ignores late refresh after account signout", async () => {
    await mount();
    const pending = deferred();
    post.mockReturnValue(pending.promise);
    await click(".refresh-btn");
    auth.token = null;
    await flush();
    get.mockClear();
    pending.resolve(response(null));
    await flush();
    expect(get).not.toHaveBeenCalled();
  });
  it("shows logout failure and does not redirect a newly signed-in account", async () => {
    await mount();
    auth.logout.mockRejectedValue(new Error("offline"));
    await click(".quick-links button");
    expect(push).not.toHaveBeenCalled();
    expect(host.textContent).toContain(en.me.desk.messages.logoutFailed);
    const pending = deferred();
    auth.logout.mockReturnValue(pending.promise);
    await click(".quick-links button");
    auth.profile = { id: 2, username: "New", role: "STUDENT" };
    pending.resolve();
    await flush();
    expect(push).not.toHaveBeenCalled();
  });
  it("uses shared immediate theme with no fictitious save", async () => {
    await mount();
    await click(".action-btn");
    expect(host.querySelector('[role="dialog"]').textContent).toContain(
      en.me.desk.settings.profileReadOnly,
    );
    await click('[role="switch"]');
    expect(toggle).toHaveBeenCalledOnce();
    expect(post).not.toHaveBeenCalled();
    expect(host.querySelector('a[href="/notices"]')).not.toBeNull();
  });
});
