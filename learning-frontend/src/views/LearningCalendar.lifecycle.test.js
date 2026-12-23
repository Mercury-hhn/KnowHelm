import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, reactive, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import ElementPlus from "element-plus";
import Calendar from "./LearningCalendar.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
  auth: {},
  confirm: vi.fn(),
  notify: { warning: vi.fn() },
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("@/utils/notify", () => ({ default: mocks.notify }));
vi.mock("vue-router", () => ({
  onBeforeRouteLeave: (fn) => {
    mocks.leave = fn;
  },
}));
vi.mock("element-plus", async (original) => ({
  ...(await original()),
  ElMessageBox: { confirm: mocks.confirm },
}));
const ok = (data) => ({ data: { code: 0, data } });
const event = (extra = {}) => ({
  id: 1,
  title: "Plan",
  date: "2026-10-12",
  time: "10:00",
  type: "study",
  note: "",
  ...extra,
});
const defer = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let i = 0; i < 25; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const apps = [];
async function mount() {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(Calendar);
  app.use(ElementPlus);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {
        en: {
          calendarPage: {
            weekdays: ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"],
          },
        },
      },
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.config.warnHandler = () => {};
  const vm = app.mount(host);
  apps.push(app);
  await flush();
  return { state: vm.$.setupState, host };
}
beforeEach(() => {
  // The calendar opens on the current month. Fixture events sit in October
  // 2026, so pin "today" there; only Date is faked, timers stay real.
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date(2026, 9, 15, 12, 0, 0));
  vi.clearAllMocks();
  mocks.auth.state = reactive({
    accountRevision: 1,
    isAuthenticated: true,
    profile: { id: 10, role: "STUDENT" },
  });
  mocks.http.get.mockImplementation((url) =>
    Promise.resolve(ok(url.includes("heatmap") ? { data: [] } : [])),
  );
  mocks.confirm.mockResolvedValue();
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
  vi.useRealTimers();
});
describe("LearningCalendar lifecycle contracts", () => {
  it("requires a persisted event response before closing or mutating the calendar", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.post.mockResolvedValue(ok(null));
    await state.addEvent();
    expect(state.showAddEvent).toBe(true);
    expect(state.uncertainWrite.kind).toBe("create");
    expect(state.events).toEqual([]);
    await state.addEvent();
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("guards month responses against stale requests and unmounted views", async () => {
    const { state } = await mount();
    const late = defer();
    mocks.http.get.mockImplementationOnce(() => late.promise);
    const request = state.loadMonthData();
    state.nextMonth();
    await flush();
    late.resolve(ok([event()]));
    await request;
    expect(state.events).toEqual([]);
  });
  it("prevents duplicate or cross-month deletes", async () => {
    const { state } = await mount();
    const confirmation = defer();
    mocks.confirm.mockReturnValue(confirmation.promise);
    const first = state.deleteEvent(event());
    await state.deleteEvent(event());
    state.nextMonth();
    confirmation.resolve();
    await first;
    expect(mocks.confirm).toHaveBeenCalledTimes(1);
    expect(mocks.http.delete).not.toHaveBeenCalled();
  });
  it("clears month data and reloads when the authenticated account changes", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent.title = "Private draft";
    const late = defer();
    mocks.http.post.mockReturnValue(late.promise);
    state.newEvent = event();
    const save = state.addEvent();
    await flush();
    mocks.auth.state.profile.id = 20;
    late.resolve(ok(event()));
    await save;
    expect(state.showAddEvent).toBe(false);
    expect(state.newEvent.title).toBe("");
    expect(state.events).toEqual([]);
    expect(state.uncertainWrite).toBeNull();
  });
  it("preserves zero and limits yearly heatmap to the selected local month", async () => {
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.includes("heatmap")
            ? {
                data: [
                  { date: "2026-10-12", count: 60 },
                  { date: "2026-09-12", count: 999 },
                ],
              }
            : [],
        ),
      ),
    );
    const { state } = await mount();
    state.currentDate = new Date(2026, 9, 1);
    await state.loadMonthData();
    expect(state.plannedCount).toBe(0);
    expect(state.studyDayCount).toBe(1);
    expect(state.totalStudyMinutes).toBe(60);
  });
  it("keeps unavailable study source unknown while real events remain usable", async () => {
    mocks.http.get.mockImplementation((url) =>
      url.includes("heatmap")
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok([event()])),
    );
    const { state } = await mount();
    state.currentDate = new Date(2026, 9, 1);
    await state.loadMonthData();
    expect(state.eventsKnown).toBe(true);
    expect(state.studyKnown).toBe(false);
    expect(state.totalStudyMinutes).toBeNull();
    expect(state.monthLoadError).toBe(false);
  });
  it("recovers whole-source failure without claiming empty results", async () => {
    mocks.http.get.mockRejectedValue({ response: { status: 403 } });
    const { state } = await mount();
    expect(state.monthLoadError).toBe(true);
    expect(state.plannedCount).toBeNull();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(ok(url.includes("heatmap") ? { data: [] } : [])),
    );
    await state.loadMonthData();
    expect(state.monthLoadError).toBe(false);
    expect(state.plannedCount).toBe(0);
  });
  it("validates before writing and preserves cancelled drafts", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent.title = " ";
    await state.addEvent();
    expect(mocks.http.post).not.toHaveBeenCalled();
    state.newEvent.title = "Draft";
    mocks.confirm.mockRejectedValue("cancel");
    await state.closeAddEvent();
    expect(state.showAddEvent).toBe(true);
    expect(state.newEvent.title).toBe("Draft");
    expect(await mocks.leave()).toBe(false);
  });
  it("edits the existing ID using an immutable payload and persists cross-month dates", async () => {
    const { state } = await mount();
    state.currentDate = new Date(2026, 9, 1);
    await state.loadMonthData();
    await state.openEditEvent(event());
    state.newEvent.date = "2026-11-01";
    mocks.http.put.mockImplementation((url, payload) => {
      mocks.http.get.mockImplementation((url) =>
        Promise.resolve(
          ok(url.includes("heatmap") ? { data: [] } : [{ ...payload, id: 1 }]),
        ),
      );
      return Promise.resolve(ok({ ...payload, id: 1 }));
    });
    await state.addEvent();
    expect(mocks.http.put).toHaveBeenCalledWith(
      "/api/calendar/events/1",
      expect.objectContaining({ date: "2026-11-01" }),
    );
    expect(state.showAddEvent).toBe(false);
    expect(state.events).toEqual([]);
  });
  it("unknown create never claims an indistinguishable record from another tab", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(ok(url.includes("heatmap") ? { data: [] } : [event()])),
    );
    mocks.http.post.mockRejectedValue(new Error("timeout"));
    await state.addEvent();
    await state.recheckWrite();
    expect(state.uncertainWrite).not.toBeNull();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.includes("heatmap") ? { data: [] } : [event(), event({ id: 2 })],
        ),
      ),
    );
    await state.recheckWrite();
    expect(state.uncertainWrite).not.toBeNull();
    expect(state.showAddEvent).toBe(true);
    await state.abandonUnconfirmed();
    expect(state.uncertainWrite).toBeNull();
    expect(state.showAddEvent).toBe(false);
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("unknown delete stays locked until authorized absence is confirmed", async () => {
    const { state } = await mount();
    mocks.http.delete.mockRejectedValue(new Error("timeout"));
    await state.deleteEvent(event());
    expect(state.uncertainWrite.kind).toBe("delete");
    mocks.http.get.mockResolvedValue(ok([event()]));
    await state.recheckWrite();
    expect(state.uncertainWrite).not.toBeNull();
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(ok(url.includes("heatmap") ? { data: [] } : [])),
    );
    await state.recheckWrite();
    expect(state.uncertainWrite).toBeNull();
  });
  it("definitive validation denial permits corrected retry without false completion", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.post.mockRejectedValue({
      response: { status: 403, data: { code: 403, msg: "Denied" } },
    });
    await state.addEvent();
    expect(state.uncertainWrite).toBeNull();
    expect(state.showAddEvent).toBe(true);
    expect(state.saveError).toBe("Denied");
  });
  it("cancels delete after account replacement while confirmation is pending", async () => {
    const { state } = await mount();
    const pending = defer();
    mocks.confirm.mockReturnValue(pending.promise);
    const request = state.deleteEvent(event());
    mocks.auth.state.profile.id = 99;
    pending.resolve();
    await request;
    expect(mocks.http.delete).not.toHaveBeenCalled();
  });
  it("logout clears private data and performs no new authenticated GET", async () => {
    const { state } = await mount();
    const before = mocks.http.get.mock.calls.length;
    mocks.auth.state.isAuthenticated = false;
    await flush();
    expect(state.eventsKnown).toBe(false);
    expect(state.studyKnown).toBe(false);
    expect(mocks.http.get).toHaveBeenCalledTimes(before);
  });
  it("unknown edit resolves only when the exact persisted ID matches the submitted fields", async () => {
    const { state } = await mount();
    await state.openEditEvent(event());
    state.newEvent.title = "Changed";
    mocks.http.put.mockRejectedValue(new Error("timeout"));
    await state.addEvent();
    mocks.http.get.mockResolvedValue(ok([event({ id: 2, title: "Changed" })]));
    await state.recheckWrite();
    expect(state.uncertainWrite.kind).toBe("edit");
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.includes("heatmap")
            ? { data: [] }
            : [event({ title: "Changed" })],
        ),
      ),
    );
    await state.recheckWrite();
    expect(state.uncertainWrite).toBeNull();
    expect(mocks.http.put).toHaveBeenCalledTimes(1);
  });
  it("ignores old account readback after another account opens a new draft", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.post.mockRejectedValue(new Error("timeout"));
    await state.addEvent();
    const late = defer();
    mocks.http.get.mockReturnValueOnce(late.promise);
    const reading = state.recheckWrite();
    mocks.auth.state.profile.id = 99;
    await flush();
    await state.openAddEvent();
    state.newEvent.title = "New account private draft";
    late.resolve(ok([event({ id: 3 })]));
    await reading;
    expect(state.showAddEvent).toBe(true);
    expect(state.newEvent.title).toBe("New account private draft");
    expect(state.uncertainWrite).toBeNull();
  });
  it.each([
    [502, 403],
    [403, 502],
  ])("HTTP/business %s/%s remains unknown", async (status, code) => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.post.mockRejectedValue({
      response: { status, data: { code, msg: "Mixed failure" } },
    });
    await state.addEvent();
    expect(state.uncertainWrite.kind).toBe("create");
    await state.addEvent();
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("acknowledged create stays locked through failed readback, then confirms only its returned ID", async () => {
    const { state } = await mount();
    await state.openAddEvent();
    state.newEvent = event();
    mocks.http.post.mockResolvedValue(ok(event({ id: 7 })));
    mocks.http.get.mockRejectedValue({
      response: { status: 403, data: { code: 403 } },
    });
    await state.addEvent();
    expect(state.uncertainWrite.id).toBe(7);
    expect(state.showAddEvent).toBe(true);
    mocks.http.get.mockResolvedValue(ok([event({ id: 8 })]));
    await state.recheckWrite();
    expect(state.uncertainWrite.id).toBe(7);
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(url.includes("heatmap") ? { data: [] } : [event({ id: 7 })]),
      ),
    );
    await state.recheckWrite();
    expect(state.uncertainWrite).toBeNull();
    expect(state.showAddEvent).toBe(false);
  });
  it("acknowledged delete requires actual authorized absence", async () => {
    const { state } = await mount();
    mocks.http.delete.mockResolvedValue(ok(null));
    mocks.http.get.mockResolvedValue(ok([event()]));
    await state.deleteEvent(event());
    expect(state.uncertainWrite.kind).toBe("delete");
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(ok(url.includes("heatmap") ? { data: [] } : [])),
    );
    await state.recheckWrite();
    expect(state.uncertainWrite).toBeNull();
  });
});
