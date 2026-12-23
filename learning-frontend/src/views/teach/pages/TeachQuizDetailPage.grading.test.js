/* eslint-disable vue/one-component-per-file -- Table/column and dialog render harnesses exercise the real page. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  createApp,
  computed,
  defineComponent,
  h,
  inject,
  nextTick,
  provide,
  reactive,
} from "vue";
import { createI18n } from "vue-i18n";
import en from "../../../locales/en-US.json";
import Page from "./TeachQuizDetailPage.vue";

const authState = reactive({
  accountRevision: 0,
  isAuthenticated: true,
  profile: { id: 1, role: "TEACHER" },
});
vi.mock("@/store/auth", () => ({ useAuthStore: () => authState }));

const get = vi.fn();
const put = vi.fn();
const post = vi.fn();
const confirm = vi.fn();
const prompt = vi.fn();
const success = vi.fn();
const error = vi.fn();
const route = reactive({ params: { id: "10" } });
vi.mock("vue-router", () => ({
  useRoute: () => route,
  useRouter: () => ({ back: vi.fn() }),
}));
vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => get(...args),
    put: (...args) => put(...args),
    post: (...args) => post(...args),
  },
}));
vi.mock("@/utils/notify", () => ({
  default: {
    success: (...args) => success(...args),
    error: (...args) => error(...args),
  },
  confirmAction: (...args) => confirm(...args),
}));
vi.mock("element-plus", () => ({
  ElMessageBox: { prompt: (...args) => prompt(...args) },
}));

const rows = [
  {
    attemptId: 20,
    userId: 3,
    status: "PENDING_REVIEW",
    score: 4,
    answers: JSON.stringify({ 1: "A", 2: "My reasoning about trees" }),
  },
];
const questions = [
  {
    id: 1,
    type: "SINGLE",
    content: "Choose a tree",
    score: 4,
    answer: JSON.stringify("A"),
  },
  { id: 2, type: "SHORT", content: "Explain trees", score: 6 },
];
const flush = async () => {
  await new Promise((resolve) => setTimeout(resolve, 0));
  await nextTick();
};
const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const Table = defineComponent({
  props: { data: { type: Array, default: () => [] } },
  setup(props, { slots }) {
    provide(
      "quiz-rows",
      computed(() => props.data),
    );
    return () => h("div", slots.default?.());
  },
});
const Column = defineComponent({
  setup(_, { slots }) {
    const rows = inject("quiz-rows");
    return () =>
      h(
        "div",
        rows.value.map((row) => slots.default?.({ row })),
      );
  },
});
const Dialog = defineComponent({
  props: {
    modelValue: { type: Boolean, default: false },
    title: { type: String, default: "" },
  },
  emits: ["update:modelValue", "closed"],
  setup(props, { slots }) {
    return () =>
      props.modelValue
        ? h("div", { class: "stub-dialog", role: "dialog" }, [
            slots.default?.(),
            slots.footer?.(),
          ])
        : null;
  },
});
let mounted;
const mount = async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(Page);
  app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
  app.component("ElTable", Table);
  app.component("ElTableColumn", Column);
  app.component("ElDialog", Dialog);
  app.mount(host);
  mounted = app;
  await flush();
  return host;
};
const gradeButton = (host) =>
  [...host.querySelectorAll(".results-section button")].find(
    (button) =>
      button.textContent.trim() === en.teachQuizDetailPage.results.grade,
  );
const dialogSubmitButton = (host) =>
  [...host.querySelectorAll(".stub-dialog .grade-dialog-footer button")].find(
    (button) =>
      button.textContent.trim() === en.teachQuizDetailPage.results.grade,
  );
const dialogCancelButton = (host) =>
  [...host.querySelectorAll(".stub-dialog .grade-dialog-footer button")].find(
    (button) => button.textContent.trim() === en.common.cancel,
  );

describe("Teacher quiz grading workflow", () => {
  it("reloads the selected quiz without accepting an older route response", async () => {
    const host = await mount();
    const stale = deferred();
    get.mockImplementation((url) => {
      if (url === "/api/quizzes/11") return stale.promise;
      return Promise.resolve({
        data: {
          data: url.endsWith("/results")
            ? []
            : {
                quiz: { id: 12, title: "Current quiz", status: "PUBLISHED" },
                questions: [],
              },
        },
      });
    });
    route.params.id = "11";
    route.params.id = "12";
    await flush();
    stale.resolve({
      data: {
        data: {
          quiz: { id: 11, title: "Stale quiz", status: "PUBLISHED" },
          questions,
        },
      },
    });
    await flush();
    expect(host.textContent).toContain("Current quiz");
    expect(host.textContent).not.toContain("Stale quiz");
    expect(get).not.toHaveBeenCalledWith("/api/quizzes/11/results");
  });

  beforeEach(() => {
    vi.resetAllMocks();
    Object.assign(authState, {
      accountRevision: 0,
      isAuthenticated: true,
      profile: { id: 1, role: "TEACHER" },
    });
    route.params.id = "10";
    get.mockImplementation(async (url) => ({
      data: {
        data: url.endsWith("/results")
          ? rows
          : {
              quiz: { id: 10, title: "Trees", status: "PUBLISHED" },
              questions,
            },
      },
    }));
    put.mockResolvedValue({
      data: { data: { ...rows[0], status: "SUBMITTED", score: 9 } },
    });
  });
  afterEach(() => {
    mounted?.unmount();
    mounted = null;
    document.body.innerHTML = "";
  });

  it("shows the student's actual answers in a structured form and submits consistent final and per-question scores", async () => {
    const host = await mount();
    gradeButton(host).click();
    await flush();
    const dialog = host.querySelector(".stub-dialog");
    expect(dialog).not.toBeNull();
    expect(dialog.textContent).toContain("My reasoning about trees");
    expect(dialog.textContent).toContain("ID: 2");
    expect(dialog.textContent).toContain("Explain trees");

    const scoreInput = dialog.querySelector('input[data-question-id="2"]');
    expect(scoreInput).not.toBeNull();

    // Out-of-bounds score disables submit and displays validation error
    scoreInput.value = "7";
    scoreInput.dispatchEvent(new Event("input"));
    await flush();
    expect(dialogSubmitButton(host).disabled).toBe(true);
    expect(dialog.querySelector(".grade-error-tip")).not.toBeNull();

    // Valid short-question score auto-sums with objective score (4 + 5 = 9)
    scoreInput.value = "5";
    scoreInput.dispatchEvent(new Event("input"));
    await flush();
    expect(dialogSubmitButton(host).disabled).toBe(false);
    expect(dialog.textContent).toContain("9 / 10");

    const feedbackInput = dialog.querySelector(".quiz-review-feedback");
    feedbackInput.value = "Clear explanation";
    feedbackInput.dispatchEvent(new Event("input"));
    await flush();

    dialogSubmitButton(host).click();
    await flush();

    expect(put).toHaveBeenCalledWith(
      "/api/quizzes/attempts/20/grade",
      {
        score: 9,
        questionScores: { 2: 5 },
        feedback: "Clear explanation",
      },
      { silentHttpError: true },
    );
    expect(success).toHaveBeenCalledTimes(1);
    expect(
      get.mock.calls.filter(([url]) => url.endsWith("/results")),
    ).toHaveLength(2);
  });

  it("does not submit when the structured grading dialog is dismissed by cancel", async () => {
    const host = await mount();
    gradeButton(host).click();
    await flush();
    expect(host.querySelector(".stub-dialog")).not.toBeNull();
    dialogCancelButton(host).click();
    await flush();
    expect(host.querySelector(".stub-dialog")).toBeNull();
    expect(put).not.toHaveBeenCalled();
    expect(error).not.toHaveBeenCalled();
    expect(gradeButton(host).disabled).toBe(false);
  });

  it("loads and allows grading results even when quiz status is CLOSED", async () => {
    get.mockImplementation(async (url) => ({
      data: {
        data: url.endsWith("/results")
          ? rows
          : {
              quiz: { id: 10, title: "Closed Quiz", status: "CLOSED" },
              questions,
            },
      },
    }));
    const host = await mount();
    expect(gradeButton(host)).toBeDefined();
    expect(
      get.mock.calls.filter(([url]) => url.endsWith("/results")),
    ).toHaveLength(1);
  });

  it("blocks duplicate grading dialog opens and resets when route changes", async () => {
    const host = await mount();
    gradeButton(host).click();
    await flush();
    expect(gradeButton(host).disabled).toBe(true);
    route.params.id = "11";
    route.params.id = "10";
    await flush();
    expect(host.querySelector(".stub-dialog")).toBeNull();
    expect(put).not.toHaveBeenCalled();
  });

  it("refreshes server status after an uncertain write and does not claim success", async () => {
    put.mockRejectedValueOnce(new Error("Connection lost after request"));
    const host = await mount();
    get.mockResolvedValueOnce({
      data: { data: [{ ...rows[0], status: "SUBMITTED", score: 9 }] },
    });
    gradeButton(host).click();
    await flush();
    const scoreInput = host.querySelector('input[data-question-id="2"]');
    scoreInput.value = "5";
    scoreInput.dispatchEvent(new Event("input"));
    await flush();
    dialogSubmitButton(host).click();
    await flush();
    expect(error).toHaveBeenCalledTimes(1);
    expect(success).not.toHaveBeenCalled();
    expect(gradeButton(host)).toBeUndefined();
  });

  it.each(["resolve", "reject"])(
    "does not refresh or toast when a pending save %s after unmount",
    async (outcome) => {
      const save = deferred();
      put.mockReturnValueOnce(save.promise);
      const host = await mount();
      gradeButton(host).click();
      await flush();
      const scoreInput = host.querySelector('input[data-question-id="2"]');
      scoreInput.value = "5";
      scoreInput.dispatchEvent(new Event("input"));
      await flush();
      dialogSubmitButton(host).click();
      await flush();
      expect(put).toHaveBeenCalledTimes(1);
      mounted.unmount();
      mounted = null;
      get.mockClear();
      if (outcome === "resolve")
        save.resolve({ data: { data: { status: "SUBMITTED" } } });
      else save.reject(new Error("late HTTP failure"));
      await flush();
      expect(get).not.toHaveBeenCalled();
      expect(success).not.toHaveBeenCalled();
      expect(error).not.toHaveBeenCalled();
    },
  );

  const buttonNamed = (host, text) =>
    [...host.querySelectorAll("button")].find(
      (button) => button.textContent.trim() === text,
    );
  const draft = () =>
    get.mockImplementation(async (url) => ({
      data: {
        data: url.endsWith("/results")
          ? []
          : {
              quiz: {
                id: Number(route.params.id),
                title: "Draft",
                status: "DRAFT",
              },
              questions,
            },
      },
    }));

  it("blocks repeat publication confirmations and rejects an old route confirmation", async () => {
    draft();
    const pending = deferred();
    confirm.mockReturnValueOnce(pending.promise);
    const host = await mount();
    const publish = buttonNamed(host, en.teachQuizDetailPage.actions.publish);
    publish.click();
    publish.click();
    await flush();
    expect(publish.disabled).toBe(true);
    expect(confirm).toHaveBeenCalledTimes(1);
    route.params.id = "11";
    route.params.id = "10";
    pending.resolve(true);
    await flush();
    expect(post).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
    expect(
      buttonNamed(host, en.teachQuizDetailPage.actions.publish).disabled,
    ).toBe(false);
  });

  it.each(["resolve", "reject"])(
    "isolates a late publication %s after navigation",
    async (outcome) => {
      draft();
      confirm.mockResolvedValueOnce(true);
      const pending = deferred();
      post.mockReturnValueOnce(pending.promise);
      const host = await mount();
      buttonNamed(host, en.teachQuizDetailPage.actions.publish).click();
      await flush();
      expect(post).toHaveBeenCalledWith("/api/quizzes/10/publish", undefined, {
        silentHttpError: true,
      });
      route.params.id = "11";
      await flush();
      get.mockClear();
      if (outcome === "resolve") pending.resolve({ data: {} });
      else pending.reject(new Error("late failure"));
      await flush();
      expect(get).not.toHaveBeenCalled();
      expect(success).not.toHaveBeenCalled();
      expect(error).not.toHaveBeenCalled();
      expect(
        buttonNamed(host, en.teachQuizDetailPage.actions.publish),
      ).toBeDefined();
    },
  );

  it("reloads authoritative status after an uncertain publication instead of inviting a second publish", async () => {
    draft();
    confirm.mockResolvedValueOnce(true);
    post.mockRejectedValueOnce(new Error("response lost"));
    const host = await mount();
    get.mockImplementation(async (url) => ({
      data: {
        data: url.endsWith("/results")
          ? []
          : {
              quiz: {
                id: 10,
                title: "Published on server",
                status: "PUBLISHED",
              },
              questions,
            },
      },
    }));
    buttonNamed(host, en.teachQuizDetailPage.actions.publish).click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    expect(error).toHaveBeenCalledTimes(1);
    expect(success).not.toHaveBeenCalled();
    expect(host.textContent).toContain("Published on server");
    expect(
      buttonNamed(host, en.teachQuizDetailPage.actions.publish),
    ).toBeUndefined();
  });

  it("renders read errors separately from empty data and supports explicit retry", async () => {
    get.mockRejectedValueOnce(new Error("unavailable"));
    const host = await mount();
    expect(host.querySelector('[role="alert"]').textContent).toContain(
      en.teachQuizDetailPage.messages.loadFailed,
    );
    expect(host.textContent).not.toContain(
      en.teachQuizDetailPage.questions.empty,
    );
    get.mockImplementation(async (url) => {
      if (url.endsWith("/results")) throw new Error("results unavailable");
      return {
        data: {
          data: {
            quiz: { id: 10, title: "Trees", status: "PUBLISHED" },
            questions,
          },
        },
      };
    });
    buttonNamed(host, en.teachQuizDetailPage.actions.retry).click();
    await flush();
    expect(host.textContent).toContain(
      en.teachQuizDetailPage.messages.resultsFailed,
    );
    expect(host.textContent).not.toContain(
      en.teachQuizDetailPage.results.empty,
    );
    expect(gradeButton(host)).toBeUndefined();
    get.mockResolvedValueOnce({ data: { data: rows } });
    buttonNamed(host, en.teachQuizDetailPage.actions.refresh).click();
    await flush();
    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(gradeButton(host)).toBeDefined();
  });
  it("invalidates a grading confirmation when the account changes", async () => {
    const pending = deferred();
    prompt.mockReturnValueOnce(pending.promise);
    const host = await mount();
    gradeButton(host).click();
    await flush();
    authState.isAuthenticated = false;
    await flush();
    expect(host.textContent).not.toContain("Trees");
    expect(host.textContent).not.toContain("My reasoning about trees");
    pending.resolve({ value: "9" });
    await flush();
    expect(put).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
  });
});
