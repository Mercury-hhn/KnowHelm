import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Resources from "./TeachResourcesPage.vue";
import Assets from "./TeachKnowledgeAssetsPage.vue";
import Ai from "./TeachCourseAiProfilePage.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
  auth: {},
  route: {},
  guards: {},
  confirm: vi.fn(),
  notify: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("vue-router", () => ({
  useRouter: () => ({ push: vi.fn() }),
  useRoute: () => mocks.route.state,
  onBeforeRouteLeave: (fn) => {
    mocks.guards.leave = fn;
  },
  onBeforeRouteUpdate: (fn) => {
    mocks.guards.update = fn;
  },
}));
vi.mock("element-plus", () => ({ ElMessageBox: { confirm: mocks.confirm } }));
vi.mock("@/utils/notify", () => ({
  default: mocks.notify,
  confirmAction: (...args) => mocks.confirm(...args),
}));
const ok = (data) => ({ data: { code: 0, data } });
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const flush = async () => {
  for (let i = 0; i < 20; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const apps = [];
async function mount(component) {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(component);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.config.warnHandler = () => {};
  app.component("RouterLink", { template: "<a><slot/></a>" });
  const vm = app.mount(host);
  apps.push(app);
  await flush();
  return { host, state: vm.$.setupState };
}
beforeEach(() => {
  vi.resetAllMocks();
  window.sessionStorage.clear();
  mocks.auth.state = reactive({
    isAuthenticated: true,
    accountRevision: 0,
    profile: { id: 1 },
  });
  mocks.route.state = reactive({ params: { id: "1" }, query: {} });
  mocks.confirm.mockResolvedValue(true);
  mocks.http.get.mockImplementation((url) =>
    Promise.resolve(
      ok(
        url.includes("teaching")
          ? [
              { id: 1, title: "Course A" },
              { id: 2, title: "Course B" },
            ]
          : url.includes("ai-profile")
            ? { personaName: "Current AI" }
            : [],
      ),
    ),
  );
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
});
describe("P4 resource preparation boundaries", () => {
  it.each([403, 503, "malformed"])(
    "keeps section read failure %s distinct from an empty list and blocks uploads until retry",
    async (failure) => {
      const initial = mocks.http.get.getMockImplementation();
      mocks.http.get.mockImplementation((url, config) =>
        url.endsWith("/sections")
          ? failure === "malformed"
            ? Promise.resolve(ok(null))
            : Promise.reject({ response: { status: failure } })
          : initial(url, config),
      );
      const { state, host } = await mount(Resources);
      expect(host.querySelector(".sections-error[role=alert]")).not.toBeNull();
      expect(state.canMutate()).toBe(false);
      await state.handleUpload({
        target: { files: [new File(["x"], "blocked.pdf")], value: "x" },
      });
      expect(mocks.http.post).not.toHaveBeenCalled();
      mocks.http.get.mockImplementation(initial);
      await state.retryWorkspace();
      expect(state.sections).toEqual([]);
      expect(state.canMutate()).toBe(true);
      expect(host.querySelector(".sections-error")).toBeNull();
    },
  );
  it.each([403, "malformed"])(
    "blocks editing writes after section read failure %s and preserves the existing assignment",
    async (failure) => {
      const { state, host } = await mount(Resources);
      mocks.http.get.mockImplementation(() =>
        failure === "malformed"
          ? Promise.resolve(ok({}))
          : Promise.reject({ response: { status: failure } }),
      );
      await state.openEditDialog({
        id: 91,
        courseId: 1,
        sectionId: 11,
        url: "/files/example.pdf",
      });
      expect(state.resourceForm.sectionId).toBe(11);
      expect(
        host.querySelector(".edit-sections-error[role=alert]"),
      ).not.toBeNull();
      await state.saveResource();
      expect(mocks.http.put).not.toHaveBeenCalled();
      mocks.http.get.mockResolvedValue(
        ok([{ id: 11, title: "Existing section" }]),
      );
      await state.loadEditSections(1);
      expect(state.resourceForm.sectionId).toBe(11);
      expect(state.editSectionsError).toBe("");
    },
  );
  it("does not save an unassigned section while changed-course sections are pending or failed", async () => {
    const { state } = await mount(Resources);
    await state.openEditDialog({
      id: 91,
      courseId: 1,
      sectionId: 11,
      url: "/files/example.pdf",
    });
    const pending = deferred();
    mocks.http.get.mockReturnValue(pending.promise);
    state.resourceForm.courseId = 2;
    const changing = state.handleEditCourseChange(2);
    const saving = state.saveResource();
    expect(mocks.http.put).not.toHaveBeenCalled();
    pending.resolve(ok(null));
    await changing;
    await saving;
    await state.saveResource();
    expect(mocks.http.put).not.toHaveBeenCalled();
  });
  it("persists an account-scoped request key before posting a resource", async () => {
    const { state } = await mount(Resources);
    let requestKey;
    mocks.http.post.mockImplementation(async (_url, _form, config) => {
      requestKey = config?.headers?.["Idempotency-Key"];
      expect(requestKey).toMatch(
        /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
      );
      const journal = Array.from(
        { length: window.sessionStorage.length },
        (_, index) =>
          window.sessionStorage.getItem(window.sessionStorage.key(index)),
      ).join("\n");
      expect(journal).toContain(requestKey);
      expect(journal).toContain("RESOURCE_UPLOAD");
      expect(journal).toContain("synthetic-request.pdf");
      expect(journal).not.toContain("private-file-bytes");
      return ok({ id: 81 });
    });
    await state.handleUpload({
      target: {
        files: [new File(["private-file-bytes"], "synthetic-request.pdf")],
        value: "x",
      },
    });
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(state.uploadQueue[0].resourceId).toBe(81);
    expect(requestKey).toBeTruthy();
  });
  it("recovers a committed upload after remount by GET without posting again", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({
      target: {
        files: [new File(["a"], "synthetic-reload.pdf")],
        value: "x",
      },
    });
    const requestKey =
      mocks.http.post.mock.calls[0][2]?.headers?.["Idempotency-Key"];
    expect(requestKey).toBeTruthy();
    apps.pop().unmount();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.startsWith("/api/teaching-writes/")
            ? {
                requestKey,
                state: "COMPLETED",
                operation: "RESOURCE_UPLOAD",
                resultKind: "RESOURCE",
                resultId: 81,
              }
            : url.includes("teaching")
              ? [{ id: 1, title: "Course A" }]
              : [],
        ),
      ),
    );
    const recovered = await mount(Resources);
    expect(mocks.http.get).toHaveBeenCalledWith(
      `/api/teaching-writes/${requestKey}`,
      expect.anything(),
    );
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(recovered.state.uploadQueue).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ status: "saved", resourceId: 81 }),
      ]),
    );
    expect(recovered.state.writeUncertain).toBe(false);
  });
  it("does not POST when the upload identity cannot be persisted", async () => {
    const { state } = await mount(Resources);
    const persist = vi
      .spyOn(window.Storage.prototype, "setItem")
      .mockImplementation(() => {
        throw new Error("Synthetic storage quota");
      });
    try {
      await state.handleUpload({
        target: { files: [new File(["a"], "no-storage.pdf")], value: "x" },
      });
      expect(mocks.http.post).not.toHaveBeenCalled();
      expect(mocks.notify.error).toHaveBeenCalled();
    } finally {
      persist.mockRestore();
    }
  });
  it("keeps another account's unresolved upload out of receipt reads and UI", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({
      target: { files: [new File(["a"], "private-owner.pdf")], value: "x" },
    });
    const requestKey =
      mocks.http.post.mock.calls[0][2]?.headers?.["Idempotency-Key"];
    expect(requestKey).toBeTruthy();
    apps.pop().unmount();
    mocks.http.get.mockClear();
    mocks.auth.state.profile = { id: 2 };
    const other = await mount(Resources);
    expect(other.state.uploadQueue).toEqual([]);
    expect(
      mocks.http.get.mock.calls.some(([url]) =>
        url.startsWith("/api/teaching-writes/"),
      ),
    ).toBe(false);
    expect(other.host.textContent).not.toContain("private-owner.pdf");
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("keeps a failed receipt read durable across repeated remounts", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({
      target: { files: [new File(["a"], "receipt-failed.pdf")], value: "x" },
    });
    const requestKey =
      mocks.http.post.mock.calls[0][2]?.headers?.["Idempotency-Key"];
    expect(requestKey).toBeTruthy();
    const reads = [];
    mocks.http.get.mockImplementation((url) => {
      if (url.startsWith("/api/teaching-writes/")) {
        reads.push(url);
        return Promise.reject({ response: { status: 503 } });
      }
      return Promise.resolve(
        ok(url.includes("teaching") ? [{ id: 1, title: "Course A" }] : []),
      );
    });
    for (let attempt = 0; attempt < 2; attempt++) {
      apps.pop().unmount();
      const recovered = await mount(Resources);
      expect(recovered.state.uploadQueue).toEqual(
        expect.arrayContaining([
          expect.objectContaining({ status: "unknown", resourceId: null }),
        ]),
      );
    }
    expect(reads).toEqual([
      `/api/teaching-writes/${requestKey}`,
      `/api/teaching-writes/${requestKey}`,
    ]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("finds an unresolved upload again after leaving and returning to its course", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({
      target: { files: [new File(["a"], "original-scope.pdf")], value: "x" },
    });
    const requestKey =
      mocks.http.post.mock.calls[0][2]?.headers?.["Idempotency-Key"];
    expect(requestKey).toBeTruthy();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.startsWith("/api/teaching-writes/")
            ? {
                requestKey,
                state: "UNCONFIRMED",
                operation: null,
                resultKind: null,
                resultId: null,
              }
            : [],
        ),
      ),
    );
    state.selectedCourseId = 2;
    await flush();
    expect(state.uploadQueue).toEqual([]);
    state.selectedCourseId = 1;
    await flush();
    expect(state.uploadQueue).toEqual([
      expect.objectContaining({
        requestKey,
        courseId: 1,
        status: "unknown",
        file: null,
      }),
    ]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("retains a conflicting request key without offering ordinary file retry", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 409 } });
    await state.handleUpload({
      target: { files: [new File(["a"], "conflict.pdf")], value: "x" },
    });
    expect(state.writeUncertain).toBe(true);
    expect(state.uploadQueue[0]).toEqual(
      expect.objectContaining({
        status: "unknown",
        requestKey: expect.any(String),
        retryable: false,
        file: null,
      }),
    );
    await state.retryUpload(state.uploadQueue[0]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(mocks.notify.error).toHaveBeenCalledWith(
      "teachingWrites.errors.conflict",
    );
  });
  it("keeps a deleted upload receipt visible without recreating the resource", async () => {
    const { state, host } = await mount(Resources);
    mocks.http.post.mockResolvedValueOnce(ok({ id: 81 }));
    await state.handleUpload({
      target: { files: [new File(["a"], "deleted-resource.pdf")], value: "x" },
    });
    const requestKey = state.uploadQueue[0].requestKey;
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.startsWith("/api/teaching-writes/")
            ? {
                requestKey,
                state: "RESULT_DELETED",
                operation: "RESOURCE_UPLOAD",
                resultKind: "RESOURCE",
                resultId: 81,
              }
            : [],
        ),
      ),
    );
    await flush();
    host
      .querySelector("[data-testid=teaching-write-recovery] article button")
      .click();
    await flush();
    expect(state.uploadQueue[0]).toEqual(
      expect.objectContaining({
        requestKey,
        status: "unknown",
        receiptState: "RESULT_DELETED",
        resourceId: 81,
        retryable: false,
      }),
    );
    await state.retryUpload(state.uploadQueue[0]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(host.querySelector("[data-state=RESULT_DELETED]")).not.toBeNull();
  });
  it("loads the initial course resources once", async () => {
    const { state } = await mount(Resources);
    expect(state.selectedCourseId).toBe(1);
    expect(
      mocks.http.get.mock.calls.filter(([url]) => url === "/api/resources"),
    ).toHaveLength(1);
  });
  it("invalidates old resources immediately while the next course sections are pending", async () => {
    const { state } = await mount(Resources);
    const oldResources = deferred(),
      nextSections = deferred();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/resources" ? oldResources.promise : nextSections.promise,
    );
    const oldRead = state.loadResources();
    state.selectedCourseId = 2;
    oldResources.resolve(ok([{ id: 91, courseId: 1, fileName: "Old course" }]));
    await oldRead;
    expect(state.resources).toEqual([]);
    expect(state.resourceMetrics[0].value).toBe("--");
    expect(state.loading).toBe(true);
    mocks.http.get.mockResolvedValue(
      ok([{ id: 92, courseId: 2, fileName: "Current course" }]),
    );
    nextSections.resolve(ok([]));
    await flush();
    expect(state.resources.map((row) => row.id)).toEqual([92]);
  });
  it("ignores obsolete initialization and A-B-A section continuations", async () => {
    const firstA = deferred(),
      courseB = deferred(),
      latestA = deferred();
    let aReads = 0;
    mocks.http.get.mockImplementation((url) => {
      if (url.includes("teaching"))
        return Promise.resolve(ok([{ id: 1 }, { id: 2 }]));
      if (url === "/api/courses/1/sections")
        return (++aReads === 1 ? firstA : latestA).promise;
      if (url === "/api/courses/2/sections") return courseB.promise;
      return Promise.resolve(ok([{ id: 93, courseId: 1 }]));
    });
    const { state } = await mount(Resources);
    state.selectedCourseId = 2;
    state.selectedCourseId = 1;
    latestA.resolve(ok([{ id: 13, title: "Latest A" }]));
    await flush();
    firstA.resolve(ok([{ id: 11, title: "Old A" }]));
    courseB.resolve(ok([{ id: 12, title: "B" }]));
    await flush();
    expect(state.sections.map((row) => row.id)).toEqual([13]);
    expect(
      mocks.http.get.mock.calls.filter(([url]) => url === "/api/resources"),
    ).toHaveLength(1);
  });
  it("does not continue old account initialization after the new account has loaded", async () => {
    const previousCourses = deferred();
    mocks.http.get.mockReturnValueOnce(previousCourses.promise);
    const { state } = await mount(Resources);
    mocks.auth.state.accountRevision++;
    await flush();
    const completedReads = mocks.http.get.mock.calls.length;
    previousCourses.resolve(ok([{ id: 88, title: "Previous account course" }]));
    await flush();
    expect(state.selectedCourseId).toBe(1);
    expect(state.courses.map((row) => row.id)).toEqual([1, 2]);
    expect(mocks.http.get).toHaveBeenCalledTimes(completedReads);
  });
  it.each([403, 500])(
    "retries AI reads after a previously loaded profile refresh fails with %i",
    async (status) => {
      const { state } = await mount(Ai);
      expect(state.dirty).toBe(false);
      mocks.http.get.mockRejectedValueOnce({ response: { status } });
      await state.loadWorkspace();
      expect(state.loadError).toBe(true);
      const failedReads = mocks.http.get.mock.calls.length;
      mocks.http.get.mockResolvedValue(ok({ personaName: "Recovered AI" }));
      await state.loadWorkspace();
      expect(mocks.http.get.mock.calls.length).toBeGreaterThan(failedReads);
      expect(state.loadError).toBe(false);
      expect(state.aiForm.personaName).toBe("Recovered AI");
      expect(state.dirty).toBe(false);
    },
  );
  it("shows resource request failure as unknown and retry recovers calculated empty", async () => {
    mocks.http.get.mockImplementation((url) =>
      url === "/api/resources"
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok(url.includes("teaching") ? [{ id: 1 }] : [])),
    );
    const { state, host } = await mount(Resources);
    expect(host.querySelector("[role=alert]")).not.toBeNull();
    expect(state.resourceMetrics[0].value).toBe("--");
    mocks.http.get.mockResolvedValue(ok([]));
    await state.loadResources();
    expect(state.resourceMetrics[0].value).toBe(0);
  });
  it("keeps AI readback failure locked until a valid configuration is explicitly reviewed", async () => {
    const { state } = await mount(Ai);
    state.aiForm.personaName = "Submitted draft";
    mocks.http.put.mockResolvedValue(ok({ id: 8 }));
    mocks.http.get.mockResolvedValue(ok(null));
    await state.submitAiProfile();
    expect(state.aiReadbackFailed).toBe(true);
    await state.inspectUnknown();
    expect(state.aiWriteUncertain).toBe(true);
    expect(state.aiReadbackFailed).toBe(true);
    expect(mocks.confirm).not.toHaveBeenCalled();
    expect(state.aiForm.personaName).toBe("Submitted draft");
    mocks.http.get.mockResolvedValue(
      ok({ id: 8, personaName: "Submitted draft" }),
    );
    await state.inspectUnknown();
    expect(mocks.confirm).toHaveBeenCalledTimes(1);
    expect(state.aiWriteUncertain).toBe(false);
    expect(state.aiReadbackFailed).toBe(false);
    expect(mocks.http.put).toHaveBeenCalledTimes(1);
  });
  it("keeps upload batch course/section snapshots and rejects duplicate upload", async () => {
    const { state } = await mount(Resources);
    state.selectedCourseId = 1;
    state.selectedSectionId = 4;
    await flush();
    state.selectedSectionId = 4;
    const write = deferred();
    mocks.http.post
      .mockReturnValueOnce(write.promise)
      .mockResolvedValue(ok({ id: 9, indexingStatus: "SKIPPED" }));
    const event = {
      target: {
        files: [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")],
        value: "x",
      },
    };
    const uploading = state.handleUpload(event);
    await state.handleUpload(event);
    state.selectedSectionId = 5;
    write.resolve(ok({ id: 8, indexingStatus: "FAILED" }));
    await uploading;
    expect(mocks.http.post).toHaveBeenCalledTimes(2);
    for (const [, form] of mocks.http.post.mock.calls) {
      expect(form.get("courseId")).toBe("1");
      expect(form.get("sectionId")).toBe("4");
    }
    expect(mocks.notify.warning).toHaveBeenCalled();
  });
  it("retains saved IDs and retries only the explicitly failed file", async () => {
    const { state } = await mount(Resources);
    const files = [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")];
    state.selectedSectionId = 4;
    mocks.http.post
      .mockResolvedValueOnce(ok({ id: 81, indexingStatus: "FAILED" }))
      .mockRejectedValueOnce({ response: { status: 422 } })
      .mockResolvedValueOnce(ok({ id: 82 }));
    await state.handleUpload({ target: { files, value: "x" } });
    expect(
      state.uploadQueue.map(({ status, resourceId }) => [status, resourceId]),
    ).toEqual([
      ["saved", 81],
      ["failed", null],
    ]);
    const failed = state.uploadQueue[1];
    expect(failed.file).toBe(files[1]);
    state.selectedSectionId = 5;
    await state.retryUpload(failed);
    expect(
      mocks.http.post.mock.calls.map(([, form]) => form.get("file").name),
    ).toEqual(["one.pdf", "two.pdf", "two.pdf"]);
    expect(mocks.http.post.mock.calls[2][1].get("sectionId")).toBe("4");
    expect(
      state.uploadQueue.map(({ status, resourceId }) => [status, resourceId]),
    ).toEqual([
      ["saved", 81],
      ["saved", 82],
    ]);
    await state.retryUpload(state.uploadQueue[0]);
    await state.handleUpload({ target: { files, value: "x" } });
    expect(mocks.http.post).toHaveBeenCalledTimes(3);
  });
  it("locks repeated retries while preserving successful IDs after a readback failure", async () => {
    const { state } = await mount(Resources);
    mocks.http.post
      .mockResolvedValueOnce(ok({ id: 81 }))
      .mockRejectedValueOnce({ response: { status: 403 } });
    mocks.http.get.mockRejectedValue({ response: { status: 503 } });
    await state.handleUpload({
      target: {
        files: [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")],
        value: "x",
      },
    });
    expect(state.loadError).toBeTruthy();
    expect(state.uploadQueue[0].resourceId).toBe(81);
    const retry = deferred();
    mocks.http.post.mockReturnValueOnce(retry.promise);
    const pendingRetry = state.retryUpload(state.uploadQueue[1]);
    await state.retryUpload(state.uploadQueue[1]);
    expect(mocks.http.post).toHaveBeenCalledTimes(3);
    retry.resolve(ok({ id: 82 }));
    await pendingRetry;
    expect(state.uploadQueue[1].resourceId).toBe(82);
  });
  it("asks before uploading distinct files with identical metadata and respects cancellation", async () => {
    const { state } = await mount(Resources);
    const options = { type: "application/pdf", lastModified: 1 };
    const first = new File(["a"], "same.pdf", options);
    const second = new File(["b"], "same.pdf", options);
    mocks.http.post.mockResolvedValueOnce(ok({ id: 81 }));
    await state.handleUpload({ target: { files: [first], value: "x" } });
    mocks.confirm.mockRejectedValueOnce("cancel");
    await state.handleUpload({ target: { files: [second], value: "x" } });
    expect(mocks.confirm).toHaveBeenCalledTimes(1);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(state.uploadQueue).toHaveLength(1);
    mocks.http.post.mockResolvedValueOnce(ok({ id: 82 }));
    await state.handleUpload({ target: { files: [second], value: "x" } });
    expect(mocks.http.post).toHaveBeenCalledTimes(2);
    expect(mocks.http.post.mock.calls[1][1].get("file")).toBe(second);
    expect(state.uploadQueue.map((entry) => entry.resourceId)).toEqual([
      81, 82,
    ]);
    await state.handleUpload({
      target: { files: [first, second], value: "x" },
    });
    expect(mocks.http.post).toHaveBeenCalledTimes(2);
    expect(mocks.confirm).toHaveBeenCalledTimes(2);
  });
  it("can explicitly keep both different files with matching metadata in one batch", async () => {
    const { state } = await mount(Resources);
    mocks.http.post
      .mockResolvedValueOnce(ok({ id: 81 }))
      .mockResolvedValueOnce(ok({ id: 82 }));
    const files = ["a", "b"].map(
      (content) => new File([content], "same.pdf", { lastModified: 1 }),
    );
    await state.handleUpload({ target: { files, value: "x" } });
    expect(mocks.confirm).toHaveBeenCalledTimes(1);
    expect(
      mocks.http.post.mock.calls.map(([, form]) => form.get("file")),
    ).toEqual(files);
  });
  it("refuses a new File matching an unknown write even after readback review", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    const file = () => new File(["a"], "same.pdf", { lastModified: 1 });
    await state.handleUpload({ target: { files: [file()], value: "x" } });
    await state.inspectUnknown();
    mocks.confirm.mockClear();
    await state.handleUpload({ target: { files: [file()], value: "x" } });
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(mocks.confirm).not.toHaveBeenCalled();
    expect(mocks.notify.warning).toHaveBeenCalledWith(
      "teach.resourcePreparation.duplicateUnknown",
    );
  });
  it.each(["course", "account", "unmount"])(
    "ignores a late duplicate confirmation after %s changes",
    async (change) => {
      const { state } = await mount(Resources);
      const file = () => new File(["a"], "same.pdf", { lastModified: 1 });
      mocks.http.post.mockResolvedValueOnce(ok({ id: 81 }));
      await state.handleUpload({ target: { files: [file()], value: "x" } });
      const confirmation = deferred();
      mocks.confirm.mockReturnValueOnce(confirmation.promise);
      const selection = state.handleUpload({
        target: { files: [file()], value: "x" },
      });
      expect(state.uploading).toBe(true);
      await state.handleUpload({ target: { files: [file()], value: "x" } });
      expect(mocks.confirm).toHaveBeenCalledTimes(1);
      if (change === "course") state.selectedCourseId = 2;
      else if (change === "account") {
        mocks.auth.state.profile = { id: 2 };
        mocks.auth.state.accountRevision++;
      } else apps.pop().unmount();
      confirmation.resolve(true);
      await selection;
      expect(mocks.http.post).toHaveBeenCalledTimes(1);
      expect(state.uploadQueue).toHaveLength(0);
      expect(state.uploading).toBe(false);
    },
  );
  it("never retries an unknown result after review and only sends an untouched pending file", async () => {
    const { state } = await mount(Resources);
    const files = [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")];
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({ target: { files, value: "x" } });
    expect(state.uploadQueue.map((entry) => entry.status)).toEqual([
      "unknown",
      "pending",
    ]);
    await state.retryUpload(state.uploadQueue[0]);
    await state.resumeUpload(state.uploadQueue[1]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    await state.inspectUnknown();
    await state.retryUpload(state.uploadQueue[0]);
    await state.handleUpload({ target: { files, value: "x" } });
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    mocks.http.post.mockResolvedValueOnce(ok({ id: 82 }));
    await state.resumeUpload(state.uploadQueue[1]);
    expect(
      mocks.http.post.mock.calls.map(([, form]) => form.get("file").name),
    ).toEqual(["one.pdf", "two.pdf"]);
    expect(state.uploadQueue[0].status).toBe("unknown");
  });
  it("clears file references on course changes and isolates a late response from the new upload lock", async () => {
    const { state } = await mount(Resources);
    const oldWrite = deferred(),
      newWrite = deferred();
    mocks.http.post
      .mockReturnValueOnce(oldWrite.promise)
      .mockReturnValueOnce(newWrite.promise);
    const oldUpload = state.handleUpload({
      target: {
        files: [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")],
        value: "x",
      },
    });
    const oldEntries = [...state.uploadQueue];
    state.selectedCourseId = 2;
    expect(state.uploadQueue).toEqual([]);
    expect(mocks.http.post.mock.calls[0][2].signal.aborted).toBe(true);
    expect(oldEntries.every((entry) => entry.file === null)).toBe(true);
    expect(state.uploading).toBe(false);
    await flush(); // New course metadata must settle before another upload is allowed.
    const newUpload = state.handleUpload({
      target: { files: [new File(["c"], "three.pdf")], value: "x" },
    });
    oldWrite.resolve(ok({ id: 81 }));
    await oldUpload;
    expect(state.uploading).toBe(true);
    expect(state.uploadQueue[0].name).toBe("three.pdf");
    expect(mocks.notify.success).not.toHaveBeenCalled();
    newWrite.resolve(ok({ id: 83 }));
    await newUpload;
    expect(
      mocks.http.post.mock.calls.map(([, form]) => form.get("courseId")),
    ).toEqual(["1", "2"]);
    expect(state.uploadQueue[0].resourceId).toBe(83);
  });
  it.each(["account", "unmount"])(
    "releases queued files and locks on %s, ignoring late success",
    async (scopeChange) => {
      const { state } = await mount(Resources);
      const write = deferred();
      mocks.http.post.mockReturnValueOnce(write.promise);
      const upload = state.handleUpload({
        target: {
          files: [new File(["a"], "one.pdf"), new File(["b"], "two.pdf")],
          value: "x",
        },
      });
      const entries = [...state.uploadQueue];
      if (scopeChange === "account") mocks.auth.state.accountRevision++;
      else apps.pop().unmount();
      expect(state.uploadQueue).toEqual([]);
      expect(state.uploading).toBe(false);
      expect(mocks.http.post.mock.calls[0][2].signal.aborted).toBe(true);
      expect(entries.every((entry) => entry.file === null)).toBe(true);
      write.resolve(ok({ id: 81 }));
      await upload;
      expect(mocks.http.post).toHaveBeenCalledTimes(1);
      expect(mocks.notify.success).not.toHaveBeenCalled();
    },
  );
  it("guards a retained failed upload on navigation and rejects retry of local validation failures", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 422 } });
    await state.handleUpload({
      target: { files: [new File(["a"], "one.pdf")], value: "x" },
    });
    mocks.confirm.mockRejectedValueOnce("cancel");
    expect(await mocks.guards.leave()).toBe(false);
    await state.handleUpload({
      target: { files: [new File(["a"], "bad.exe")], value: "x" },
    });
    await state.retryUpload(state.uploadQueue[1]);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("locks an unconfirmed upload and does not invent a successful card", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValue({ response: { status: 502 } });
    const event = {
      target: { files: [new File(["a"], "one.pdf")], value: "x" },
    };
    await state.handleUpload(event);
    expect(state.writeUncertain).toBe(true);
    expect(state.resources).toHaveLength(0);
    await state.handleUpload(event);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    expect(state.uploadQueue[0].status).toBe("unknown");
  });
  it("validates type/size and blocks duplicate reindex without setting READY locally", async () => {
    const { state } = await mount(Resources);
    await state.handleUpload({
      target: { files: [new File(["x"], "bad.exe")], value: "x" },
    });
    expect(mocks.http.post).not.toHaveBeenCalled();
    const huge = new File(["x"], "huge.pdf");
    Object.defineProperty(huge, "size", { value: 201 * 1024 * 1024 });
    await state.handleUpload({ target: { files: [huge], value: "x" } });
    expect(mocks.http.post).not.toHaveBeenCalled();
    const write = deferred();
    mocks.http.post.mockReturnValue(write.promise);
    const item = { id: 5, knowledgeStatus: "FAILED" };
    const a = state.reindexKnowledge(item);
    const b = state.reindexKnowledge(item);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    write.resolve(ok(null));
    await Promise.all([a, b]);
    expect(item.knowledgeStatus).toBe("FAILED");
  });
  it("retains transcript drafts on 503, guards route departure, and clears on account change", async () => {
    const { state } = await mount(Resources);
    state.openTranscriptDialog({ id: 5, displayName: "Video" });
    state.transcriptForm.content = "Private transcript";
    mocks.http.post.mockRejectedValue({ response: { status: 503 } });
    await state.submitTranscript();
    expect(state.transcriptForm.content).toBe("Private transcript");
    expect(state.writeUncertain).toBe(true);
    mocks.confirm.mockRejectedValue("cancel");
    expect(await mocks.guards.leave()).toBe(false);
    mocks.auth.state.accountRevision++;
    await flush();
    expect(state.transcriptForm.content).toBe("");
    expect(state.writeUncertain).toBe(false);
  });
  it("ignores late asset filters and distinguishes null chunks from calculated zero", async () => {
    const { state } = await mount(Assets);
    const old = deferred();
    mocks.http.get
      .mockReturnValueOnce(old.promise)
      .mockResolvedValue(
        ok([{ id: 2, title: "Course B asset", chunkCount: null }]),
      );
    state.selectedCourseId = 1;
    await nextTick();
    state.selectedCourseId = 2;
    await flush();
    old.resolve(ok([{ id: 1, title: "Old A", chunkCount: 4 }]));
    await flush();
    expect(state.assets[0].id).toBe(2);
    expect(state.totalChunks).toBe("--");
    mocks.auth.state.isAuthenticated = false;
    await flush();
    expect(state.assets).toHaveLength(0);
  });
  it("snapshots the AI course, keeps unknown save drafts and requires manual confirmation", async () => {
    const { state } = await mount(Ai);
    state.aiForm.personaName = "Draft AI";
    mocks.http.put.mockRejectedValue({ response: { status: 502 } });
    await state.submitAiProfile();
    expect(state.aiWriteUncertain).toBe(true);
    expect(state.aiForm.personaName).toBe("Draft AI");
    await state.submitAiProfile();
    expect(mocks.http.put).toHaveBeenCalledTimes(1);
    mocks.confirm.mockRejectedValue("cancel");
    expect(await mocks.guards.leave()).toBe(false);
    mocks.route.state.params.id = "2";
    await flush();
    expect(state.course.id).toBe(2);
    expect(state.aiWriteUncertain).toBe(false);
  });
  it("keeps course-list rejection distinct from a successful empty resources read", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.includes("teaching")
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok([])),
    );
    const { state, host } = await mount(Resources);
    expect(state.coursesError).toBeTruthy();
    expect(state.resourceMetrics[0].value).toBe("--");
    expect(host.querySelector("[role=alert]")).not.toBeNull();
    await state.handleUpload({
      target: { files: [new File(["x"], "synthetic.pdf")], value: "x" },
    });
    expect(mocks.http.post).not.toHaveBeenCalled();
  });
  it("ignores a late upload success after switching accounts", async () => {
    const { state } = await mount(Resources);
    const write = deferred();
    mocks.http.post.mockReturnValueOnce(write.promise);
    const uploading = state.handleUpload({
      target: { files: [new File(["x"], "synthetic.pdf")], value: "x" },
    });
    mocks.auth.state.profile = { id: 2 };
    mocks.auth.state.accountRevision++;
    await flush();
    write.resolve(ok({ id: 44, indexingStatus: "READY" }));
    await uploading;
    expect(state.uploadQueue).toEqual([]);
    expect(state.resources).toEqual([]);
    expect(mocks.notify.success).not.toHaveBeenCalled();
  });
  it("does not unlock an unknown upload before manual review confirmation", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValueOnce({ response: { status: 502 } });
    await state.handleUpload({
      target: { files: [new File(["x"], "synthetic.pdf")], value: "x" },
    });
    mocks.confirm.mockRejectedValueOnce("cancel");
    await state.inspectUnknown();
    expect(state.writeUncertain).toBe(true);
    mocks.confirm.mockResolvedValueOnce(true);
    await state.inspectUnknown();
    expect(state.writeUncertain).toBe(false);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("does not let an old review confirmation unlock the next course's unknown upload", async () => {
    const { state } = await mount(Resources);
    mocks.http.post.mockRejectedValue({ response: { status: 502 } });
    const event = {
      target: { files: [new File(["x"], "synthetic.pdf")], value: "x" },
    };
    await state.handleUpload(event);
    const confirmation = deferred();
    mocks.confirm.mockReturnValueOnce(confirmation.promise);
    const oldReview = state.inspectUnknown();
    await flush();
    state.selectedCourseId = 2;
    await flush();
    await state.handleUpload(event);
    expect(state.writeUncertain).toBe(true);
    confirmation.resolve(true);
    await oldReview;
    expect(state.writeUncertain).toBe(true);
    expect(state.uploadQueue[0].status).toBe("unknown");
  });
  it.each([
    null,
    { id: 0 },
    { id: -1 },
    { id: 1.2 },
    { id: true },
    { id: "bad" },
  ])(
    "treats an absent or invalid upload ID as unknown: %j",
    async (payload) => {
      const { state } = await mount(Resources);
      mocks.http.post.mockResolvedValueOnce(ok(payload));
      await state.handleUpload({
        target: { files: [new File(["x"], "synthetic.pdf")], value: "x" },
      });
      expect(state.writeUncertain).toBe(true);
      expect(state.uploadQueue[0].status).toBe("unknown");
      expect(mocks.notify.success).not.toHaveBeenCalled();
    },
  );
  it("preserves an asset course-list failure after the assets query succeeds", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.includes("teaching")
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok([])),
    );
    const { state, host } = await mount(Assets);
    expect(state.coursesError).toBeTruthy();
    expect(state.metricsKnown).toBe(false);
    expect(host.querySelector("[role=alert]")).not.toBeNull();
  });

  it.each([{ status: 403 }, { status: 200, data: { code: 403 } }])(
    "keeps AI configuration permission failures out of the editable defaults: %j",
    async (response) => {
      mocks.http.get.mockImplementation((url) =>
        url.includes("ai-profile")
          ? Promise.reject({ response })
          : Promise.resolve(ok([{ id: 1, title: "Course A" }])),
      );
      const { state, host } = await mount(Ai);
      expect(state.loadError).toBe(true);
      expect(state.loadErrorMessage).toBe(
        "teach.resourcePreparation.forbidden",
      );
      expect(host.querySelector(".hero-summary")).toBeNull();
      expect(host.querySelector(".ai-edit-boundary")).toBeNull();
    },
  );
});
