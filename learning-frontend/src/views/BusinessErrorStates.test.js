/* eslint-disable vue/one-component-per-file */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import { createPinia } from "pinia";
import { createRouter, createMemoryHistory } from "vue-router";
import { useAuthStore } from "@/store/auth";
import Achievements from "./Achievements.vue";
import Courses from "./Courses.vue";

const httpGet = vi.fn();
const loadLeadCourse = vi.fn(() => Promise.resolve());
const mountedApps = [];

vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => httpGet(...args),
  },
}));

vi.mock("@/hooks/useStudentLeadCourse", () => ({
  useStudentLeadCourse: () => ({
    leadCourseName: "Current course",
    leadCourseDetailTo: "/courses",
    leadCoursePathTo: "/learning-path",
    loadLeadCourse,
  }),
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
      retry: "Retry",
      viewPath: "View path",
    },
    achievementsPage: {
      messages: {
        loadFailed: "Failed to load achievements",
        loadErrorDescription: "Achievement data could not be refreshed.",
      },
      empty: {
        title: "No achievements in this category",
        description: "Keep learning to unlock more achievements",
      },
    },
    studentCoursesPage: {
      messages: {
        loadFailed: "Failed to load courses",
        loadErrorDescription: "The course list could not be refreshed.",
      },
      empty: {
        title: "No matching courses",
        searchDescription: "Try another keyword.",
        defaultDescription: "No courses are available to show right now.",
      },
    },
  },
};

const flushPromises = async () => {
  for (let index = 0; index < 8; index += 1) {
    await Promise.resolve();
    await nextTick();
  }
};

const mountPage = async (component) => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(component);
  const pinia = createPinia();
  app.use(pinia);
  const auth = useAuthStore(pinia);
  auth.token = "synthetic-test-token";
  auth.profile = { id: 2, role: "STUDENT" };
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: "/courses", component: { render: () => null } }],
  });
  app.use(router);
  await router.push("/courses");
  await router.isReady();
  app.component("AButton", { template: "<button><slot /></button>" });
  app.component("AEmpty", {
    props: { description: String },
    template: "<section>{{ description }}</section>",
  });
  app.component("ElInput", {
    props: ["modelValue"],
    template: '<input data-testid="el-input" />',
  });
  app.component("RouterLink", {
    props: ["to"],
    template: "<a><slot /></a>",
  });
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages,
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.config.warnHandler = () => {};
  app.mount(host);
  mountedApps.push(app);
  await flushPromises();
  return host;
};

const findRetryButton = (host) =>
  Array.from(host.querySelectorAll("button")).find((button) =>
    button.textContent.includes("Retry"),
  );

describe("student business-page error states", () => {
  beforeEach(() => {
    httpGet.mockReset();
    loadLeadCourse.mockClear();
    vi.spyOn(console, "error").mockImplementation(() => {});
    vi.spyOn(console, "warn").mockImplementation(() => {});
  });

  afterEach(() => {
    while (mountedApps.length) {
      mountedApps.pop().unmount();
    }
    document.body.innerHTML = "";
    vi.restoreAllMocks();
  });

  it("separates a course API failure from a genuine empty course list", async () => {
    httpGet.mockRejectedValue(new Error("courses unavailable"));
    const host = await mountPage(Courses);

    expect(host.textContent).toContain("Failed to load courses");
    expect(host.textContent).not.toContain("No matching courses");

    httpGet.mockImplementation((url) =>
      Promise.resolve({
        data: { data: url === "/courses" ? { records: [] } : [] },
      }),
    );
    findRetryButton(host).click();
    await flushPromises();

    expect(host.textContent).not.toContain("Failed to load courses");
    expect(host.textContent).toContain("No matching courses");
  });

  it("accepts a valid empty pagination envelope without logging a format warning", async () => {
    httpGet.mockImplementation((url) =>
      Promise.resolve({
        data: {
          data:
            url === "/courses"
              ? { records: [], total: 0, size: 1000, current: 1, pages: 0 }
              : [],
        },
      }),
    );

    await mountPage(Courses);

    expect(console.warn).not.toHaveBeenCalledWith(
      "[Courses] Unexpected response format:",
      expect.anything(),
    );
  });

  it("separates total achievement failure from a genuine empty catalog", async () => {
    httpGet.mockRejectedValue(new Error("achievements unavailable"));
    const host = await mountPage(Achievements);

    expect(host.textContent).toContain("Failed to load achievements");
    expect(host.textContent).not.toContain("No achievements in this category");

    httpGet.mockImplementation((url) =>
      Promise.resolve({
        data: {
          data:
            url === "/api/achievements"
              ? {
                  achievements: [],
                  unlockedCount: 0,
                  totalCount: 0,
                  totalPoints: 0,
                }
              : [],
        },
      }),
    );
    findRetryButton(host).click();
    await flushPromises();

    expect(host.textContent).not.toContain("Failed to load achievements");
    expect(host.textContent).toContain("No achievements in this category");
  });
});
