import { beforeEach, describe, expect, it, vi } from "vitest";
import { effectScope, reactive } from "vue";
import {
  useTeachCourseWorkspace,
  normalizeCourseStatus,
} from "./useTeachCourseWorkspace";
const state = vi.hoisted(() => ({ auth: null }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("vue-i18n", () => ({ useI18n: () => ({ t: (key) => key }) }));
vi.mock("@/api/http", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
    request: vi.fn(),
  },
}));
vi.mock("@/utils/notify", () => ({
  default: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  confirmAction: vi.fn(),
}));
import http from "@/api/http";
import notify, { confirmAction } from "@/utils/notify";
const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const make = () => {
  const scope = effectScope();
  return { scope, workspace: scope.run(useTeachCourseWorkspace) };
};
describe("teacher course workspace isolation", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    vi.clearAllMocks();
    state.auth = reactive({
      accountRevision: 1,
      profile: { id: 1 },
      isAuthenticated: true,
    });
  });
  it("does not label unknown statuses as active", () => {
    expect(normalizeCourseStatus(null)).toBe("UNKNOWN");
    expect(normalizeCourseStatus(17)).toBe("UNKNOWN");
    expect(normalizeCourseStatus("PUBLISHED")).toBe("ACTIVE");
  });
  it("clears account data synchronously and ignores old list responses", async () => {
    const old = deferred();
    http.get.mockReturnValueOnce(old.promise);
    const { scope, workspace: w } = make();
    const pending = w.loadCourses();
    w.courses.value = [{ id: 1 }];
    state.auth.accountRevision++;
    expect(w.courses.value).toEqual([]);
    http.get.mockResolvedValueOnce({ data: { data: [{ id: 2, status: 1 }] } });
    await w.loadCourses();
    old.resolve({ data: { data: [{ id: 1, status: 1 }] } });
    await pending;
    expect(w.courses.value.map((c) => c.id)).toEqual([2]);
    scope.stop();
  });
  it("keeps newer section results when requests finish in reverse order", async () => {
    const old = deferred();
    http.get
      .mockReturnValueOnce(old.promise)
      .mockResolvedValueOnce({ data: { data: [{ id: 2, title: "B" }] } });
    const { scope, workspace: w } = make();
    const pending = w.loadSections(1);
    await w.loadSections(2);
    old.resolve({ data: { data: [{ id: 1, title: "A" }] } });
    await pending;
    expect(w.sections.value[0].id).toBe(2);
    expect(w.sectionsLoading.value).toBe(false);
    scope.stop();
  });
  it("does not delete after an account changes while confirmation is open", async () => {
    const dialog = deferred();
    confirmAction.mockReturnValueOnce(dialog.promise);
    const { scope, workspace: w } = make();
    const pending = w.removeCourse(1);
    state.auth.accountRevision++;
    dialog.resolve(true);
    expect(await pending).toBe(false);
    expect(http.delete).not.toHaveBeenCalled();
    scope.stop();
  });
  it("ignores old save success and does not reload the old course after route invalidation", async () => {
    const write = deferred();
    http.post.mockReturnValueOnce(write.promise);
    const { scope, workspace: w } = make();
    const pending = w.saveSection({ courseId: 1, title: "A", sort: 1 });
    w.invalidateWorkspace();
    write.resolve({ data: { data: { id: 4 } } });
    expect(await pending).toBe(false);
    expect(http.get).not.toHaveBeenCalled();
    expect(notify.success).not.toHaveBeenCalled();
    scope.stop();
  });
  it("keeps genuine current-account failures rejected", async () => {
    http.post.mockRejectedValueOnce(new Error("rejected"));
    const { scope, workspace: w } = make();
    await expect(w.saveCourse({ title: "A" })).rejects.toThrow("rejected");
    expect(notify.error).toHaveBeenCalled();
    scope.stop();
  });
  it("keeps a confirmed new section and its ID when the following list refresh fails", async () => {
    const created = {
      id: 32,
      courseId: 1,
      title: "Confirmed section",
      sort: 2,
    };
    const refreshError = { response: { status: 500, data: { code: 500 } } };
    http.post.mockResolvedValueOnce({ data: { data: created } });
    http.get.mockRejectedValue(refreshError);
    const { scope, workspace: w } = make();
    w.sections.value = [{ id: 10, courseId: 1, title: "Existing", sort: 1 }];

    await expect(
      w.saveSection({ courseId: 1, title: created.title, sort: 2 }),
    ).resolves.toEqual(created);

    expect(w.sections.value.map((section) => section.id)).toEqual([10, 32]);
    expect(w.sectionSaving.value).toBe(false);
    expect(refreshError.writeOutcomeUnknown).toBeUndefined();
    expect(notify.success).toHaveBeenCalledWith(
      "teach.courseManager.messages.sectionCreated",
    );
    expect(notify.error).toHaveBeenCalledWith(
      "teach.courseManager.workspace.loadErrorDescription",
    );
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(http.get).toHaveBeenCalledTimes(1);
    scope.stop();
  });
  it("does not restore a confirmed old-account section after its list refresh fails late", async () => {
    const refresh = deferred();
    http.post.mockResolvedValueOnce({
      data: { data: { id: 32, courseId: 1, title: "Old account", sort: 2 } },
    });
    http.get.mockReturnValueOnce(refresh.promise);
    const { scope, workspace: w } = make();
    const pending = w.saveSection({
      courseId: 1,
      title: "Old account",
      sort: 2,
    });
    for (let i = 0; i < 4; i++) await Promise.resolve();
    state.auth.accountRevision++;
    refresh.reject({ response: { status: 500 } });

    expect(await pending).toBe(false);
    expect(w.sections.value).toEqual([]);
    expect(notify.error).not.toHaveBeenCalled();
    scope.stop();
  });
  it("does not claim a section save is confirmed when the response has no ID", async () => {
    http.post.mockResolvedValueOnce({ data: { data: null } });
    http.get.mockResolvedValueOnce({ data: { data: [] } });
    const { scope, workspace: w } = make();

    await expect(
      w.saveSection({ courseId: 1, title: "Unconfirmed", sort: 1 }),
    ).rejects.toMatchObject({ writeOutcomeUnknown: true });

    expect(notify.success).not.toHaveBeenCalled();
    expect(http.post).toHaveBeenCalledTimes(1);
    scope.stop();
  });
  it("does not publish account data after disposal", async () => {
    const old = deferred();
    http.get.mockReturnValueOnce(old.promise);
    const { scope, workspace: w } = make();
    const pending = w.loadCourses();
    scope.stop();
    old.resolve({ data: { data: [{ id: 9 }] } });
    await pending;
    expect(w.courses.value).toEqual([]);
  });
  it("isolates late AI profile responses by request version", async () => {
    const old = deferred();
    http.get
      .mockReturnValueOnce(old.promise)
      .mockResolvedValueOnce({ data: { data: { personaName: "B" } } });
    const { scope, workspace: w } = make();
    const pending = w.loadAiProfile(1);
    await w.loadAiProfile(2);
    old.resolve({ data: { data: { personaName: "A" } } });
    await pending;
    expect(w.aiForm.personaName).toBe("B");
    scope.stop();
  });
  it("locks unknown AI saves and reads configuration without claiming delivery or replacing draft", async () => {
    http.put.mockRejectedValueOnce({
      response: { status: 200, data: { code: 503 } },
    });
    http.get.mockResolvedValueOnce({
      data: { data: { personaName: "server copy" } },
    });
    const { scope, workspace: w } = make();
    w.aiForm.personaName = "Private draft";
    await expect(w.saveAiProfile(1)).rejects.toMatchObject({
      writeOutcomeUnknown: true,
    });
    expect(w.aiWriteUncertain.value).toBe(true);
    expect(w.aiReadback.value).toEqual({
      courseId: 1,
      profile: { personaName: "server copy" },
    });
    expect(w.aiForm.personaName).toBe("Private draft");
    expect(await w.saveAiProfile(1)).toBe(false);
    expect(http.put).toHaveBeenCalledTimes(1);
    scope.stop();
  });
  it("does not conflate a missing AI profile readback with confirmed reset", async () => {
    confirmAction.mockResolvedValueOnce(true);
    http.delete.mockRejectedValueOnce(new Error("lost response"));
    http.get.mockResolvedValueOnce({ data: { data: null } });
    const { scope, workspace: w } = make();
    w.aiForm.personaName = "Keep";
    await expect(w.removeAiProfile(1)).rejects.toThrow("lost response");
    expect(w.aiWriteUncertain.value).toBe(true);
    expect(w.aiReadback.value).toBeNull();
    expect(w.aiForm.personaName).toBe("Keep");
    scope.stop();
  });
  it("prevents duplicate in-flight AI writes and invalidates route snapshots", async () => {
    const pendingWrite = deferred();
    http.put.mockReturnValueOnce(pendingWrite.promise);
    const { scope, workspace: w } = make();
    const pending = w.saveAiProfile(1);
    expect(await w.saveAiProfile(1)).toBe(false);
    w.invalidateWorkspace();
    w.aiForm.personaName = "New course draft";
    pendingWrite.resolve({ data: { data: {} } });
    await pending;
    expect(w.aiForm.personaName).toBe("New course draft");
    expect(notify.success).not.toHaveBeenCalled();
    expect(http.get).not.toHaveBeenCalled();
    scope.stop();
  });
  it("keeps explicit AI refusal editable with the original form", async () => {
    http.put.mockRejectedValueOnce({
      response: { status: 403, data: { code: 403 } },
    });
    const { scope, workspace: w } = make();
    w.aiForm.personaName = "Keep";
    await expect(w.saveAiProfile(1)).rejects.toMatchObject({
      response: { status: 403 },
    });
    expect(w.aiWriteUncertain.value).toBe(false);
    expect(w.aiForm.personaName).toBe("Keep");
    scope.stop();
  });
  it.each([403, 503])(
    "preserves accepted AI configuration when its readback fails with %i",
    async (status) => {
      http.put.mockResolvedValueOnce({
        data: { data: { id: 8, courseId: 1, personaName: "Submitted draft" } },
      });
      http.get.mockRejectedValueOnce({ response: { status } });
      const { scope, workspace: w } = make();
      w.aiForm.personaName = "Submitted draft";
      await expect(w.saveAiProfile(1)).rejects.toMatchObject({
        response: { status },
      });
      expect(w.aiForm.personaName).toBe("Submitted draft");
      expect(w.aiReadbackFailed.value).toBe(true);
      expect(w.aiWriteUncertain.value).toBe(true);
      expect(notify.success).not.toHaveBeenCalled();
      expect(notify.error).toHaveBeenCalledWith(
        "teach.resourcePreparation.savedReadbackFailed",
      );
      expect(await w.saveAiProfile(1)).toBe(false);
      expect(http.put).toHaveBeenCalledTimes(1);
      expect(http.get).toHaveBeenCalledTimes(1);
      http.get.mockResolvedValueOnce({
        data: { data: { personaName: "Server copy" } },
      });
      await w.refreshAiWriteOutcome(1);
      expect(w.aiReadback.value.profile.personaName).toBe("Server copy");
      expect(w.aiForm.personaName).toBe("Submitted draft");
      w.invalidateWorkspace();
      expect(w.aiReadbackFailed.value).toBe(false);
      scope.stop();
    },
  );
  it("does not announce AI save success after the account changes during readback", async () => {
    const readback = deferred();
    http.put.mockResolvedValueOnce({ data: { data: { id: 8 } } });
    http.get.mockReturnValueOnce(readback.promise);
    const { scope, workspace: w } = make();
    w.aiForm.personaName = "Previous account draft";
    const saving = w.saveAiProfile(1);
    await Promise.resolve();
    state.auth.accountRevision++;
    w.aiForm.personaName = "Current account draft";
    readback.resolve({
      data: { data: { personaName: "Previous account saved" } },
    });
    expect(await saving).toBe(false);
    expect(w.aiForm.personaName).toBe("Current account draft");
    expect(w.aiReadbackFailed.value).toBe(false);
    expect(notify.success).not.toHaveBeenCalled();
    scope.stop();
  });
  it("keeps accepted AI values when readback has no configuration", async () => {
    http.put.mockResolvedValueOnce({ data: { data: { id: 8 } } });
    http.get.mockResolvedValueOnce({ data: { data: null } });
    const { scope, workspace: w } = make();
    w.aiForm.personaName = "Submitted draft";
    await expect(w.saveAiProfile(1)).rejects.toThrow("Invalid AI profile");
    expect(w.aiForm.personaName).toBe("Submitted draft");
    expect(w.aiReadbackFailed.value).toBe(true);
    expect(notify.success).not.toHaveBeenCalled();
    scope.stop();
  });
});
