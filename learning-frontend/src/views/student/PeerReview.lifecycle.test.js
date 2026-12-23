/* eslint-disable vue/one-component-per-file, vue/require-prop-types */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import en from "@/locales/en-US.json";
import Page from "./PeerReviewSubmitPage.vue";
import Tasks from "./PeerReviewTasksPage.vue";
const auth = reactive({
  accountRevision: 0,
  profile: { id: 1 },
  isAuthenticated: true,
});
const route = reactive({ params: { id: "5" }, query: { submissionId: "9" } });
const get = vi.fn(),
  post = vi.fn(),
  confirm = vi.fn();
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("vue-router", () => ({
  useRoute: () => route,
  useRouter: () => ({ push: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
}));
vi.mock("@/api/http", () => ({
  default: { get: (...args) => get(...args), post: (...args) => post(...args) },
}));
vi.mock("element-plus", () => ({
  ElMessage: { error: vi.fn(), warning: vi.fn(), success: vi.fn() },
  ElMessageBox: { confirm: (...args) => confirm(...args) },
}));
const task = {
  taskId: 5,
  submissionId: 9,
  assignmentTitle: "Private homework",
  content: "Private submission",
  maxScore: 100,
  taskStatus: "OPEN",
  submitted: false,
};
const ok = (rows) => ({ data: { code: 0, data: rows } });
const pending = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const flush = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const apps = [];
async function mount(component = Page) {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(component);
  apps.push(app);
  app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
  for (const name of ["ElCard", "ElFormItem", "ElTabs", "ElTabPane"])
    app.component(name, {
      template: "<section><slot name='header'/><slot/></section>",
    });
  app.component("ElForm", {
    setup(_, { slots, expose }) {
      expose({ validate: () => Promise.resolve(true) });
      return () => h("div", slots.default?.());
    },
  });
  app.component("ElInput", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template: `<textarea :disabled="disabled" :value="modelValue" @input="$emit('update:modelValue', $event.target.value)"/>`,
  });
  app.component("ElButton", {
    props: ["disabled"],
    template: "<button type='button' :disabled='disabled'><slot/></button>",
  });
  app.component("ElPageHeader", { template: "<header/>" });
  app.component("ElTag", { template: "<span><slot/></span>" });
  app.component("ElBacktop", { template: "<span/>" });
  app.directive("loading", {});
  app.config.warnHandler = () => {};
  app.mount(host);
  await flush();
  return host;
}
const submit = async (host) => {
  const field = host.querySelector("textarea");
  field.value = "A useful review with suggestions";
  field.dispatchEvent(new window.Event("input"));
  await flush();
  Array.from(host.querySelectorAll("button"))
    .find((b) => b.textContent.includes(en.studentPeerReview.actions.submit))
    .click();
  await flush();
};
beforeEach(() => {
  vi.clearAllMocks();
  auth.accountRevision = 0;
  auth.profile = { id: 1 };
  auth.isAuthenticated = true;
  get.mockResolvedValue(ok([task]));
  post.mockResolvedValue(ok({}));
  confirm.mockResolvedValue(true);
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
});
describe("peer review account and result lifecycle", () => {
  it("switching accounts discards late reviewer data", async () => {
    const old = pending();
    get.mockReturnValueOnce(old.promise);
    const host = await mount();
    get.mockResolvedValue(
      ok([{ ...task, assignmentTitle: "Current homework" }]),
    );
    auth.accountRevision++;
    await flush();
    old.resolve(ok([task]));
    await flush();
    expect(host.textContent).toContain("Current homework");
    expect(host.textContent).not.toContain("Private homework");
  });
  it("does not post a review after logout while confirmation is open", async () => {
    const old = pending();
    confirm.mockReturnValueOnce(old.promise);
    const host = await mount();
    await submit(host);
    auth.isAuthenticated = false;
    await flush();
    old.resolve(true);
    await flush();
    expect(post).not.toHaveBeenCalled();
    expect(host.querySelector("textarea")).toBeNull();
  });
  it("adopts a closed task after an uncertain write and preserves the draft read-only", async () => {
    const host = await mount();
    get.mockResolvedValue(ok([{ ...task, taskStatus: "CLOSED" }]));
    post.mockRejectedValue({ response: { status: 409 } });
    await submit(host);
    expect(
      host.querySelector('[data-testid="peer-review-submit-closed"]'),
    ).not.toBeNull();
    expect(host.querySelector("textarea").value).toContain("useful review");
    expect(host.querySelector("textarea").disabled).toBe(true);
    expect(post).toHaveBeenCalledTimes(1);
  });
  it("removes submission controls when the authorized task disappears", async () => {
    const host = await mount();
    get.mockResolvedValue(ok([]));
    post.mockRejectedValue(new Error("network"));
    await submit(host);
    expect(
      host.querySelector('[data-testid="peer-review-submit-empty"]'),
    ).not.toBeNull();
    expect(host.querySelector("textarea")).toBeNull();
  });
  it("does not permit repeated writes when the authoritative result is unavailable", async () => {
    const host = await mount();
    get.mockRejectedValue(new Error("offline"));
    post.mockRejectedValue(new Error("network"));
    await submit(host);
    expect(host.querySelector("textarea").disabled).toBe(true);
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    expect(post).toHaveBeenCalledTimes(1);
  });
  it("clears the task list on logout and rejects a late list response", async () => {
    const old = pending();
    get.mockReturnValueOnce(old.promise);
    const host = await mount(Tasks);
    auth.isAuthenticated = false;
    await flush();
    old.resolve(ok([task]));
    await flush();
    expect(host.textContent).not.toContain("Private homework");
  });
});
