import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import Login from "./Login.vue";
import ForgotPassword from "./ForgotPassword.vue";
import Onboarding from "./Onboarding.vue";
import http from "../api/http";
import notify from "../utils/notify";

const mocks = vi.hoisted(() => ({
  push: vi.fn(),
  route: { query: {} },
  auth: {
    token: "",
    accountRevision: 0,
    logout: vi.fn(),
    rolePending: false,
    profile: null,
    applySession: vi.fn(),
    fetchProfile: vi.fn(),
    setProfile: vi.fn(),
  },
}));
vi.mock("vue-router", () => ({
  useRouter: () => ({ push: mocks.push }),
  useRoute: () => mocks.route,
  onBeforeRouteLeave: vi.fn(),
}));
vi.mock("vue-i18n", () => ({
  useI18n: () => ({ t: (key) => key, tm: () => [] }),
  createI18n: () => ({
    global: {
      locale: { value: "zh-CN" },
      availableLocales: ["zh-CN"],
      setLocaleMessage: () => {},
      t: (key) => key,
    },
  }),
}));
vi.mock("../store/auth", () => ({ useAuthStore: () => mocks.auth }));
vi.mock("../api/http", () => ({ default: { post: vi.fn() } }));
vi.mock("../api/authApi", async () => {
  const { default: http } = await import("../api/http");
  return { requestAuth: (...args) => http.post(...args) };
});
vi.mock("../utils/notify", () => ({
  default: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
}));
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  await new Promise((resolve) => setTimeout(resolve, 350));
  await nextTick();
};
let app, host;
const mount = (component) => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(component);
  app.component("RouterLink", { template: "<a><slot /></a>" });
  app.mount(host);
};
const input = async (id, value) => {
  await nextTick();
  const el = host.querySelector(`#${id}`);
  el.value = value;
  el.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
};
const click = async (selector) => {
  host.querySelector(selector).click();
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
beforeEach(() => {
  vi.clearAllMocks();
  window.matchMedia = vi.fn(() => ({
    matches: false,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
  }));
  mocks.auth.token = "";
  mocks.auth.accountRevision = 0;
  mocks.auth.logout.mockImplementation(async () => {
    mocks.auth.token = "";
    mocks.auth.profile = null;
    mocks.auth.accountRevision++;
  });
  vi.spyOn(console, "warn").mockImplementation(() => {});
  mocks.auth.profile = null;
  mocks.auth.rolePending = false;
  mocks.route.query = {};
  mocks.auth.applySession.mockImplementation(
    (payload, { preserveAccount = false } = {}) => {
      if (!preserveAccount) mocks.auth.accountRevision++;
      mocks.auth.token = payload.accessToken;
      mocks.auth.profile = payload.profile || { role: payload.role };
      mocks.auth.rolePending = payload.role === "PENDING";
    },
  );
  mocks.auth.fetchProfile.mockResolvedValue();
});
afterEach(() => {
  app?.unmount();
  document.body.innerHTML = "";
  vi.restoreAllMocks();
});

describe("actual Element Plus auth forms", () => {
  it("associates validation errors and focuses first invalid input on keyboard submit", async () => {
    mount(Login);
    await submit();
    expect(document.activeElement.id).toBe("login-account");
    expect(
      host.querySelector("#login-account").getAttribute("aria-describedby"),
    ).toBe("login-error");
    expect(host.querySelector("[role=alert]").textContent).toBe(
      "loginPage.messages.passwordRequired",
    );
    expect(http.post).not.toHaveBeenCalled();
  });
  it("locks OTP sending and ignores an old response after switching mode", async () => {
    const old = deferred();
    http.post.mockReturnValue(old.promise);
    mount(Login);
    await click(".switcher-item:nth-child(2)");
    await input("login-phone", "13800000000");
    await click(".otp-btn-inner");
    await click(".otp-btn-inner");
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(http.post.mock.calls[0][1]).toEqual({
      channel: "sms",
      receiver: "13800000000",
    });
    await click(".switcher-item:nth-child(3)");
    old.resolve({});
    await flush();
    expect(notify.success).not.toHaveBeenCalled();
    expect(host.querySelector(".otp-btn-inner").textContent).not.toContain(
      "60s",
    );
    expect(http.post.mock.calls[0][2].signal.aborted).toBe(true);
  });
  it("never installs a late login identity after mode change", async () => {
    const old = deferred();
    http.post.mockReturnValue(old.promise);
    mount(Login);
    await input("login-account", "alice");
    await input("login-password", "secret");
    await submit();
    expect(http.post).toHaveBeenCalledTimes(1);
    await click(".switcher-item:nth-child(2)");
    old.resolve({ data: { data: { accessToken: "late", role: "TEACHER" } } });
    await flush();
    expect(mocks.auth.applySession).not.toHaveBeenCalled();
    expect(mocks.push).not.toHaveBeenCalled();
  });
  it("takes a password request snapshot and uses safe returnTo with server identity", async () => {
    const old = deferred();
    http.post.mockReturnValue(old.promise);
    mocks.route.query.returnTo = "/courses?view=mine";
    mount(Login);
    await input("login-account", "alice");
    await input("login-password", "secret");
    await submit();
    await input("login-account", "bob");
    expect(http.post.mock.calls[0][1]).toEqual({
      account: "alice",
      password: "secret",
    });
    old.resolve({ data: { data: { accessToken: "a", role: "STUDENT" } } });
    await flush();
    expect(mocks.push).toHaveBeenCalledWith("/courses?view=mine");
  });
  it("shows server errors once and allows retry without losing password draft", async () => {
    http.post.mockRejectedValue({
      response: { data: { msg: "Incorrect credentials" } },
    });
    mount(Login);
    await input("login-account", "alice");
    await input("login-password", "secret");
    await submit();
    expect(host.querySelector("[role=alert]").textContent).toBe(
      "Incorrect credentials",
    );
    expect(host.querySelector("#login-password").value).toBe("secret");
    expect(notify.error).not.toHaveBeenCalled();
    await submit();
    expect(http.post).toHaveBeenCalledTimes(2);
  });
  it("does not apply a login after unmount", async () => {
    const old = deferred();
    http.post.mockReturnValue(old.promise);
    mount(Login);
    await input("login-account", "alice");
    await input("login-password", "secret");
    await submit();
    expect(http.post).toHaveBeenCalledTimes(1);
    app.unmount();
    app = null;
    old.resolve({ data: { data: { accessToken: "late", role: "STUDENT" } } });
    await flush();
    expect(mocks.auth.applySession).not.toHaveBeenCalled();
  });
  it("retains reset drafts on failure and permits retry", async () => {
    http.post.mockRejectedValue({
      response: { data: { msg: "Invalid code" } },
    });
    mount(ForgotPassword);
    await input("forgot-receiver", "alice@example.com");
    await input("forgot-code", "123456");
    await submit();
    await input("forgot-password", "Password123");
    await input("forgot-confirm", "Password123");
    await submit();
    expect(host.querySelector("[role=alert]").textContent).toBe("Invalid code");
    expect(host.querySelector("#forgot-password").value).toBe("Password123");
    await submit();
    expect(http.post).toHaveBeenCalledTimes(2);
    expect(http.post.mock.calls[0][1].code).toBe("123456");
  });
  it("submits the selected role once, then navigates to the actual server role", async () => {
    mocks.auth.rolePending = true;
    const old = deferred();
    http.post.mockReturnValue(old.promise);
    mount(Onboarding);
    await click(".role-card");
    await click(".selection-submit");
    await click(".selection-submit");
    expect(http.post).toHaveBeenCalledTimes(1);
    old.resolve({ data: { data: { accessToken: "server", role: "TEACHER" } } });
    await flush();
    expect(mocks.push).toHaveBeenCalledWith("/teach/overview");
  });
  it("unlocks OTP retries after network failure and starts cooldown only after success", async () => {
    http.post
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce({});
    mount(Login);
    await click(".switcher-item:nth-child(3)");
    await input("login-email", "alice@example.com");
    await click(".otp-btn-inner");
    expect(host.querySelector("[role=alert]").textContent).toBe(
      "loginPage.messages.sendFailed",
    );
    expect(host.querySelector(".otp-btn-inner").disabled).toBe(false);
    await click(".otp-btn-inner");
    expect(http.post).toHaveBeenCalledTimes(2);
    expect(host.querySelector(".otp-btn-inner").disabled).toBe(true);
    expect(host.querySelector(".otp-btn-inner").textContent).toContain("60s");
  });
  it("keeps failed onboarding selection and blocks late navigation after unmount", async () => {
    mocks.auth.rolePending = true;
    http.post.mockRejectedValueOnce(new Error("offline"));
    mount(Onboarding);
    await click(".role-card");
    await click(".selection-submit");
    expect(host.querySelector(".role-card").getAttribute("aria-pressed")).toBe(
      "true",
    );
    const old = deferred();
    http.post.mockReturnValueOnce(old.promise);
    await click(".selection-submit");
    app.unmount();
    app = null;
    old.resolve({ data: { data: { accessToken: "late", role: "TEACHER" } } });
    await flush();
    expect(mocks.auth.applySession).not.toHaveBeenCalled();
    expect(mocks.push).not.toHaveBeenCalled();
  });
  it.each(["preflight", "401 retry"])(
    "accepts a same-account %s rotation while choosing a role",
    async () => {
      mocks.auth.rolePending = true;
      mocks.auth.token = "old";
      http.post.mockImplementationOnce(async () => {
        // The real HTTP layer may rotate before dispatch or while retrying 401.
        mocks.auth.token = "rotated";
        return {
          data: { data: { accessToken: "role-token", role: "TEACHER" } },
        };
      });
      mocks.auth.fetchProfile.mockImplementationOnce(async () => {
        mocks.auth.token = "profile-rotated";
      });
      mount(Onboarding);
      await click(".role-card");
      await click(".selection-submit");
      expect(mocks.auth.applySession).toHaveBeenCalledWith(
        expect.objectContaining({ role: "TEACHER" }),
        { preserveAccount: true },
      );
      expect(mocks.push).toHaveBeenCalledWith("/teach/overview");
    },
  );
  it("rejects a same-token logout/relogin ABA while choosing a role", async () => {
    mocks.auth.rolePending = true;
    mocks.auth.token = "reused";
    const old = deferred();
    http.post.mockReturnValueOnce(old.promise);
    mount(Onboarding);
    await click(".role-card");
    await click(".selection-submit");
    await mocks.auth.logout();
    mocks.auth.applySession({ accessToken: "reused", role: "PENDING" });
    mocks.auth.applySession.mockClear();
    old.resolve({ data: { data: { accessToken: "late", role: "TEACHER" } } });
    await flush();
    expect(mocks.auth.applySession).not.toHaveBeenCalled();
    expect(mocks.push).not.toHaveBeenCalled();
  });
  it("diagnoses profile failure without credentials and falls back to a supported server login identity", async () => {
    http.post.mockResolvedValueOnce({
      data: { data: { accessToken: "a", role: "TEACHER" } },
    });
    mocks.auth.fetchProfile.mockRejectedValueOnce({
      response: { status: 200, data: { code: 503 } },
      config: { password: "secret" },
    });
    mount(Login);
    await input("login-account", "alice");
    await input("login-password", "secret");
    await submit();
    expect(console.warn).toHaveBeenCalledWith(
      "[AUTH] Profile unavailable after login",
      { status: 200, code: 503 },
    );
    expect(JSON.stringify(console.warn.mock.calls)).not.toContain("secret");
    expect(mocks.push).toHaveBeenCalledWith("/teach/overview");
  });
  it.each([undefined, "UNKNOWN"])(
    "never reports login success after profile failure without valid role %s",
    async (role) => {
      http.post.mockResolvedValueOnce({
        data: { data: { accessToken: "a", role } },
      });
      mocks.auth.fetchProfile.mockRejectedValueOnce({
        response: { data: { code: 403 } },
      });
      mount(Login);
      await input("login-account", "alice");
      await input("login-password", "secret");
      await submit();
      expect(mocks.auth.logout).toHaveBeenCalledOnce();
      expect(mocks.push).not.toHaveBeenCalled();
      expect(notify.success).not.toHaveBeenCalled();
      expect(host.querySelector("[role=alert]")).not.toBeNull();
    },
  );
});
