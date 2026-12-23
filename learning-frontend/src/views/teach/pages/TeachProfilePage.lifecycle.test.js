import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Profile from "./TeachProfilePage.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn() },
  auth: {},
  confirm: vi.fn(),
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("element-plus", () => ({ ElMessageBox: { confirm: mocks.confirm } }));
vi.mock("vue-router", () => ({
  onBeforeRouteLeave: (fn) => {
    mocks.leave = fn;
  },
}));
let app, host, settings, profile;
const ok = (data) => ({ data: { code: 0, data } }),
  deferred = () => {
    let resolve, reject;
    const promise = new Promise((a, b) => {
      resolve = a;
      reject = b;
    });
    return { promise, resolve, reject };
  };
const flush = async () => {
  for (let i = 0; i < 14; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Profile);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.mount(host);
  await flush();
};
const fill = async (value) => {
  const input = host.querySelector("#completion-threshold");
  input.value = String(value);
  input.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
};
const submit = async () => {
  host
    .querySelector("form")
    .dispatchEvent(
      new window.Event("submit", { bubbles: true, cancelable: true }),
    );
  await flush();
};
const normalGet = async (url) =>
  ok(url.endsWith("/alerts") ? { ...settings } : profile);
beforeEach(() => {
  vi.clearAllMocks();
  mocks.auth.state = reactive({
    token: "synthetic",
    accountRevision: 0,
    profile: { id: 7, role: "TEACHER" },
  });
  settings = { completionThreshold: 80, riskThreshold: 30 };
  profile = {
    userId: 7,
    totalClasses: 0,
    totalLearners: null,
    activeClassrooms30d: 2,
    aiReviewSessions: 3,
  };
  mocks.http.get.mockImplementation(normalGet);
  mocks.confirm.mockResolvedValue(true);
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Teacher profile actual threshold and snapshot contracts", () => {
  it("shows real fields, preserves zero and unknown, and uses only supported settings", async () => {
    await mount();
    expect(
      [...host.querySelectorAll(".stat-card strong")].map((x) => x.textContent),
    ).toEqual(["0", "—", "2", "3"]);
    expect(host.querySelectorAll("input")).toHaveLength(2);
    expect(host.querySelector("#completion-threshold").value).toBe("80");
    expect(host.querySelector("input[type=checkbox]")).toBeNull();
  });
  it("does not replace denied settings with guessed defaults", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/alerts")
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector(".alert-section [role=alert]")).not.toBeNull();
    expect(host.querySelectorAll("input")).toHaveLength(0);
    expect(mocks.http.post).not.toHaveBeenCalled();
  });
  it("requires POST and matching authorized readback before confirming save", async () => {
    await mount();
    await fill(72);
    mocks.http.post.mockImplementation(async (url, payload) => {
      settings = { ...payload };
      return ok({ ...payload });
    });
    await submit();
    expect(mocks.http.post).toHaveBeenCalledWith(
      "/api/profile/teacher/alerts",
      { completionThreshold: 72, riskThreshold: 30 },
    );
    expect(host.textContent).toContain("teachProfilePage.messages.alertsSaved");
    expect(host.querySelector("button[type=submit]").disabled).toBe(true);
  });
  it("locks duplicates and preserves an uncertain write until readback matches", async () => {
    await mount();
    await fill(73);
    mocks.http.post.mockRejectedValue({
      response: { status: 502, data: { code: 403 } },
    });
    await submit();
    expect(host.querySelector("#completion-threshold").value).toBe("73");
    expect(host.querySelector("button[type=submit]").disabled).toBe(true);
    await submit();
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    settings.completionThreshold = 73;
    host.querySelector(".form-actions button[type=button]").click();
    await flush();
    expect(host.textContent).not.toContain(
      "teachProfilePage.contract.saveUnknown",
    );
    expect(host.textContent).not.toContain(
      "teachProfilePage.contract.saveFailed",
    );
    expect(host.querySelector("button[type=submit]").disabled).toBe(true);
    expect(host.textContent).not.toContain(
      "teachProfilePage.messages.alertsSaved",
    );
  });
  it("explicit rejection keeps draft available for correction", async () => {
    await mount();
    await fill(74);
    mocks.http.post.mockRejectedValue({ response: { status: 403 } });
    await submit();
    expect(host.querySelector("#completion-threshold").value).toBe("74");
    expect(host.querySelector("button[type=submit]").disabled).toBe(false);
    expect(host.textContent).toContain("teachProfilePage.contract.saveFailed");
  });
  it("prevents duplicate posts while saving", async () => {
    await mount();
    await fill(75);
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await submit();
    await submit();
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    settings.completionThreshold = 75;
    wait.resolve(ok({ ...settings }));
    await flush();
  });
  it("does not accept null acknowledgement as saved when server data disagrees", async () => {
    await mount();
    await fill(76);
    mocks.http.post.mockResolvedValue(ok(null));
    await submit();
    expect(host.textContent).not.toContain(
      "teachProfilePage.messages.alertsSaved",
    );
    expect(host.querySelector("#completion-threshold").value).toBe("76");
    expect(host.querySelector("button[type=submit]").disabled).toBe(true);
  });
  it("rejects late account reads and writes and clears role-revoked data", async () => {
    await mount();
    await fill(77);
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await submit();
    mocks.auth.state.profile = { id: 8, role: "STUDENT" };
    await flush();
    const before = mocks.http.get.mock.calls.length;
    wait.resolve(ok({ completionThreshold: 77, riskThreshold: 30 }));
    await flush();
    expect(host.querySelectorAll("input")).toHaveLength(0);
    expect(host.textContent).not.toContain(
      "teachProfilePage.messages.alertsSaved",
    );
    expect(mocks.http.get).toHaveBeenCalledTimes(before);
  });
  it("guards navigation and keeps dirty input when discard is cancelled", async () => {
    await mount();
    await fill(70);
    mocks.confirm.mockRejectedValue("cancel");
    expect(await mocks.leave()).toBe(false);
    host.querySelector(".form-actions button[type=button]").click();
    await flush();
    expect(host.querySelector("#completion-threshold").value).toBe("70");
  });
  it("refresh failure uses GET recovery and never claims a successful refresh", async () => {
    await mount();
    mocks.http.post.mockRejectedValue({ response: { status: 503 } });
    host.querySelector(".page-header button").click();
    await flush();
    expect(host.textContent).toContain(
      "teachProfilePage.contract.refreshUnknown",
    );
    expect(host.querySelector(".page-header button").disabled).toBe(true);
    host.querySelector(".teach-profile-page > .error-state button").click();
    await flush();
    expect(host.textContent).not.toContain(
      "teachProfilePage.contract.refreshUnknown",
    );
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
});
