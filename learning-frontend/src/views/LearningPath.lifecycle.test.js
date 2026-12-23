/* eslint-disable vue/one-component-per-file, vue/require-prop-types */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import LearningPath from "./LearningPath.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), patch: vi.fn() },
  auth: {},
  confirm: vi.fn(),
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("@/utils/notify", () => ({ confirmAction: mocks.confirm }));
vi.mock("vue-router", () => ({
  useRoute: () => ({ query: {} }),
  useRouter: () => ({ push: vi.fn() }),
  onBeforeRouteLeave: (fn) => {
    mocks.leave = fn;
  },
  onBeforeRouteUpdate: vi.fn(),
}));
vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: { template: "<div />" },
}));
vi.mock("@/components/student/StudentMetricRail.vue", () => ({
  default: { template: "<div />" },
}));
let app, host, raw, paths;
const ok = (data) => ({ data: { code: 0, data } });
const clone = (value) => JSON.parse(JSON.stringify(value));
const defer = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let i = 0; i < 18; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const node = (id, title, minutes = 27) => ({
  sectionId: id,
  knowledgePointId: null,
  title,
  type: "section",
  difficulty: 4,
  estimatedMinutes: minutes,
  completed: false,
});
const normalGet = async (url) => {
  if (url === "/api/enrollments")
    return ok([
      { id: 7, title: "Course A" },
      { id: 8, title: "Course B" },
    ]);
  if (url === "/api/learning-paths/my")
    return ok([
      { id: 17, courseId: 7 },
      { id: 18, courseId: 8 },
    ]);
  if (url.startsWith("/api/learn/mastery/")) return ok(null);
  if (url.startsWith("/api/learning-paths/course/"))
    return ok(clone(paths[Number(url.split("/").pop())]));
  if (url === "/api/learning-paths/17")
    return ok({ path: { id: 17, courseId: 7, pathData: JSON.stringify(raw) } });
  if (url.startsWith("/api/courses/"))
    return ok({
      sections: [
        { id: 71, title: "First" },
        { id: 72, title: "Second" },
        { id: 73, title: "Third" },
      ],
    });
  throw new Error("Unexpected URL: " + url);
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(LearningPath);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.component("ElSelect", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template:
      '<select :value="modelValue" :disabled="disabled" @change="$emit(\'update:modelValue\', Number($event.target.value))"><slot /></select>',
  });
  app.component("ElOption", {
    props: ["value", "label"],
    template: '<option :value="value">{{ label }}</option>',
  });
  app.component("ElProgress", {
    props: ["percentage"],
    template: "<div data-progress>{{ percentage }}</div>",
  });
  app.component("RouterLink", { template: "<a><slot /></a>" });
  app.mount(host);
  await flush();
};
const button = (key) =>
  [...host.querySelectorAll("button")].find((el) =>
    el.textContent.includes(key),
  );
const click = async (key) => {
  const el = button(key);
  expect(el).toBeTruthy();
  el.click();
  await flush();
};
const change = async (id) => {
  const el = host.querySelector("select");
  el.value = String(id);
  el.dispatchEvent(new window.Event("change", { bubbles: true }));
  await flush();
};
const edit = async () => {
  await click("editor.editPath");
  expect(host.querySelectorAll(".edit-node")).toHaveLength(2);
};
const reorder = async () => {
  host.querySelectorAll(".edit-node .icon-btn")[1].click();
  await flush();
};
beforeEach(() => {
  vi.clearAllMocks();
  vi.spyOn(console, "warn").mockImplementation(() => {});
  mocks.auth.state = reactive({
    token: "synthetic",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
  });
  mocks.confirm.mockResolvedValue(true);
  raw = [node(71, "First"), node(72, "Second", 0)];
  paths = {
    7: {
      id: 17,
      courseId: 7,
      progressPercent: 0,
      path: raw.map((n) => ({
        id: n.sectionId,
        name: n.title,
        status: "pending",
        description: `预计 ${n.estimatedMinutes} 分钟`,
      })),
    },
    8: {
      id: 18,
      courseId: 8,
      progressPercent: null,
      path: [{ id: 81, name: "Other course", status: "pending" }],
    },
  };
  mocks.http.get.mockImplementation(normalGet);
  mocks.http.patch.mockImplementation(async (url, body) => {
    raw = clone(body.nodes);
    return ok({ id: 17, courseId: 7 });
  });
});
afterEach(() => {
  app?.unmount();
  host?.remove();
  vi.restoreAllMocks();
});
describe("Learning path actual scope and saved-node lifecycle", () => {
  it("selects a different course without treating its ID as a request epoch", async () => {
    await mount();
    await change(8);
    expect(host.textContent).toContain("Other course");
    expect(host.textContent).not.toContain("First");
  });
  it("ignores an older A response after an A-B-A selection", async () => {
    await mount();
    const old = defer();
    let calls = 0;
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/course/7") && ++calls === 1 ? old.promise : normalGet(url),
    );
    await change(7);
    await change(8);
    await change(7);
    old.resolve(ok({ ...paths[7], path: [{ id: 71, name: "STALE" }] }));
    await flush();
    expect(host.textContent).toContain("First");
    expect(host.textContent).not.toContain("STALE");
  });
  it("does not clamp invalid progress into a measured percentage", async () => {
    paths[7].progressPercent = 130;
    await mount();
    expect(host.querySelector("[data-progress]")).toBeNull();
    expect(host.textContent).toContain("progressUnknown");
  });
  it("uses the real mastery DTO and keeps unknown denominators unavailable", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.startsWith("/api/learn/mastery/")
        ? Promise.resolve(
            ok({
              courseId: 7,
              totalPoints: 4,
              masteredPoints: 1,
              averageScore: 23.5,
              points: [],
            }),
          )
        : normalGet(url),
    );
    await mount();
    expect(
      host.querySelector(".mastery-summary-card__metric strong").textContent,
    ).toBe("25%");
    expect(host.textContent).toContain("contract.masterySource");
  });
  it.each([
    { totalPoints: null, masteredPoints: null, masteryPercent: null },
    { totalPoints: null, masteredPoints: 2 },
    { totalPoints: -2, masteredPoints: null },
    { masteryPercent: 130, totalCount: null, masteredCount: null },
  ])(
    "does not turn unavailable or invalid mastery fields into zero: %j",
    async (payload) => {
      mocks.http.get.mockImplementation((url) =>
        url.startsWith("/api/learn/mastery/")
          ? Promise.resolve(ok(payload))
          : normalGet(url),
      );
      await mount();
      expect(
        host.querySelector(".mastery-summary-card__metric strong")?.textContent,
      ).not.toBe("0%");
      expect(
        host.querySelector(".mastery-summary-card__metric strong")?.textContent,
      ).not.toBe("100%");
      expect(host.textContent).not.toContain("0 / 0");
    },
  );
  it("shows mastery failure separately instead of treating it as empty", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.startsWith("/api/learn/mastery/")
        ? Promise.reject({ response: { status: 502 } })
        : normalGet(url),
    );
    await mount();
    expect(
      host.querySelector(".mastery-summary-card [role=alert]").textContent,
    ).toContain("contract.masteryFailed");
  });
  it("preserves raw node metadata including zero minutes and never promotes completion", async () => {
    await mount();
    await edit();
    await reorder();
    await click("common.save");
    expect(mocks.http.patch.mock.calls[0][1].nodes).toEqual([
      node(72, "Second", 0),
      node(71, "First"),
    ]);
    expect(host.textContent).toContain("contract.saved");
    expect(host.querySelector(".editable-list")).toBeNull();
  });
  it("requires matching readback and locks duplicates when PATCH resolves empty", async () => {
    await mount();
    await edit();
    await reorder();
    mocks.http.patch.mockResolvedValue(ok(null));
    await click("common.save");
    expect(host.textContent).toContain("contract.saveUnknown");
    expect(button("common.save").disabled).toBe(true);
    await click("contract.recheck");
    expect(host.textContent).toContain("contract.saveUnknown");
    expect(mocks.http.patch).toHaveBeenCalledTimes(1);
  });
  it("recovers an uncertain write through GET without repeating PATCH or claiming its outcome", async () => {
    await mount();
    await edit();
    await reorder();
    mocks.http.patch.mockImplementation(async (url, body) => {
      raw = clone(body.nodes);
      throw { response: { status: 502, data: { code: 403 } } };
    });
    await click("common.save");
    expect(button("common.save").disabled).toBe(true);
    await click("contract.recheck");
    expect(host.textContent).toContain("contract.readbackMatched");
    expect(host.textContent).not.toContain("contract.saved");
    expect(mocks.http.patch).toHaveBeenCalledTimes(1);
  });
  it("keeps an explicitly rejected draft editable", async () => {
    await mount();
    await edit();
    await reorder();
    mocks.http.patch.mockRejectedValue({ response: { status: 403 } });
    await click("common.save");
    expect(host.textContent).toContain("messages.saveFailed");
    expect(button("common.save").disabled).toBe(false);
    expect(host.querySelectorAll(".edit-node")).toHaveLength(2);
  });
  it("does not silently open an empty editor after a permission denial", async () => {
    await mount();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/learning-paths/17"
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await click("editor.editPath");
    expect(host.textContent).toContain("contract.editFailed");
    expect(host.querySelector(".editable-list")).toBeNull();
  });
  it("discards delayed editor results after an account change", async () => {
    await mount();
    const pending = defer();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/learning-paths/17" ? pending.promise : normalGet(url),
    );
    button("editor.editPath").click();
    await flush();
    mocks.auth.state.accountRevision++;
    await flush();
    pending.resolve(
      ok({ path: { id: 17, courseId: 7, pathData: JSON.stringify(raw) } }),
    );
    await flush();
    expect(host.querySelector(".editable-list")).toBeNull();
    expect(mocks.http.patch).not.toHaveBeenCalled();
  });
  it("does not show an old account's save receipt after the role changes", async () => {
    await mount();
    await edit();
    await reorder();
    const pending = defer();
    mocks.http.patch.mockReturnValue(pending.promise);
    button("common.save").click();
    await flush();
    mocks.auth.state.profile.role = "TEACHER";
    await flush();
    pending.resolve(ok({ id: 17 }));
    await flush();
    expect(host.textContent).not.toContain("contract.saved");
    expect(host.querySelector(".editable-list")).toBeNull();
  });
  it("protects dirty drafts on course change, cancel, route leave and browser unload", async () => {
    await mount();
    await edit();
    await reorder();
    mocks.confirm.mockResolvedValue(false);
    await change(8);
    expect(host.querySelector("select").value).toBe("7");
    await click("common.cancel");
    expect(host.querySelector(".editable-list")).not.toBeNull();
    expect(await mocks.leave()).toBe(false);
    const event = new window.Event("beforeunload", { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
  });
  it("unmounted requests cannot open an editor or send a save", async () => {
    await mount();
    const pending = defer();
    mocks.http.get.mockImplementation((url) =>
      url === "/api/learning-paths/17" ? pending.promise : normalGet(url),
    );
    button("editor.editPath").click();
    await flush();
    app.unmount();
    app = null;
    pending.resolve(
      ok({ path: { id: 17, courseId: 7, pathData: JSON.stringify(raw) } }),
    );
    await flush();
    expect(host.textContent).toBe("");
    expect(mocks.http.patch).not.toHaveBeenCalled();
  });
});
