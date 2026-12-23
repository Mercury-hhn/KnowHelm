import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Generator from "./TeachQuestionGenerator.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn() },
  auth: {},
  confirm: vi.fn(),
  push: vi.fn(),
  success: vi.fn(),
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("@/utils/notify", () => ({ confirmAction: mocks.confirm }));
vi.mock("element-plus", () => ({
  ElMessage: { success: mocks.success, error: vi.fn(), warning: vi.fn() },
}));
vi.mock("vue-router", () => ({
  useRouter: () => ({ push: mocks.push }),
  onBeforeRouteLeave: (fn) => (mocks.leave = fn),
}));
vi.mock("@/components/ui/EvidenceCards.vue", () => ({
  default: { render: () => null },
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
  for (let i = 0; i < 16; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
let app, host, savedBody;
const Button = defineComponent({
  props: ["disabled", "loading"],
  emits: ["click"],
  setup(props, { slots, emit }) {
    return () =>
      h(
        "button",
        {
          disabled: props.disabled || props.loading,
          onClick: () => emit("click"),
        },
        slots.default?.(),
      );
  },
});
const Input = defineComponent({
  props: ["modelValue"],
  emits: ["update:modelValue"],
  setup(props, { emit }) {
    return () =>
      h("input", {
        value: props.modelValue,
        onInput: (event) => emit("update:modelValue", event.target.value),
      });
  },
});
const Select = defineComponent({
  props: ["modelValue"],
  emits: ["update:modelValue"],
  setup(props, { slots, emit }) {
    return () =>
      h(
        "select",
        {
          value: props.modelValue,
          onChange: (event) =>
            emit("update:modelValue", Number(event.target.value)),
        },
        [h("option", { value: "" }, "choose"), slots.default?.()],
      );
  },
});
const Option = defineComponent({
  props: ["value", "label"],
  setup(props) {
    return () => h("option", { value: props.value }, props.label);
  },
});
const Wrapper = defineComponent({
  setup(_, { slots }) {
    return () => h("div", slots.default?.());
  },
});
const generation = {
  mock: false,
  requested: 1,
  generated: 1,
  questions: [
    {
      type: "choice",
      stem: "Synthetic question",
      options: ["A", "B"],
      answer: 1,
    },
  ],
};
const normalGet = async (url) => {
  if (url === "/api/sections")
    return ok({ records: [{ id: 77, courseId: 10, title: "Section" }] });
  if (url === "/api/courses/teaching") return ok([{ id: 10, title: "Course" }]);
  if (url === "/api/quizzes/44")
    return ok({
      quiz: { ...savedBody.quiz, id: 44, status: "DRAFT" },
      questions: savedBody.questions.map((q) => ({
        ...q,
        options: JSON.stringify(q.options),
      })),
    });
  return ok([]);
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Generator);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {
        en: {
          teach: {
            questionGenerator: { results: { validated: "Rate: {rate}" } },
          },
        },
      },
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  for (const name of [
    "ElForm",
    "ElFormItem",
    "ElTag",
    "ElCheckboxGroup",
    "ElCheckboxButton",
    "ElRadioGroup",
    "ElRadioButton",
    "ElUpload",
  ])
    app.component(name, Wrapper);
  app.component("ElButton", Button);
  app.component("ElSelect", Select);
  app.component("ElOption", Option);
  app.component("ElInput", Input);
  app.component("ElInputNumber", Input);
  app.component("ElSwitch", Input);
  app.mount(host);
  await flush();
};
const button = (suffix) =>
  [...host.querySelectorAll("button")].find(
    (el) => el.textContent.trim() === suffix,
  );
const click = async (key) => {
  button(key).click();
  await flush();
};
const generate = async () => {
  const select = host.querySelector(".section-select");
  select.value = "77";
  select.dispatchEvent(new window.Event("change", { bubbles: true }));
  await flush();
  await click("teach.questionGenerator.actions.generate");
};
const saveKey = "teach.questionGenerator.draft.save";
beforeEach(() => {
  vi.clearAllMocks();
  savedBody = null;
  mocks.auth.state = reactive({
    token: "synthetic",
    accountRevision: 0,
    profile: { id: 7, role: "TEACHER" },
  });
  mocks.confirm.mockResolvedValue(true);
  mocks.http.get.mockImplementation(normalGet);
  mocks.http.post.mockImplementation(async (url, body) => {
    if (url.endsWith("/generate")) return ok(generation);
    if (url === "/api/quizzes/drafts") {
      savedBody = body;
      return ok({ id: 44, status: "DRAFT" });
    }
    return ok({ valid: true });
  });
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Generated drafts preserve account and write identity", () => {
  it("saves an unpublished draft only after matching authorized readback", async () => {
    await mount();
    await generate();
    await click(saveKey);
    expect(savedBody.quiz).toEqual({
      courseId: 10,
      sectionId: 77,
      title: "Section",
      durationMinutes: 30,
    });
    expect(mocks.http.get).toHaveBeenCalledWith("/api/quizzes/44", {
      silentHttpError: true,
    });
    expect(host.querySelector(".draft-handoff__saved")).not.toBeNull();
    expect(
      mocks.http.post.mock.calls.some(([url]) => url.endsWith("/publish")),
    ).toBe(false);
  });
  it("shows scope rejection with a retry instead of a fabricated zero", async () => {
    mocks.http.get.mockRejectedValue({ response: { status: 403 } });
    await mount();
    expect(host.querySelector(".metric-card strong").textContent).toBe("—");
    expect(host.querySelector(".scope-error")).not.toBeNull();
    mocks.http.get.mockImplementation(normalGet);
    await click("common.retry");
    expect(host.querySelector(".scope-error")).toBeNull();
  });
  it("stops waiting and ignores a late generation response", async () => {
    await mount();
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await generate();
    const signal = mocks.http.post.mock.calls[0][2].signal;
    await click("teach.questionGenerator.contract.stop");
    expect(signal.aborted).toBe(true);
    wait.resolve(ok(generation));
    await flush();
    expect(host.querySelectorAll(".question-item")).toHaveLength(0);
  });
  it("invalidates pending generation and account-scoped selections after role change", async () => {
    await mount();
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await generate();
    mocks.auth.state.profile = { id: 8, role: "STUDENT" };
    await flush();
    wait.resolve(ok(generation));
    await flush();
    expect(host.querySelectorAll(".question-item")).toHaveLength(0);
    expect(host.querySelector(".section-select").options).toHaveLength(1);
  });
  it("does not run a replacement after its confirmation belongs to an old account", async () => {
    await mount();
    await generate();
    const wait = deferred();
    mocks.confirm.mockReturnValue(wait.promise);
    await click("teach.questionGenerator.actions.generate");
    const before = mocks.http.post.mock.calls.length;
    mocks.auth.state.profile = { id: 8, role: "TEACHER" };
    await flush();
    wait.resolve(true);
    await flush();
    expect(mocks.http.post).toHaveBeenCalledTimes(before);
  });
  it("unknown creation does not identify a same-title server draft or repeat POST", async () => {
    await mount();
    await generate();
    mocks.http.post.mockRejectedValue({
      response: { status: 502, data: { code: 403 } },
    });
    await click(saveKey);
    expect(button(saveKey).disabled).toBe(true);
    expect(host.querySelector(".draft-handoff__saved")).toBeNull();
    expect(mocks.http.get).toHaveBeenCalledWith("/api/quizzes/course/10", {
      silentHttpError: true,
    });
    await click(saveKey);
    expect(mocks.http.post).toHaveBeenCalledTimes(2);
    mocks.confirm.mockResolvedValue(false);
    await click("teach.questionGenerator.contract.checkedDiscard");
    expect(host.querySelectorAll(".question-item")).toHaveLength(1);
  });
  it("explicit rejection preserves questions and permits a corrected save", async () => {
    await mount();
    await generate();
    mocks.http.post.mockRejectedValue({ response: { status: 400 } });
    await click(saveKey);
    expect(host.querySelectorAll(".question-item")).toHaveLength(1);
    expect(button(saveKey).disabled).toBe(false);
  });
  it("mismatched readback never confirms creation and locks repeat saves", async () => {
    await mount();
    await generate();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/quizzes/44"
        ? Promise.resolve(
            ok({ quiz: { id: 44, status: "PUBLISHED" }, questions: [] }),
          )
        : normalGet(url),
    );
    await click(saveKey);
    expect(host.querySelector(".draft-handoff__saved")).toBeNull();
    expect(button(saveKey).disabled).toBe(true);
  });
  it("does not accept a draft readback linked to another source section", async () => {
    await mount();
    await generate();
    mocks.http.get.mockImplementation(async (url) => {
      const response = await normalGet(url);
      if (url === "/api/quizzes/44") response.data.data.quiz.sectionId = 999;
      return response;
    });
    await click(saveKey);
    expect(host.querySelector(".draft-handoff__saved")).toBeNull();
    expect(button(saveKey).disabled).toBe(true);
  });
  it("known-ID transient read failure can recover by GET without creating again", async () => {
    await mount();
    await generate();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/quizzes/44"
        ? Promise.reject({ response: { status: 503 } })
        : normalGet(url),
    );
    await click(saveKey);
    expect(button(saveKey).disabled).toBe(true);
    mocks.http.get.mockImplementation(normalGet);
    await click("common.refresh");
    expect(host.querySelector(".draft-handoff__saved")).not.toBeNull();
    expect(
      mocks.http.post.mock.calls.filter(
        ([url]) => url === "/api/quizzes/drafts",
      ),
    ).toHaveLength(1);
  });
  it("late draft acknowledgement cannot write into another account", async () => {
    await mount();
    await generate();
    const wait = deferred();
    mocks.http.post.mockReturnValue(wait.promise);
    await click(saveKey);
    mocks.auth.state.profile = { id: 8, role: "TEACHER" };
    await flush();
    wait.resolve(ok({ id: 44, status: "DRAFT" }));
    await flush();
    expect(host.querySelector(".draft-handoff__saved")).toBeNull();
    expect(
      mocks.http.get.mock.calls.some(([url]) => url === "/api/quizzes/44"),
    ).toBe(false);
  });
  it("mock or missing provenance cannot enable draft saving", async () => {
    mocks.http.post.mockResolvedValue(ok({ ...generation, mock: true }));
    await mount();
    await generate();
    expect(button(saveKey).disabled).toBe(true);
  });
  it("malformed generation is a visible failure and does not report success", async () => {
    mocks.http.post.mockResolvedValue(ok({}));
    await mount();
    await generate();
    expect(host.textContent).toContain(
      "teach.questionGenerator.messages.generateFailed",
    );
    expect(mocks.success).not.toHaveBeenCalled();
  });
  it("unknown pass rate is not fabricated as zero", async () => {
    mocks.http.post.mockResolvedValue(
      ok({ ...generation, validated: true, passRate: null }),
    );
    await mount();
    await generate();
    expect(host.querySelector(".results-stats").textContent).toContain(
      "Rate: —",
    );
  });
  it("guards unsaved questions on navigation and tab close", async () => {
    await mount();
    await generate();
    mocks.confirm.mockResolvedValue(false);
    expect(await mocks.leave()).toBe(false);
    const event = new window.Event("beforeunload", { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
  });
});
