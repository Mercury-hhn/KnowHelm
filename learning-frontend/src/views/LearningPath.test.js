/* eslint-disable vue/one-component-per-file, vue/require-prop-types */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import { resolve } from "node:path";
import LearningPath from "./LearningPath.vue";
import { readSfcBundle } from "../test/readSfcBundle";

const learningPathSource = readSfcBundle(
  resolve(process.cwd(), "src/views/LearningPath.vue"),
);

let routeQuery = {};

const httpGet = vi.fn();

vi.mock("vue-router", () => ({
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
  useRoute: () => ({ query: routeQuery }),
  useRouter: () => ({
    push: vi.fn(),
  }),
}));

vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => httpGet(...args),
    patch: vi.fn(),
  },
}));

vi.mock("@/utils/notify", () => ({
  default: {
    error: vi.fn(),
    success: vi.fn(),
    warning: vi.fn(),
  },
}));

vi.mock("@/store/auth", () => ({
  useAuthStore: () => ({ accountRevision: 0, profile: null }),
}));

vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: {
    name: "StudentCourseContext",
    template: '<section data-testid="student-course-context" />',
  },
}));

vi.mock("@/components/student/StudentMetricRail.vue", () => ({
  default: {
    name: "StudentMetricRail",
    template: '<section data-testid="student-metric-rail" />',
  },
}));

const messages = {
  en: {
    common: {
      cancel: "Cancel",
      currentCourse: "Current course",
      returnCourse: "Return to course",
      retry: "Retry",
      save: "Save",
    },
    studentCourseContext: {
      eyebrow: "Learning",
    },
    learningPathPage: {
      hero: {
        title: "Path Navigation",
        subtitle: "Know the next step.",
      },
      summary: {
        confidence: "AI confidence {value}%",
        continueNode: "Continue current node",
        defaultHint: "Default path hint",
        focusHint: "{count} nodes included.",
        focusLabel: "Current focus course",
        nextNodeHint: "Next node hint",
        nextNodeLabel: "Next step",
        noUpcoming: "Awaiting recommendation",
        openCourse: "Open course detail",
        priorityHint: "High-priority nodes.",
        priorityLabel: "High-priority nodes",
        progressLabel: "Progress",
        remainingMinutesEmpty: "Pending estimate",
        remainingMinutesValue: "~{value} min",
        remainingTimeLabel: "Remaining time",
      },
      mastery: {
        availableHint: "Mastery summary is available.",
        countLabel: "{mastered} / {total} nodes mastered",
        emptyDescription: "Keep learning to build a mastery summary.",
        emptyTitle: "Mastery summary is not ready yet",
        eyebrow: "Mastery summary",
        levelLabel: "Current level: {value}",
        loading: "Loading",
        loadingDescription: "Loading mastery summary",
        masteredOnly: "{mastered} nodes mastered",
        pendingCount: "{count} items to improve",
        pendingValue: "--",
        percentLabel: "Current mastery",
        ready: "Connected",
        reserved: "Waiting for data",
        title: "Mastery Summary",
        updatedAt: "Updated {value}",
        weakCount: "{count} weak points",
      },
      filters: {
        courseLabel: "Course",
        coursePlaceholder: "Choose a course",
      },
      sections: {
        nodesTitle: "Path nodes",
      },
      editor: {
        addNode: "Add node",
        addSectionPlaceholder: "Choose a section",
        editPath: "Edit path",
        hint: "Edit mode",
        moveDown: "Move down",
        moveUp: "Move up",
        remove: "Remove",
        saving: "Saving",
        sectionFallback: "Section {id}",
      },
      states: {
        loadErrorDescription: "Some learning-path data could not be refreshed.",
        loading: "Loading learning path...",
        noDescription: "No description.",
      },
      empty: {
        actionAnalytics: "View analytics",
        actionCourses: "Open courses",
        description: "No path has been created.",
        title: "No learning path for this course yet",
      },
      fallbacks: {
        courseTitle: "Course {id}",
      },
      status: {
        active: "In progress",
        completed: "Completed",
        in_progress: "In progress",
        pending: "Pending",
        skipped: "Skipped",
      },
      pathTypes: {
        default: "System path",
      },
      nodes: {
        actions: {
          continue: "Continue",
          reopen: "Reopen",
          review: "Review",
          start: "Start",
        },
        durationUnknown: "Pending estimate",
        durationValue: "{value} min",
        importance: "Importance {value}/5",
        prerequisites: "{count} prerequisites",
        ready: "Ready",
        types: {
          default: "Learning node",
          section: "Section",
        },
        untitled: "Untitled node",
      },
      messages: {
        initFailed: "Failed to initialize learning path",
        invalidPath: "Invalid path data",
        loadFailed: "Failed to load learning path",
        pathUpdated: "Path updated",
        saveFailed: "Failed to save",
      },
    },
  },
};

const course = { id: 7, title: "Data Structures" };
const populatedPath = {
  id: 17,
  courseId: 7,
  progressPercent: 35,
  pathType: "DEFAULT",
  status: "ACTIVE",
  path: [
    {
      id: 71,
      order: 1,
      name: "Stacks",
      status: "pending",
      type: "section",
      importance: 4,
      description: "Practice stack basics",
      prerequisites: [],
    },
  ],
};

const flushPromises = async () => {
  for (let index = 0; index < 5; index += 1) {
    await Promise.resolve();
    await nextTick();
  }
};

const mountLearningPath = async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(LearningPath);
  app.component("ElSelect", {
    props: ["modelValue"],
    emits: ["update:modelValue", "change"],
    template: '<div data-testid="course-select"><slot /></div>',
  });
  app.component("ElOption", {
    template: '<div data-testid="course-option"><slot /></div>',
  });
  app.component("ElProgress", {
    props: ["percentage"],
    template: '<div data-testid="path-progress">{{ percentage }}</div>',
  });
  app.use(createI18n({ legacy: false, locale: "en", messages }));
  app.mount(host);
  await flushPromises();
  return { app, host };
};

const mockInitialCourses = () => {
  httpGet.mockImplementation((url) => {
    if (url === "/api/enrollments") {
      return Promise.resolve({ data: { data: [course] } });
    }
    if (url === "/api/learning-paths/my") {
      return Promise.resolve({ data: { data: [] } });
    }
    if (url === "/api/learn/mastery/course/7") {
      return Promise.resolve({ data: { data: null } });
    }
    return Promise.reject(new Error(`Unexpected request ${url}`));
  });
};

describe("LearningPath", () => {
  beforeEach(() => {
    routeQuery = {};
    httpGet.mockReset();
    vi.spyOn(console, "warn").mockImplementation(() => {});
  });

  afterEach(() => {
    document.body.innerHTML = "";
    vi.restoreAllMocks();
  });

  it("renders unavailable progress as unknown instead of inventing zero", () => {
    expect(learningPathSource).toContain(
      "learningPathPage.summary.progressUnknown",
    );
    expect(learningPathSource).toContain("pathProgressPercent == null");
    expect(learningPathSource).toContain(
      "rawValue === null || rawValue === undefined",
    );
  });

  it("clears path data when the authenticated account revision changes", () => {
    expect(learningPathSource).toContain("useAuthStore");
    expect(learningPathSource).toContain("auth.accountRevision");
    expect(learningPathSource).toContain("let loadScope = 0");
    expect(learningPathSource).toContain("scope !== loadScope");
    expect(learningPathSource).toContain("courses.value = []");
    expect(learningPathSource).toContain("pathData.value = null");
  });

  it("shows a retryable error state instead of the empty path when path loading fails", async () => {
    mockInitialCourses();
    httpGet.mockImplementation((url) => {
      if (url === "/api/enrollments") {
        return Promise.resolve({ data: { data: [course] } });
      }
      if (url === "/api/learning-paths/my") {
        return Promise.resolve({
          data: { data: [{ id: 17, courseId: course.id, status: "ACTIVE" }] },
        });
      }
      if (url === "/api/learn/mastery/course/7") {
        return Promise.resolve({ data: { data: null } });
      }
      if (url === "/api/learning-paths/course/7") {
        return Promise.reject(new Error("path unavailable"));
      }
      return Promise.reject(new Error(`Unexpected request ${url}`));
    });

    const { host } = await mountLearningPath();

    expect(host.textContent).toContain("Failed to load learning path");
    expect(host.textContent).toContain("Retry");
    expect(host.textContent).not.toContain(
      "No learning path for this course yet",
    );
  });

  it("keeps old path data visible and retries the failed course data request", async () => {
    let pathAttempts = 0;
    mockInitialCourses();
    httpGet.mockImplementation((url) => {
      if (url === "/api/enrollments") {
        return Promise.resolve({ data: { data: [course] } });
      }
      if (url === "/api/learning-paths/my") {
        return Promise.resolve({
          data: { data: [{ id: 17, courseId: course.id, status: "ACTIVE" }] },
        });
      }
      if (url === "/api/learn/mastery/course/7") {
        return Promise.resolve({ data: { data: { masteryPercent: 40 } } });
      }
      if (url === "/api/learning-paths/course/7") {
        pathAttempts += 1;
        if (pathAttempts === 2) {
          return Promise.reject(new Error("path unavailable"));
        }
        return Promise.resolve({ data: { data: populatedPath } });
      }
      return Promise.reject(new Error(`Unexpected request ${url}`));
    });

    const { host } = await mountLearningPath();
    expect(host.textContent).toContain("Stacks");

    const pathChip = host.querySelector(".path-chip");
    pathChip.click();
    await flushPromises();

    expect(pathAttempts).toBe(2);
    expect(host.textContent).toContain("Failed to load learning path");
    expect(host.textContent).toContain("Stacks");

    const retryButton = Array.from(host.querySelectorAll("button")).find(
      (button) => button.textContent.includes("Retry"),
    );

    retryButton.click();
    await flushPromises();

    expect(pathAttempts).toBe(3);
    expect(host.textContent).not.toContain("Failed to load learning path");
    expect(host.textContent).toContain("Stacks");
  });
});
