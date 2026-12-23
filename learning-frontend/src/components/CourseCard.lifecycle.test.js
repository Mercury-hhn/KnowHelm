/* eslint-disable vue/one-component-per-file */
import { afterEach, beforeEach, it, expect, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import CourseCard from "./CourseCard.vue";
import en from "@/locales/en-US.json";
const state = vi.hoisted(() => ({
  auth: null,
  post: vi.fn(),
  success: vi.fn(),
  error: vi.fn(),
}));
vi.mock("vue-router", () => ({ useRouter: () => ({ push: vi.fn() }) }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("@/api/http", () => ({
  default: { post: (...a) => state.post(...a) },
}));
vi.mock("@/utils/notify", () => ({
  default: {
    success: (...a) => state.success(...a),
    error: (...a) => state.error(...a),
  },
}));
vi.mock("@/utils/protectedAsset", () => ({ loadProtectedAsset: vi.fn() }));
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
let app, host;
const settle = async () => {
  await nextTick();
  await new Promise((r) => setTimeout(r, 0));
};
beforeEach(() => {
  state.auth = reactive({
    token: "test",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
    isAuthenticated: true,
  });
  state.post.mockReset();
  state.success.mockReset();
  state.error.mockReset();
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
for (const outcome of ["resolve", "reject"])
  it(`old favorite ${outcome}/finally cannot affect a new session write`, async () => {
    const old = deferred(),
      fresh = deferred();
    state.post
      .mockReturnValueOnce(old.promise)
      .mockReturnValueOnce(fresh.promise);
    host = document.createElement("div");
    document.body.append(host);
    app = createApp(CourseCard, {
      course: { id: 1, title: "Course", cover: null },
    });
    app.component("RouterLink", {
      props: { to: { type: [String, Object], default: null } },
      template: "<a><slot /></a>",
    });
    app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
    app.mount(host);
    const button = host.querySelector("button");
    button.click();
    await settle();
    state.auth.accountRevision++;
    await settle();
    button.click();
    await settle();
    expect(button.disabled).toBe(true);
    if (outcome === "resolve") old.resolve({});
    else old.reject(new Error("old session"));
    await settle();
    expect(button.disabled).toBe(true);
    expect(state.success).not.toHaveBeenCalled();
    expect(state.error).not.toHaveBeenCalled();
    fresh.resolve({});
    await settle();
    expect(button.disabled).toBe(false);
    expect(state.success).toHaveBeenCalledTimes(1);
    expect(button.getAttribute("aria-pressed")).toBe("true");
  });
