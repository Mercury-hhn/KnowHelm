/* eslint-disable vue/one-component-per-file, vue/require-prop-types */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Assignments from "./Assignments.vue";
import enUS from "@/locales/en-US.json";

const auth = reactive({
  accountRevision: 0,
  profile: { id: 1 },
  isAuthenticated: true,
});
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
const replaceMock = vi.fn();
let routeQuery = {};

vi.mock("vue-router", () => ({
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
  useRoute: () => ({ query: routeQuery }),
  useRouter: () => ({
    replace: replaceMock,
    push: vi.fn(),
  }),
}));

const fetchLearningAssignments = vi.fn();
const submitAssignment = vi.fn();

vi.mock("@/api/assignmentApi", () => ({
  fetchLearningAssignments: (...args) => fetchLearningAssignments(...args),
  submitAssignment: (...args) => submitAssignment(...args),
}));

vi.mock("@/api/http", () => ({
  default: {
    get: vi.fn(() => Promise.resolve({ data: { data: [] } })),
  },
}));

vi.mock("@/utils/notify", () => ({
  default: {
    error: vi.fn(),
    success: vi.fn(),
    warning: vi.fn(),
  },
}));

vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: {
    name: "StudentCourseContext",
    template: '<section data-testid="student-course-context" />',
  },
}));

const messages = {
  en: {
    common: {
      all: "All",
      cancel: "Cancel",
      currentCourse: "Current course",
      retry: "Retry",
    },
    homePage: {
      hero: {
        continueCourse: "Continue course",
      },
    },
    studentCourseContext: {
      eyebrow: "Assignments",
    },
    assignmentsPage: {
      actions: {
        resubmit: "Resubmit",
        submit: "Submit",
      },
      card: {
        deadline: "Due {time}",
      },
      dialog: {
        attachment: "Attachment",
        changeFile: "Change file",
        clearFile: "Clear file",
        content: "Content",
        contentPlaceholder: "Write answer",
        noFile: "No file",
        pickFile: "Pick file",
        selectedFile: "{name}",
        title: "Submit assignment",
        titleWithName: "Submit {title}",
      },
      hero: {
        refresh: "Refresh",
        subtitle: "Submit assignments",
        title: "Assignments",
      },
      states: {
        empty: "No assignments",
        loadFailedDescription: "Could not load.",
        loadFailedTitle: "Load failed",
        loading: "Loading",
        noDescription: "No description",
        score: "{score} points",
        unknownCourse: "Unknown course",
      },
      status: {
        graded: "Graded",
        pending: "Pending",
        submitted: "Submitted",
      },
      summary: {
        graded: "Graded",
        pending: "Pending",
        total: "Total",
      },
      workspace: {
        boardDescription: "Board description",
        boardEyebrow: "Board",
        boardTitle: "Assignment board",
        columns: {
          actions: "Actions",
          assignment: "Assignment",
          deadline: "Deadline",
          result: "Result",
        },
        completionLabel: "Completion",
        focusEmpty: "No focus",
        focusHint: "Pick an assignment",
        focusLabel: "Focus",
        openFlow: "打开提交流程",
        queueCount: "{count} assignments",
        queueDeadlineLabel: "Deadline",
        queueStateLabel: "State",
        upcomingDescription: "Upcoming description",
        upcomingEmpty: "No upcoming",
        upcomingEyebrow: "Upcoming",
        upcomingTitle: "Upcoming",
        upcomingUnavailableHint: "Unavailable",
        upcomingUnavailableTitle: "Unavailable",
        waitingTag: "Waiting",
      },
      quiz: {
        meta: "{minutes} min {count} questions",
        start: "Start",
        title: "Quiz",
      },
    },
  },
};

messages.en.studentPeerReview = enUS.studentPeerReview;
messages.en.assignmentsPage.feedback = enUS.assignmentsPage.feedback;
messages.en.assignmentsPage.messages = enUS.assignmentsPage.messages;
messages.en.assignmentsPage.actions.checkSubmission =
  enUS.assignmentsPage.actions.checkSubmission;
messages.en.common.close = enUS.common.close;

const flushPromises = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};

const mountAssignments = async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(Assignments);
  app.component("RouterLink", {
    props: ["to"],
    template: '<a :href="to"><slot /></a>',
  });
  app.component("ElDialog", {
    props: ["modelValue", "title"],
    template:
      '<section v-if="modelValue" data-testid="submit-dialog"><h2>{{ title }}</h2><slot /><slot name="footer" /></section>',
  });
  app.component("ElForm", {
    template: "<form><slot /></form>",
  });
  app.component("ElFormItem", {
    template: "<label><slot /></label>",
  });
  app.component("ElInput", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template:
      '<textarea :disabled="disabled" :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)" />',
  });
  app.component("ElButton", {
    props: ["disabled"],
    template: '<button type="button" :disabled="disabled"><slot /></button>',
  });
  app.use(createI18n({ legacy: false, locale: "en", messages }));
  app.mount(host);
  await flushPromises();
  return { app, host };
};

describe("Assignments", () => {
  beforeEach(() => {
    auth.accountRevision = 0;
    auth.isAuthenticated = true;
    routeQuery = {};
    replaceMock.mockReset();
    replaceMock.mockImplementation(({ query = {} }) => {
      for (const key of Object.keys(routeQuery)) delete routeQuery[key];
      Object.assign(routeQuery, query);
      return Promise.resolve();
    });
    fetchLearningAssignments.mockResolvedValue({
      data: {
        data: [
          {
            id: 42,
            title: "Chapter 1 homework",
            description: "Answer the short questions.",
            courseId: 7,
            courseTitle: "Data Structures",
            deadline: "2026-08-16T08:00:00Z",
            submitted: false,
            graded: false,
          },
        ],
      },
    });
  });

  afterEach(() => {
    document.body.innerHTML = "";
    vi.clearAllMocks();
  });

  it("clears dialogs and sensitive assignments synchronously on logout", async () => {
    const { host, app } = await mountAssignments();
    Array.from(host.querySelectorAll("button"))
      .find((b) => b.textContent.includes("打开提交流程"))
      .click();
    await flushPromises();
    host.querySelector("textarea").value = "secret draft";
    host.querySelector("textarea").dispatchEvent(new window.Event("input"));
    auth.isAuthenticated = false;
    await flushPromises();
    expect(host.querySelector("textarea")).toBeNull();
    expect(host.textContent).not.toContain("Chapter 1 homework");
    app.unmount();
  });
  it("confirms a new text submission by authoritative snapshot and unlocks the dialog", async () => {
    const original = {
      id: 42,
      title: "New assignment",
      submitted: false,
      content: null,
    };
    fetchLearningAssignments.mockResolvedValue({ data: { data: [original] } });
    submitAssignment.mockRejectedValue(new Error("offline after commit"));
    const { host, app } = await mountAssignments();
    Array.from(host.querySelectorAll("button"))
      .find((b) => b.textContent.includes("打开提交流程"))
      .click();
    await flushPromises();
    const input = host.querySelector("textarea");
    input.value = "new answer";
    input.dispatchEvent(new window.Event("input"));
    fetchLearningAssignments.mockResolvedValue({
      data: {
        data: [
          {
            ...original,
            submitted: true,
            submissionId: 8,
            content: "new answer",
          },
        ],
      },
    });
    await flushPromises();
    Array.from(
      host
        .querySelector('[data-testid="submit-dialog"]')
        .querySelectorAll("button"),
    )
      .find((b) => b.textContent.trim() === "Submit")
      .click();
    await flushPromises();
    expect(host.querySelector("textarea")).toBeNull();
    Array.from(host.querySelectorAll("button"))
      .find((b) => b.textContent.includes("打开提交流程"))
      .click();
    await flushPromises();
    expect(host.querySelector("textarea").value).toBe("new answer");
    app.unmount();
  });
  it("preserves an uncertain re-submission when the old submitted row is unchanged", async () => {
    const old = {
      id: 42,
      title: "Old submission",
      submitted: true,
      content: "old",
      submissionId: 7,
    };
    fetchLearningAssignments.mockResolvedValue({ data: { data: [old] } });
    submitAssignment.mockRejectedValue({ response: { status: 502 } });
    const { host, app } = await mountAssignments();
    Array.from(host.querySelectorAll("button"))
      .find((b) => b.textContent.includes("打开提交流程"))
      .click();
    await flushPromises();
    const input = host.querySelector("textarea");
    input.value = "new answer";
    input.dispatchEvent(new window.Event("input"));
    await flushPromises();
    Array.from(
      host
        .querySelector('[data-testid="submit-dialog"]')
        .querySelectorAll("button"),
    )
      .find((b) => b.textContent.trim() === "Submit")
      .click();
    await flushPromises();
    expect(submitAssignment).toHaveBeenCalledTimes(1);
    expect(host.querySelector("textarea").value).toBe("new answer");
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    expect(host.querySelector("textarea").disabled).toBe(true);
    const send = Array.from(
      host
        .querySelector('[data-testid="submit-dialog"]')
        .querySelectorAll("button"),
    ).find((b) => b.textContent.trim() === "Submit");
    expect(send.disabled).toBe(true);
    send.click();
    await flushPromises();
    expect(submitAssignment).toHaveBeenCalledTimes(1);
    app.unmount();
  });
  it("keeps assignment focus query and opens the submit dialog from a row action", async () => {
    const { host } = await mountAssignments();

    const openFlowButton = Array.from(host.querySelectorAll("button")).find(
      (button) => button.textContent.includes("打开提交流程"),
    );
    openFlowButton.click();
    await flushPromises();

    expect(replaceMock).toHaveBeenCalledWith({
      path: "/assignments",
      query: { assignmentId: "42" },
    });
    expect(
      host.querySelector('[data-testid="submit-dialog"]')?.textContent,
    ).toContain("Submit Chapter 1 homework");
  });
});
