/* eslint-disable vue/one-component-per-file, vue/require-prop-types -- ElementPlus shell stubs keep this test focused on page state. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import en from "../../../locales/en-US.json";
import Page from "./TeachQuizPage.vue";

const authState = reactive({
  accountRevision: 0,
  isAuthenticated: true,
  profile: { id: 1, role: "TEACHER" },
});
vi.mock("@/store/auth", () => ({ useAuthStore: () => authState }));

const get = vi.fn();
const post = vi.fn();
const success = vi.fn();
const error = vi.fn();
const warning = vi.fn();
const confirm = vi.fn();
const confirmDraft = vi.fn();

vi.mock("vue-router", () => ({ onBeforeRouteLeave: vi.fn() }));

vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => get(...args),
    post: (...args) => post(...args),
  },
}));

vi.mock("@/utils/notify", () => ({
  confirmAction: (...args) => confirmDraft(...args),
  default: {
    success: (...args) => success(...args),
    error: (...args) => error(...args),
    warning: (...args) => warning(...args),
  },
}));

vi.mock("element-plus", () => ({
  ElMessageBox: {
    confirm: (...args) => confirm(...args),
  },
}));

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

const ok = (data) => ({ data: { data } });

let mounted;

const installElementShells = (app) => {
  app.component("ElSelect", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue", "change"],
    template:
      '<select :value="modelValue" :disabled="disabled" @change="$emit(\'update:modelValue\', $event.target.value); $emit(\'change\', $event.target.value)"><slot /></select>',
  });
  app.component("ElOption", {
    props: ["label", "value"],
    template: '<option :value="value">{{ label }}</option>',
  });
  app.component("ElDialog", {
    props: ["modelValue", "title"],
    template:
      '<section v-if="modelValue" role="dialog"><h2>{{ title }}</h2><slot /><slot name="footer" /></section>',
  });
  app.component("ElForm", { template: "<form><slot /></form>" });
  app.component("ElFormItem", { template: "<label><slot /></label>" });
  app.component("ElInput", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template:
      '<textarea :value="modelValue" :disabled="disabled" @input="$emit(\'update:modelValue\', $event.target.value)" />',
  });
  app.component("ElInputNumber", {
    props: ["modelValue", "disabled", "size", "min", "max"],
    emits: ["update:modelValue"],
    template:
      '<input type="number" :value="modelValue" :disabled="disabled" @input="$emit(\'update:modelValue\', Number($event.target.value))" />',
  });
  app.component("ElSwitch", {
    props: ["modelValue"],
    emits: ["update:modelValue"],
    template:
      '<input type="checkbox" :checked="modelValue" @change="$emit(\'update:modelValue\', $event.target.checked)" />',
  });
  app.component("ElCheckboxGroup", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template: '<div :data-disabled="disabled"><slot /></div>',
  });
  app.component("ElCheckboxButton", {
    props: ["value"],
    template: '<button type="button">{{ value }}</button>',
  });
  app.component("ElButton", {
    props: ["disabled", "loading"],
    emits: ["click"],
    template:
      '<button type="button" :disabled="disabled || loading" @click="$emit(\'click\', $event)"><slot /></button>',
  });
  app.component("ElTable", {
    props: ["data"],
    template: "<table><slot /></table>",
  });
  app.component("ElTableColumn", { template: "<tbody><slot /></tbody>" });
};

const mountPage = async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(Page);
  installElementShells(app);
  app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
  app.mount(host);
  mounted = app;
  await flush();
  return host;
};

const buttonNamed = (host, text, index = 0) =>
  [...host.querySelectorAll("button")].filter(
    (button) => button.textContent.trim() === text,
  )[index];

const chooseCourse = async (host, id) => {
  const select = host.querySelector(".filter-select");
  select.value = String(id);
  select.dispatchEvent(new window.Event("change", { bubbles: true }));
  await flush();
};

const fillFirstTextarea = async (host, value) => {
  const input = host.querySelector("textarea");
  input.value = value;
  input.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
};

const textareaValues = (host) =>
  [...host.querySelectorAll("textarea")].map((input) => input.value);

describe("TeachQuizPage list lifecycle", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    confirmDraft.mockResolvedValue(true);
    Object.assign(authState, {
      accountRevision: 0,
      isAuthenticated: true,
      profile: { id: 1, role: "TEACHER" },
    });
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(
          ok([
            { id: 1, title: "Course 1" },
            { id: 2, title: "Course 2" },
          ]),
        );
      if (url === "/api/quizzes/course/1")
        return Promise.resolve(
          ok([
            {
              id: 10,
              title: "Stale detail quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
            {
              id: 11,
              title: "Current detail quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      if (url === "/api/quizzes/course/2")
        return Promise.resolve(
          ok([
            {
              id: 20,
              title: "Other course quiz",
              status: "DRAFT",
              questionCount: 0,
              durationMinutes: 30,
            },
          ]),
        );
      return Promise.resolve(ok({ questions: [] }));
    });
    post.mockResolvedValue(ok({}));
  });

  afterEach(() => {
    mounted?.unmount();
    mounted = null;
    document.body.innerHTML = "";
  });

  it("shows a retryable list error instead of the empty state and recovers on retry", async () => {
    let courseReads = 0;
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(ok([{ id: 1, title: "Course 1" }]));
      if (url === "/api/quizzes/course/1") {
        courseReads += 1;
        if (courseReads === 1)
          return Promise.reject({
            response: { data: { msg: "quiz list down" } },
          });
        return Promise.resolve(
          ok([
            {
              id: 10,
              title: "Recovered quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      }
      return Promise.resolve(ok({ questions: [] }));
    });
    const host = await mountPage();
    await chooseCourse(host, 1);

    expect(host.querySelector('[role="alert"]').textContent).toContain(
      "quiz list down",
    );
    expect(host.textContent).not.toContain(en.teachQuizPage.empty.noQuizTitle);
    expect(error).not.toHaveBeenCalled();
    buttonNamed(host, en.teachQuizPage.actions.retry).click();
    await flush();

    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(host.textContent).toContain("Recovered quiz");
    expect(courseReads).toBe(2);
  });

  it("ignores a late list error from a previous course selection", async () => {
    const staleList = deferred();
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(
          ok([
            { id: 1, title: "Course 1" },
            { id: 2, title: "Course 2" },
          ]),
        );
      if (url === "/api/quizzes/course/1") return staleList.promise;
      if (url === "/api/quizzes/course/2")
        return Promise.resolve(
          ok([
            {
              id: 20,
              title: "Current course quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      return Promise.resolve(ok({ questions: [] }));
    });
    const host = await mountPage();
    await chooseCourse(host, 1);
    await chooseCourse(host, 2);
    staleList.reject({
      response: { data: { msg: "old course failed late" } },
    });
    await flush();

    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(host.textContent).toContain("Current course quiz");
    expect(host.textContent).not.toContain("old course failed late");
  });

  it("ignores a late previous detail response and saves only the current quiz snapshot", async () => {
    const staleDetail = deferred();
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(ok([{ id: 1, title: "Course 1" }]));
      if (url === "/api/quizzes/course/1")
        return Promise.resolve(
          ok([
            {
              id: 10,
              title: "Stale detail quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
            {
              id: 11,
              title: "Current detail quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      if (url === "/api/quizzes/10") return staleDetail.promise;
      if (url === "/api/quizzes/11")
        return Promise.resolve(
          ok({
            questions: [
              {
                id: 101,
                type: "SINGLE",
                content: "Current question",
                options: JSON.stringify(["A", "B"]),
                answer: JSON.stringify("A"),
                score: 10,
              },
            ],
          }),
        );
      return Promise.resolve(ok({ questions: [] }));
    });
    const host = await mountPage();
    await chooseCourse(host, 1);

    buttonNamed(host, en.teachQuizPage.actions.manageQuestions, 0).click();
    await flush();
    buttonNamed(host, en.teachQuizPage.actions.manageQuestions, 1).click();
    await flush();
    staleDetail.resolve(
      ok({
        questions: [
          {
            id: 100,
            type: "SINGLE",
            content: "Late stale question",
            options: JSON.stringify(["X", "Y"]),
            answer: JSON.stringify("X"),
            score: 10,
          },
        ],
      }),
    );
    await flush();

    expect(textareaValues(host)).toContain("Current question");
    expect(textareaValues(host)).not.toContain("Late stale question");
    buttonNamed(host, en.teachQuizPage.actions.saveQuestions).click();
    await flush();

    expect(post).toHaveBeenCalledWith(
      "/api/quizzes/11/questions",
      [
        {
          type: "SINGLE",
          content: "Current question",
          options: ["A", "B"],
          answer: JSON.stringify("A"),
          score: 10,
        },
      ],
      { silentHttpError: true },
    );
    expect(success).toHaveBeenCalledWith(
      en.teachQuizPage.messages.questionsSaved,
    );
  });

  it("keeps a failed detail read out of the editor and blocks empty saves", async () => {
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(ok([{ id: 1, title: "Course 1" }]));
      if (url === "/api/quizzes/course/1")
        return Promise.resolve(
          ok([
            {
              id: 10,
              title: "Broken quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      if (url === "/api/quizzes/10")
        return Promise.reject({ response: { data: { msg: "detail down" } } });
      return Promise.resolve(ok({ questions: [] }));
    });
    const host = await mountPage();
    await chooseCourse(host, 1);

    buttonNamed(host, en.teachQuizPage.actions.manageQuestions).click();
    await flush();

    expect(host.querySelector('[role="alert"]').textContent).toContain(
      "detail down",
    );
    expect(host.textContent).not.toContain(
      en.teachQuizPage.actions.addQuestion,
    );
    const save = buttonNamed(host, en.teachQuizPage.actions.saveQuestions);
    expect(save.disabled).toBe(true);
    save.click();
    await flush();
    expect(post).not.toHaveBeenCalled();
  });

  it("does not toast or refresh the old course when a pending save resolves after course switch", async () => {
    const save = deferred();
    post.mockReturnValueOnce(save.promise);
    const host = await mountPage();
    await chooseCourse(host, 1);
    buttonNamed(host, en.teachQuizPage.actions.manageQuestions, 1).click();
    await flush();

    buttonNamed(host, en.teachQuizPage.actions.saveQuestions).click();
    await chooseCourse(host, 2);
    get.mockClear();
    save.resolve(ok({}));
    await flush();

    expect(post.mock.calls[0][0]).toBe("/api/quizzes/11/questions");
    expect(success).not.toHaveBeenCalled();
    expect(
      get.mock.calls.some(([url]) => url === "/api/quizzes/course/1"),
    ).toBe(false);
    expect(host.textContent).toContain("Other course quiz");
  });

  it("does not publish from an old confirmation after switching A to B and back to A", async () => {
    const oldConfirm = deferred();
    confirm.mockReturnValueOnce(oldConfirm.promise);
    const host = await mountPage();
    await chooseCourse(host, 1);

    buttonNamed(host, en.teachQuizPage.actions.publish, 0).click();
    await flush();
    await chooseCourse(host, 2);
    await chooseCourse(host, 1);
    oldConfirm.resolve(true);
    await flush();

    expect(confirm).toHaveBeenCalledTimes(1);
    expect(post).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
    expect(error).not.toHaveBeenCalled();
  });

  it("blocks duplicate publish confirmations while the first confirmation is open", async () => {
    const pendingConfirm = deferred();
    confirm.mockReturnValueOnce(pendingConfirm.promise);
    const host = await mountPage();
    await chooseCourse(host, 1);

    const publish = buttonNamed(host, en.teachQuizPage.actions.publish, 0);
    publish.click();
    publish.click();
    await flush();

    expect(confirm).toHaveBeenCalledTimes(1);
    expect(
      buttonNamed(host, en.teachQuizPage.actions.publish, 0).disabled,
    ).toBe(true);
    pendingConfirm.reject(new Error("cancel"));
    await flush();
    expect(post).not.toHaveBeenCalled();
    expect(error).not.toHaveBeenCalled();
  });

  it("does not show a publish failure after its recovery refresh returns on another course", async () => {
    const recoveryRefresh = deferred();
    let courseOneReads = 0;
    get.mockImplementation((url) => {
      if (url === "/api/courses/teaching")
        return Promise.resolve(
          ok([
            { id: 1, title: "Course 1" },
            { id: 2, title: "Course 2" },
          ]),
        );
      if (url === "/api/quizzes/course/1") {
        courseOneReads += 1;
        if (courseOneReads === 2) return recoveryRefresh.promise;
        return Promise.resolve(
          ok([
            {
              id: 10,
              title: "Publish failure quiz",
              status: "DRAFT",
              questionCount: 1,
              durationMinutes: 30,
            },
          ]),
        );
      }
      if (url === "/api/quizzes/course/2")
        return Promise.resolve(
          ok([
            {
              id: 20,
              title: "Other course quiz",
              status: "DRAFT",
              questionCount: 0,
              durationMinutes: 30,
            },
          ]),
        );
      return Promise.resolve(ok({ questions: [] }));
    });
    confirm.mockResolvedValueOnce(true);
    post.mockRejectedValueOnce({
      response: { data: { msg: "publish down" } },
    });
    const host = await mountPage();
    await chooseCourse(host, 1);

    buttonNamed(host, en.teachQuizPage.actions.publish, 0).click();
    await flush();
    expect(courseOneReads).toBe(2);
    await chooseCourse(host, 2);
    recoveryRefresh.resolve(ok([]));
    await flush();

    expect(post.mock.calls[0][0]).toBe("/api/quizzes/10/publish");
    expect(host.textContent).toContain("Other course quiz");
    expect(error).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
  });

  it("does not toast when create fails after unmount", async () => {
    const create = deferred();
    post.mockReturnValueOnce(create.promise);
    const host = await mountPage();
    await chooseCourse(host, 1);

    buttonNamed(host, en.teachQuizPage.actions.create, 0).click();
    await flush();
    await fillFirstTextarea(host, "Unmounted quiz");
    buttonNamed(host, en.teachQuizPage.actions.createSubmit).click();
    await flush();
    mounted.unmount();
    mounted = null;
    create.reject({ response: { data: { msg: "create down" } } });
    await flush();

    expect(post).toHaveBeenCalledWith(
      "/api/quizzes",
      {
        title: "Unmounted quiz",
        description: "",
        durationMinutes: 30,
        shuffleQuestions: false,
        courseId: "1",
      },
      { silentHttpError: true },
    );
    expect(error).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
  });
  it("clears account A drafts and ignores its delayed course list after switching accounts", async () => {
    const pending = deferred();
    get.mockImplementationOnce(() => pending.promise);
    const host = await mountPage();
    get.mockResolvedValueOnce(ok([{ id: 2, title: "Account B course" }]));
    authState.profile = { id: 2, role: "TEACHER" };
    await flush();
    pending.resolve(ok([{ id: 1, title: "Account A private course" }]));
    await flush();
    expect(host.textContent).toContain("Account B course");
    expect(host.textContent).not.toContain("Account A private course");
    authState.isAuthenticated = false;
    await flush();
    expect(host.textContent).not.toContain("Account B course");
  });
  it("does not repeat an unknown create or recognize a same-title read as its result", async () => {
    const host = await mountPage();
    await chooseCourse(host, 1);
    buttonNamed(host, en.teachQuizPage.actions.create, 0).click();
    await flush();
    await fillFirstTextarea(host, "Unconfirmed quiz");
    get.mockResolvedValueOnce(
      ok([{ id: 77, title: "Unconfirmed quiz", status: "DRAFT" }]),
    );
    post.mockRejectedValueOnce({ response: { status: 502 } });
    buttonNamed(host, en.teachQuizPage.actions.createSubmit).click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    expect(
      buttonNamed(host, en.teachQuizPage.actions.createSubmit).disabled,
    ).toBe(true);
    expect(textareaValues(host)).toContain("Unconfirmed quiz");
    expect(success).not.toHaveBeenCalled();
  });
  it("keeps a dirty create draft and original course when discard is rejected", async () => {
    const host = await mountPage();
    await chooseCourse(host, 1);
    buttonNamed(host, en.teachQuizPage.actions.create, 0).click();
    await flush();
    await fillFirstTextarea(host, "Keep my draft");
    confirmDraft.mockResolvedValue(false);
    buttonNamed(host, en.teachQuizPage.actions.cancel).click();
    await flush();
    expect(textareaValues(host)).toContain("Keep my draft");
    await chooseCourse(host, 2);
    expect(host.querySelector(".filter-select").value).toBe("1");
    expect(textareaValues(host)).toContain("Keep my draft");
  });
  it("shows teaching-course denial as retryable failure instead of a select-course empty state", async () => {
    get.mockRejectedValueOnce({
      response: { status: 403, data: { msg: "Denied teaching courses" } },
    });
    const host = await mountPage();
    expect(host.textContent).toContain("Denied teaching courses");
    expect(host.textContent).not.toContain(
      en.teachQuizPage.empty.selectCourseDescription,
    );
    buttonNamed(host, en.common.retry).click();
    await flush();
    expect(host.textContent).toContain("Course 1");
  });
  it("keeps unknown question edits locked until an exact readback confirms them", async () => {
    const host = await mountPage();
    await chooseCourse(host, 1);
    buttonNamed(host, en.teachQuizPage.actions.manageQuestions, 0).click();
    await flush();
    buttonNamed(host, en.teachQuizPage.actions.addQuestion).click();
    await flush();
    await fillFirstTextarea(host, "Unconfirmed edited question");
    post.mockRejectedValueOnce({ response: { status: 502 } });
    buttonNamed(host, en.teachQuizPage.actions.saveQuestions).click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    expect(textareaValues(host)).toContain("Unconfirmed edited question");
    expect(
      buttonNamed(host, en.teachQuizPage.actions.saveQuestions).disabled,
    ).toBe(true);
    expect(success).not.toHaveBeenCalled();
    get.mockResolvedValueOnce(
      ok({
        questions: [
          {
            type: "SINGLE",
            content: "Unconfirmed edited question",
            options: '["",""]',
            answer: '"A"',
            score: 10,
          },
        ],
      }),
    );
    buttonNamed(host, en.common.retry).click();
    await flush();
    expect(success).toHaveBeenCalledWith(
      en.teachQuizPage.messages.questionsSaved,
    );
  });
});
