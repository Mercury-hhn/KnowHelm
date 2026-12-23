import { beforeEach, describe, expect, it, vi } from "vitest";
import { effectScope, nextTick, reactive } from "vue";

const fetchEnrolledCourses = vi.fn();
const auth = vi.hoisted(() => ({}));

vi.mock("@/store/auth", () => ({ useAuthStore: () => auth.state }));

vi.mock("@/api/courseApi", () => ({
  fetchEnrolledCourses: (...args) => fetchEnrolledCourses(...args),
}));

vi.mock("@/i18n", () => ({
  translate: (key) => key,
}));

import { useStudentLeadCourse } from "./useStudentLeadCourse";

describe("useStudentLeadCourse", () => {
  beforeEach(() => {
    fetchEnrolledCourses.mockReset();
    auth.state = reactive({
      isAuthenticated: true,
      accountRevision: 0,
      profile: { id: 1 },
    });
  });

  it("loads only the current user joined courses through the typed API", async () => {
    fetchEnrolledCourses.mockResolvedValue({
      data: {
        code: 0,
        msg: "ok",
        data: [{ id: 12, title: "Current course" }],
      },
    });

    const scope = effectScope();
    const courseState = scope.run(() => useStudentLeadCourse());

    const request = courseState.loadLeadCourse();
    await request;
    await nextTick();

    expect(fetchEnrolledCourses).toHaveBeenCalledWith({ timeout: 10000 });
    expect(courseState.courses.value).toHaveLength(1);
    expect(courseState.leadCourse.value.id).toBe(12);

    scope.stop();
  });

  it("late reload responses cannot replace the latest joined course", async () => {
    let releaseOld;
    fetchEnrolledCourses.mockReturnValueOnce(
      new Promise((resolve) => {
        releaseOld = resolve;
      }),
    );
    fetchEnrolledCourses.mockResolvedValueOnce({
      data: { code: 0, data: [{ id: 22, title: "Latest course" }] },
    });
    const scope = effectScope();
    const state = scope.run(() => useStudentLeadCourse());
    const old = state.loadLeadCourse();
    await state.loadLeadCourse();
    releaseOld({ data: { code: 0, data: [{ id: 12, title: "Old course" }] } });
    await old;
    expect(state.leadCourse.value.id).toBe(22);
    expect(state.leadCourseLoading.value).toBe(false);
    scope.stop();
  });

  it("disposing the page prevents a pending response from repopulating its context", async () => {
    let release;
    fetchEnrolledCourses.mockReturnValueOnce(
      new Promise((resolve) => {
        release = resolve;
      }),
    );
    const scope = effectScope();
    const state = scope.run(() => useStudentLeadCourse());
    const request = state.loadLeadCourse();
    scope.stop();
    release({ data: { code: 0, data: [{ id: 12, title: "Late course" }] } });
    await request;
    expect(state.courses.value).toEqual([]);
    await state.loadLeadCourse();
    expect(fetchEnrolledCourses).toHaveBeenCalledTimes(1);
  });

  it("empty membership stays empty and never falls back to the course catalog", async () => {
    fetchEnrolledCourses.mockResolvedValue({ data: { code: 0, data: [] } });
    const scope = effectScope();
    const state = scope.run(() => useStudentLeadCourse());
    await state.loadLeadCourse();
    expect(state.leadCourse.value).toBeNull();
    expect(state.leadCourseName.value).toBe("common.noEnrolledCourse");
    expect(state.leadCourseDetailTo.value).toBe("/courses");
    scope.stop();
  });
  it("clears joined courses on account change and rejects its pending old response", async () => {
    let release;
    fetchEnrolledCourses.mockReturnValueOnce(
      new Promise((resolve) => {
        release = resolve;
      }),
    );
    const scope = effectScope();
    const state = scope.run(() => useStudentLeadCourse());
    const old = state.loadLeadCourse();
    fetchEnrolledCourses.mockResolvedValue({
      data: { code: 0, data: [{ id: 2, title: "New account" }] },
    });
    auth.state.accountRevision++;
    await Promise.resolve();
    await nextTick();
    expect(state.leadCourse.value.id).toBe(2);
    release({ data: { code: 0, data: [{ id: 1, title: "Old account" }] } });
    await old;
    expect(state.leadCourse.value.id).toBe(2);
    auth.state.isAuthenticated = false;
    expect(state.courses.value).toEqual([]);
    scope.stop();
  });
});
