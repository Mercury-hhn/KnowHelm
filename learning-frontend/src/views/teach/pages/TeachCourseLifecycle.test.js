import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
const flushPromises = async () => {
  for (let i = 0; i < 15; i++) await Promise.resolve();
  await nextTick();
};
import Courses from "./TeachCoursesPage.vue";
import Sections from "./TeachCourseSectionsPage.vue";
import Classes from "./TeachClassesPage.vue";
const state = vi.hoisted(() => ({ auth: null, route: null, confirm: vi.fn() }));
vi.mock("element-plus", () => ({
  ElMessageBox: { confirm: (...args) => state.confirm(...args) },
  ElMessage: { success: vi.fn(), error: vi.fn() },
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("vue-router", () => ({
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
  useRoute: () => state.route,
  useRouter: () => ({ push: vi.fn() }),
}));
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
  confirmAction: vi.fn().mockResolvedValue(true),
}));
import http from "@/api/http";
import { ElMessage } from "element-plus";
import { confirmAction } from "@/utils/notify";
const deferred = () => {
  let resolve;
  const promise = new Promise((r) => {
    resolve = r;
  });
  return { promise, resolve };
};
const mount = (component) => {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(component);
  const slots = { template: "<div><slot/><slot name='footer'/></div>" };
  for (const name of ["ElDialog", "ElForm", "ElFormItem"])
    app.component(name, slots);
  for (const name of [
    "ElInput",
    "ElInputNumber",
    "ElButton",
    "ElSelect",
    "ElOption",
    "ElDropdown",
    "ElDropdownMenu",
    "ElDropdownItem",
    "ElTable",
    "ElTableColumn",
  ])
    app.component(name, { template: "<div/>" });
  app.directive("loading", {});
  app.mount(host);
  return {
    vm: app._instance.setupState,
    unmount: () => {
      app.unmount();
      host.remove();
    },
  };
};

describe("teacher course, section and class account lifecycle", () => {
  afterEach(() => vi.unstubAllGlobals());
  beforeEach(() => {
    window.sessionStorage.clear();
    vi.clearAllMocks();
    state.confirm.mockResolvedValue(true);
    state.auth = reactive({
      accountRevision: 1,
      profile: { id: 1 },
      isAuthenticated: true,
    });
    state.route = reactive({
      params: { id: "1" },
      path: "/teach/courses/1/sections",
    });
    http.get.mockImplementation((url) =>
      Promise.resolve({
        data: {
          data: url.includes("/sections")
            ? [{ id: 10, title: "A" }]
            : url.includes("classes")
              ? [{ id: 1, name: "Class A" }]
              : [
                  { id: 1, title: "A", status: 1 },
                  { id: 2, title: "B", status: 1 },
                ],
        },
      }),
    );
  });
  it("clears course form and ignores a save response from the prior account", async () => {
    const w = mount(Courses);
    await flushPromises();
    w.vm.openCourseDialog();
    w.vm.courseForm.title = "private draft";
    const save = deferred();
    http.post.mockReturnValueOnce(save.promise);
    const pending = w.vm.submitCourse();
    state.auth.accountRevision++;
    expect(w.vm.showCreateDialog).toBe(false);
    expect(w.vm.courseForm.title).toBe("");
    w.vm.openCourseDialog();
    w.vm.courseForm.title = "new account draft";
    save.resolve({ data: { data: { id: 3 } } });
    await pending;
    expect(w.vm.showCreateDialog).toBe(true);
    expect(w.vm.courseForm.title).toBe("new account draft");
    w.unmount();
  });
  it("reloads a reused section route and ignores the previous course response", async () => {
    const old = deferred();
    http.get.mockImplementation((url) =>
      url === "/api/courses/1/sections"
        ? old.promise
        : Promise.resolve({
            data: {
              data: url.includes("/sections")
                ? [{ id: 20, title: "B" }]
                : [
                    { id: 1, title: "A" },
                    { id: 2, title: "B" },
                  ],
            },
          }),
    );
    const w = mount(Sections);
    await flushPromises();
    state.route.params.id = "2";
    await flushPromises();
    expect(w.vm.course.id).toBe(2);
    expect(w.vm.sections[0].id).toBe(20);
    old.resolve({ data: { data: [{ id: 10, title: "A" }] } });
    await flushPromises();
    expect(w.vm.course.id).toBe(2);
    expect(w.vm.sections[0].id).toBe(20);
    w.unmount();
  });
  it("retains section input after an explicit server rejection", async () => {
    const w = mount(Sections);
    await flushPromises();
    w.vm.openSectionForm();
    w.vm.sectionForm.title = "Keep my draft";
    http.post.mockRejectedValueOnce({
      response: { status: 403, data: { msg: "denied" } },
    });
    await w.vm.submitSection();
    expect(w.vm.showSectionDialog).toBe(true);
    expect(w.vm.sectionForm.title).toBe("Keep my draft");
    w.unmount();
  });
  it("ignores member data from a previously selected class", async () => {
    const old = deferred();
    http.get.mockImplementation((url) =>
      url.includes("/1/members")
        ? old.promise
        : Promise.resolve({
            data: { data: url.includes("/2/members") ? [{ id: 22 }] : [] },
          }),
    );
    const w = mount(Classes);
    await flushPromises();
    const pending = w.vm.openMembersDialog(1);
    await w.vm.openMembersDialog(2);
    old.resolve({ data: { data: [{ id: 11 }] } });
    await pending;
    expect(w.vm.memberClassId).toBe(2);
    expect(w.vm.members[0].id).toBe(22);
    w.unmount();
  });
  it("clears class member data synchronously on account change", async () => {
    const w = mount(Classes);
    await flushPromises();
    w.vm.members = [{ id: 11 }];
    w.vm.showMembersDialog = true;
    state.auth.accountRevision++;
    expect(w.vm.members).toEqual([]);
    expect(w.vm.showMembersDialog).toBe(false);
    expect(w.vm.memberClassId).toBe(null);
    w.unmount();
  });
  it("does not let an old discard confirmation close a new account class draft", async () => {
    const w = mount(Classes);
    await flushPromises();
    w.vm.openCreateDialog();
    w.vm.classForm.name = "old draft";
    const dialog = deferred();
    confirmAction.mockReturnValueOnce(dialog.promise);
    const pending = w.vm.requestCloseClassDialog();
    state.auth.accountRevision++;
    w.vm.openCreateDialog();
    w.vm.classForm.name = "new draft";
    dialog.resolve(true);
    await pending;
    expect(w.vm.showCreateDialog).toBe(true);
    expect(w.vm.classForm.name).toBe("new draft");
    w.unmount();
  });
  it("shows a class list failure instead of an empty-success state", async () => {
    http.get.mockRejectedValueOnce(new Error("offline"));
    const w = mount(Classes);
    await flushPromises();
    expect(w.vm.loadError).toBe(true);
    expect(w.vm.classes).toEqual([]);
    expect(w.vm.loading).toBe(false);
    w.unmount();
  });
  for (const [Page, create, form, submit] of [
    [Courses, "openCourseDialog", "courseForm", "submitCourse"],
    [Sections, "openSectionForm", "sectionForm", "submitSection"],
    [Classes, "openCreateDialog", "classForm", "saveClass"],
  ]) {
    it(`locks unknown ${form} writes, performs readback and preserves input`, async () => {
      const w = mount(Page);
      await flushPromises();
      w.vm[create]();
      w.vm[form][form === "classForm" ? "name" : "title"] = "Unconfirmed draft";
      http.post.mockRejectedValueOnce({
        response: { status: 200, data: { code: 503, msg: "lost outcome" } },
      });
      const reads = http.get.mock.calls.length;
      await w.vm[submit]();
      expect(w.vm.saveUnknown).toBe(true);
      expect(w.vm[form][form === "classForm" ? "name" : "title"]).toBe(
        "Unconfirmed draft",
      );
      expect(http.get.mock.calls.length).toBeGreaterThan(reads);
      await w.vm[submit]();
      expect(http.post).toHaveBeenCalledTimes(1);
      w.unmount();
    });
  }
  it("retains the new class member draft when an old add returns", async () => {
    const w = mount(Classes);
    await flushPromises();
    await w.vm.openMembersDialog(1);
    w.vm.memberForm.userId = "11";
    const old = deferred();
    http.post.mockReturnValueOnce(old.promise);
    const pending = w.vm.addMember();
    await w.vm.openMembersDialog(2);
    w.vm.memberForm.userId = "22";
    old.resolve({ data: { data: {} } });
    await pending;
    expect(w.vm.memberForm.userId).toBe("22");
    w.unmount();
  });
  it("keeps member loading failure distinct from an empty list", async () => {
    const w = mount(Classes);
    await flushPromises();
    http.get.mockRejectedValueOnce({
      response: { status: 403, data: { msg: "denied" } },
    });
    await w.vm.openMembersDialog(1);
    expect(w.vm.membersError).toBe(true);
    w.vm.memberForm.userId = "11";
    await w.vm.addMember();
    expect(http.post).not.toHaveBeenCalled();
    w.unmount();
  });
  it("blocks navigation during an active section save and confirms dirty drafts", async () => {
    const w = mount(Sections);
    await flushPromises();
    w.vm.openSectionForm();
    w.vm.sectionForm.title = "Private draft";
    confirmAction.mockResolvedValueOnce(false);
    expect(await w.vm.allowNavigation()).toBe(false);
    w.vm.sectionSaving = true;
    expect(await w.vm.allowNavigation()).toBe(false);
    w.unmount();
  });
  it("filters all authorized courses before paging and resets/clamps the page", async () => {
    http.get.mockResolvedValue({
      data: {
        data: Array.from({ length: 23 }, (_, i) => ({
          id: i + 1,
          title: `Course ${String(i + 1).padStart(2, "0")}`,
          status: i < 15 ? 1 : 0,
        })),
      },
    });
    const w = mount(Courses);
    await flushPromises();
    expect(w.vm.pagedCourses).toHaveLength(10);
    expect(w.vm.pageCount).toBe(3);
    w.vm.currentPage = 3;
    expect(w.vm.pagedCourses).toHaveLength(3);
    w.vm.searchQuery = "23";
    expect(w.vm.currentPage).toBe(1);
    expect(w.vm.pagedCourses[0].id).toBe(23);
    w.vm.clearFilters();
    w.vm.currentPage = 3;
    w.vm.statusFilter = "ACTIVE";
    expect(w.vm.currentPage).toBe(1);
    expect(w.vm.pageCount).toBe(2);
    w.vm.currentPage = 2;
    w.vm.courses = [{ id: 1, title: "Only", status: "ACTIVE" }];
    await flushPromises();
    expect(w.vm.currentPage).toBe(1);
    w.unmount();
  });
  it("keeps the latest A result after A to B to A with the first A still pending", async () => {
    const firstA = deferred();
    let calls = 0;
    http.get.mockImplementation((url) => {
      if (url === "/api/courses/1/sections")
        return ++calls === 1
          ? firstA.promise
          : Promise.resolve({
              data: { data: [{ id: 12, title: "Latest A" }] },
            });
      return Promise.resolve({
        data: {
          data: url.includes("/sections")
            ? [{ id: 20, title: "B" }]
            : [
                { id: 1, title: "A" },
                { id: 2, title: "B" },
              ],
        },
      });
    });
    const w = mount(Sections);
    await flushPromises();
    state.route.params.id = "2";
    await flushPromises();
    expect(w.vm.sections[0].title).toBe("B");
    state.route.params.id = "1";
    await flushPromises();
    expect(w.vm.sections[0].title).toBe("Latest A");
    firstA.resolve({ data: { data: [{ id: 11, title: "Old A" }] } });
    await flushPromises();
    expect(w.vm.course.id).toBe(1);
    expect(w.vm.sections[0].title).toBe("Latest A");
    w.unmount();
  });

  it("prevents duplicate clones and locks unknown clone outcomes after authorized readback", async () => {
    const w = mount(Courses);
    await flushPromises();
    const reply = deferred();
    http.post.mockReturnValueOnce(reply.promise);
    const first = w.vm.cloneCourseAction({ id: 1, title: "A" });
    await flushPromises();
    await w.vm.cloneCourseAction({ id: 1, title: "A" });
    expect(http.post).toHaveBeenCalledTimes(1);
    reply.resolve({ data: { data: null } });
    await first;
    expect(w.vm.cloneUnknown).toBe(true);
    expect(w.vm.cloneBusy).toBe(false);
    await w.vm.cloneCourseAction({ id: 1, title: "A" });
    expect(http.post).toHaveBeenCalledTimes(1);
    w.unmount();
  });

  for (const [Page, create, form, submit, field] of [
    [Classes, "openCreateDialog", "classForm", "saveClass", "name"],
    [Sections, "openSectionForm", "sectionForm", "submitSection", "title"],
  ]) {
    it(`does not reopen or repeat confirmed ${form} creation after list refresh failure`, async () => {
      const w = mount(Page);
      await flushPromises();
      w.vm[create]();
      w.vm[form][field] = "Confirmed creation";
      http.post.mockResolvedValueOnce({
        data: {
          data: {
            id: 33,
            courseId: 1,
            name: "Confirmed creation",
            title: "Confirmed creation",
            sort: 2,
          },
        },
      });
      const refreshError = {
        response: { status: 500, data: { msg: "list unavailable" } },
      };
      http.get.mockRejectedValue(refreshError);

      await w.vm[submit]();

      expect(w.vm.saveUnknown).toBe(false);
      expect(
        w.vm[Page === Classes ? "showCreateDialog" : "showSectionDialog"],
      ).toBe(false);
      expect(w.vm[form][field]).toBe("");
      expect(refreshError.writeOutcomeUnknown).toBeUndefined();
      if (Page === Classes) expect(w.vm.loadError).toBe(true);
      else expect(w.vm.sections.map((section) => section.id)).toEqual([10, 33]);
      await w.vm[submit]();
      expect(http.post).toHaveBeenCalledTimes(1);
      w.unmount();
    });
  }

  it("returns the confirmed clone and exposes list failure without an unknown-write lock", async () => {
    const w = mount(Courses);
    await flushPromises();
    const created = { id: 34, title: "A copy" };
    http.post.mockResolvedValueOnce({ data: { data: created } });
    const refreshError = {
      response: { status: 500, data: { msg: "list unavailable" } },
    };
    http.get.mockRejectedValue(refreshError);

    expect(await w.vm.cloneCourseAction({ id: 1, title: "A" })).toEqual(
      created,
    );

    expect(w.vm.cloneUnknown).toBe(false);
    expect(w.vm.cloneBusy).toBe(false);
    expect(w.vm.loadError).toBe(true);
    await w.vm.loadData();
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(refreshError.writeOutcomeUnknown).toBeUndefined();
    w.unmount();
  });
  it("keeps a confirmed cover-course save distinct from a later list failure", async () => {
    vi.stubGlobal(
      "URL",
      class extends URL {
        static createObjectURL = vi.fn(() => "blob:synthetic-cover");
        static revokeObjectURL = vi.fn();
      },
    );
    const w = mount(Courses);
    await flushPromises();
    w.vm.openCourseDialog();
    w.vm.courseForm.title = "Confirmed cover course";
    w.vm.coverFile = new File(["synthetic"], "cover.png", {
      type: "image/png",
    });
    http.request.mockResolvedValueOnce({
      data: { data: { id: 35, cover: "/files/owned-cover.png" } },
    });
    http.get.mockRejectedValue({ response: { status: 500 } });

    await w.vm.submitCourse();

    expect(w.vm.saveUnknown).toBe(false);
    expect(w.vm.showCreateDialog).toBe(false);
    expect(w.vm.loadError).toBe(true);
    await w.vm.submitCourse();
    expect(http.request).toHaveBeenCalledTimes(1);
    expect(http.post).not.toHaveBeenCalled();
    w.unmount();
  });
  it("reports clone recovery-storage failure without sending a POST", async () => {
    const w = mount(Courses);
    await flushPromises();
    const spy = vi
      .spyOn(window.Storage.prototype, "setItem")
      .mockImplementationOnce(() => {
        throw new Error("synthetic quota failure");
      });
    await w.vm.cloneCourseAction({ id: 1, title: "A" });
    expect(http.post).not.toHaveBeenCalled();
    expect(ElMessage.error).toHaveBeenCalledWith(
      "teachingWrites.errors.storage",
    );
    expect(w.vm.cloneUnknown).toBe(false);
    expect(w.vm.cloneBusy).toBe(false);
    spy.mockRestore();
    w.unmount();
  });
});
