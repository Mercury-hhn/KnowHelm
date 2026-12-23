import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Graph from "./TeachKnowledgeGraphPage.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn() },
  auth: {},
  success: vi.fn(),
  confirm: vi.fn(),
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("@/utils/notify", () => ({ confirmAction: mocks.confirm }));
vi.mock("vue-router", () => ({
  onBeforeRouteLeave: (fn) => {
    mocks.leave = fn;
  },
}));
vi.mock("element-plus", () => ({
  ElMessage: { success: mocks.success, warning: vi.fn(), error: vi.fn() },
}));
const ok = (data) => ({ data: { code: 0, data } });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let i = 0; i < 20; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const graph = (name) => ({
  nodes: [
    { id: 1, name, type: "CONCEPT", description: "Synthetic description" },
  ],
  links: [],
});
const extraction = {
  mock: false,
  extractionToken: "synthetic-ticket",
  entities: [{ name: "Synthetic entity", type: "CONCEPT" }],
  relations: [],
};
const normalGet = async (url) =>
  url === "/api/courses/teaching"
    ? ok([
        { id: 10, title: "Course A" },
        { id: 20, title: "Course B" },
      ])
    : url === "/api/knowledge-graph/data"
      ? ok({ nodes: [], links: [] })
      : ok([]);
let app, host;
const Button = defineComponent({
  props: ["disabled", "loading"],
  emits: ["click"],
  setup(p, { slots, emit }) {
    return () =>
      h(
        "button",
        { disabled: p.disabled || p.loading, onClick: () => emit("click") },
        slots.default?.(),
      );
  },
});
const Select = defineComponent({
  props: ["modelValue", "disabled"],
  emits: ["update:modelValue"],
  setup(p, { slots, emit }) {
    return () =>
      h(
        "select",
        {
          value: p.modelValue,
          disabled: p.disabled,
          onChange: (e) =>
            emit(
              "update:modelValue",
              e.target.value ? Number(e.target.value) : null,
            ),
        },
        [h("option", { value: "" }, "choose"), slots.default?.()],
      );
  },
});
const Option = defineComponent({
  props: ["value", "label"],
  setup: (p) => () => h("option", { value: p.value }, p.label),
});
const Input = defineComponent({
  props: ["modelValue", "type", "disabled"],
  emits: ["update:modelValue"],
  setup(p, { emit }) {
    return () =>
      h(p.type === "textarea" ? "textarea" : "input", {
        value: p.modelValue,
        disabled: p.disabled,
        onInput: (e) => emit("update:modelValue", e.target.value),
      });
  },
});
const Dialog = defineComponent({
  props: ["modelValue"],
  setup(p, { slots }) {
    return () =>
      p.modelValue
        ? h("section", { class: "test-dialog" }, [
            slots.default?.(),
            slots.footer?.(),
          ])
        : null;
  },
});
const Wrapper = defineComponent({
  setup:
    (_, { slots }) =>
    () =>
      h("div", slots.default?.()),
});
async function mount() {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Graph);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {
        en: {
          teach: {
            knowledgeGraphPage: {
              metrics: { courses: "Courses {count}", nodes: "Nodes {count}" },
            },
          },
        },
      },
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  for (const name of ["ElForm", "ElFormItem", "ElTag"])
    app.component(name, Wrapper);
  for (const [name, component] of Object.entries({
    ElButton: Button,
    ElSelect: Select,
    ElOption: Option,
    ElInput: Input,
    ElDialog: Dialog,
  }))
    app.component(name, component);
  app.mount(host);
  await flush();
}
const button = (key) =>
  [...host.querySelectorAll("button")].find(
    (b) => b.textContent.trim() === key,
  );
const click = async (key) => {
  button(key).click();
  await flush();
};
async function choose(value) {
  const select = host.querySelector("[data-testid=knowledge-course-select]");
  select.value = String(value);
  select.dispatchEvent(new window.Event("change", { bubbles: true }));
  await flush();
}
async function preview() {
  await choose(10);
  await click("teach.knowledgeGraphPage.controls.extract");
  const text = host.querySelector("textarea");
  text.value = "Synthetic course text";
  text.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
  await click("teach.knowledgeGraphPage.actions.startExtract");
}
const saveKey = "teach.knowledgeGraphPage.actions.save";
beforeEach(() => {
  vi.clearAllMocks();
  mocks.auth.state = reactive({
    token: "synthetic",
    accountRevision: 0,
    profile: { id: 7, role: "TEACHER" },
  });
  mocks.confirm.mockResolvedValue(true);
  mocks.http.get.mockImplementation(normalGet);
  mocks.http.post.mockImplementation(async (url) =>
    url.endsWith("/extract")
      ? ok(extraction)
      : url.endsWith("/save")
        ? ok({ entityCount: 1, relationCount: 0 })
        : ok({ answer: "Synthetic answer", relatedEntities: [] }),
  );
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Teacher graph preserves scope, unknown values and writes", () => {
  it("uses managed courses and explicit failure instead of a public list or zero", async () => {
    mocks.http.get.mockRejectedValue({ response: { status: 403 } });
    await mount();
    expect(mocks.http.get.mock.calls[0][0]).toBe("/api/courses/teaching");
    expect(host.querySelector(".header-insights").textContent).toContain("—");
    expect(host.querySelector(".controls-card [role=alert]")).not.toBeNull();
    mocks.http.get.mockImplementation(normalGet);
    await click("common.retry");
    expect(
      host.querySelectorAll("[data-testid=knowledge-course-select] option"),
    ).toHaveLength(3);
  });
  it("distinguishes forbidden graph from empty and recovers by GET", async () => {
    await mount();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/data")
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await choose(10);
    expect(host.querySelector(".graph-card [role=alert]")).not.toBeNull();
    expect(host.textContent).not.toContain(
      "teach.knowledgeGraphPage.states.emptyTitle",
    );
    mocks.http.get.mockImplementation(normalGet);
    await click("common.retry");
    expect(host.textContent).toContain(
      "teach.knowledgeGraphPage.states.emptyTitle",
    );
  });
  it("late previous course data cannot replace the current semantic list", async () => {
    const wait = deferred();
    mocks.http.get.mockImplementation((url, config) =>
      url.endsWith("/data")
        ? config.params.courseId === 10
          ? wait.promise
          : Promise.resolve(ok(graph("Current course")))
        : normalGet(url),
    );
    await mount();
    await choose(10);
    await choose(20);
    wait.resolve(ok(graph("Old course")));
    await flush();
    expect(host.querySelector(".graph-list").textContent).toContain(
      "Current course",
    );
    expect(host.textContent).not.toContain("Old course");
  });
  it("account or role changes clear data and invalidate old requests", async () => {
    const wait = deferred();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/data") ? wait.promise : normalGet(url),
    );
    await mount();
    await choose(10);
    mocks.auth.state.profile = { id: 8, role: "STUDENT" };
    await flush();
    wait.resolve(ok(graph("Private old graph")));
    await flush();
    expect(host.textContent).not.toContain("Private old graph");
    expect(
      host.querySelector("[data-testid=knowledge-course-select]").options,
    ).toHaveLength(1);
  });
  it("stop extraction aborts waiting and ignores its late response", async () => {
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await mount();
    await choose(10);
    await click("teach.knowledgeGraphPage.controls.extract");
    const text = host.querySelector("textarea");
    text.value = "Synthetic text";
    text.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
    await click("teach.knowledgeGraphPage.actions.startExtract");
    const signal = mocks.http.post.mock.calls[0][2].signal;
    await click("teach.knowledgeGraphPage.contract.stop");
    expect(signal.aborted).toBe(true);
    wait.resolve(ok(extraction));
    await flush();
    expect(button(saveKey)).toBeUndefined();
    expect(mocks.success).not.toHaveBeenCalled();
  });
  it("loads binding choices only from scoped API routes", async () => {
    await mount();
    await choose(10);
    await click("teach.knowledgeGraphPage.controls.extract");
    expect(mocks.http.get).toHaveBeenCalledWith(
      "/api/sections",
      expect.objectContaining({ params: { courseId: 10, page: 1, size: 100 } }),
    );
    expect(mocks.http.get).toHaveBeenCalledWith(
      "/api/resources",
      expect.objectContaining({ params: { courseId: 10, page: 1, size: 100 } }),
    );
  });
  it.each([true, undefined])(
    "mock or missing provenance %s cannot enter save preview",
    async (mock) => {
      mocks.http.post.mockResolvedValue(ok({ ...extraction, mock }));
      await mount();
      await preview();
      expect(button(saveKey)).toBeUndefined();
      expect(mocks.success).not.toHaveBeenCalled();
    },
  );
  it("empty save acknowledgement locks repeat POST and preserves preview during refresh", async () => {
    await mount();
    await preview();
    mocks.http.post.mockResolvedValue(ok({}));
    mocks.success.mockClear();
    await click(saveKey);
    expect(button(saveKey).disabled).toBe(true);
    expect(host.querySelector(".save-recovery")).not.toBeNull();
    await click("common.refresh");
    await click(saveKey);
    expect(
      mocks.http.post.mock.calls.filter(([url]) => url.endsWith("/save")),
    ).toHaveLength(1);
    expect(mocks.success).not.toHaveBeenCalled();
    expect(host.querySelector(".entities-preview")).not.toBeNull();
  });
  it("an explicit forbidden save preserves input and allows correction", async () => {
    await mount();
    await preview();
    mocks.http.post.mockRejectedValue({ response: { status: 403 } });
    await click(saveKey);
    expect(button(saveKey).disabled).toBe(false);
    expect(host.querySelector(".entities-preview")).not.toBeNull();
    expect(host.querySelector(".save-recovery")).toBeNull();
  });
  it("confirms only actual save counts and refreshes without publishing or generating", async () => {
    await mount();
    await preview();
    await click(saveKey);
    expect(button(saveKey)).toBeUndefined();
    const writes = mocks.http.post.mock.calls.filter(([url]) =>
      url.endsWith("/save"),
    );
    expect(writes).toHaveLength(1);
    expect(writes[0][1]).toMatchObject({
      courseId: 10,
      extractionToken: "synthetic-ticket",
      sectionId: null,
      resourceId: null,
    });
    expect(
      mocks.http.get.mock.calls.filter(([url]) => url.endsWith("/data")),
    ).toHaveLength(2);
  });
  it("partial error preserves results and prevents a blind replay", async () => {
    await mount();
    await preview();
    mocks.http.post.mockResolvedValue(
      ok({
        entityCount: 1,
        relationCount: 0,
        error: "Synthetic partial failure",
      }),
    );
    await click(saveKey);
    expect(button(saveKey).disabled).toBe(true);
    expect(host.querySelector(".entities-preview")).not.toBeNull();
  });
  it("QA is single flight and stop invalidates the late answer", async () => {
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await mount();
    await choose(10);
    const input = host.querySelector(".qa-input-row input");
    input.value = "Synthetic question";
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
    await click("teach.knowledgeGraphPage.qa.ask");
    await click("teach.knowledgeGraphPage.qa.ask");
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    await click("teach.knowledgeGraphPage.contract.stop");
    wait.resolve(ok({ answer: "Late answer" }));
    await flush();
    expect(host.textContent).not.toContain("Late answer");
  });
  it("protects unsaved extraction on route leave and tab close", async () => {
    await mount();
    await preview();
    mocks.confirm.mockResolvedValue(false);
    expect(await mocks.leave()).toBe(false);
    const event = new window.Event("beforeunload", { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
  });
  it("protects raw material before extraction and keeps the old course after cancellation", async () => {
    await mount();
    await choose(10);
    await click("teach.knowledgeGraphPage.controls.extract");
    const text = host.querySelector("textarea");
    text.value = "Unsaved synthetic source";
    text.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
    mocks.confirm.mockResolvedValue(false);
    await choose(20);
    expect(
      mocks.http.get.mock.calls.filter(
        ([url, config]) =>
          url.endsWith("/data") && config.params.courseId === 20,
      ),
    ).toHaveLength(0);
    expect(text.value).toBe("Unsaved synthetic source");
    expect(await mocks.leave()).toBe(false);
    const event = new window.Event("beforeunload", { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
  });
  it("malformed graph references become an explicit failure rather than an unhandled D3 error", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/data")
        ? Promise.resolve(
            ok({
              nodes: [{ id: 1, name: "Synthetic" }],
              links: [{ source: 1, target: 99 }],
            }),
          )
        : normalGet(url),
    );
    await mount();
    await choose(10);
    expect(host.querySelector(".graph-card [role=alert]")).not.toBeNull();
  });
  it("late QA from another account cannot restore private history", async () => {
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await mount();
    await choose(10);
    const input = host.querySelector(".qa-input-row input");
    input.value = "Private old question";
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
    await click("teach.knowledgeGraphPage.qa.ask");
    mocks.auth.state.profile = { id: 8, role: "TEACHER" };
    await flush();
    wait.resolve(ok({ answer: "Private old answer" }));
    await flush();
    expect(host.querySelector(".qa-history").textContent).not.toContain(
      "Private old",
    );
  });
});
