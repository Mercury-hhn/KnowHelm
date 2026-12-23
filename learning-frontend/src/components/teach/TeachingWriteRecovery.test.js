import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
const state = vi.hoisted(() => ({
  auth: null,
  http: { get: vi.fn(), post: vi.fn(), request: vi.fn() },
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("@/api/http", () => ({ default: state.http }));
vi.mock("vue-i18n", () => ({
  useI18n: () => ({
    t: (key, values) =>
      key + (values ? ` ${Object.values(values).join(" ")}` : ""),
  }),
}));
import Panel from "./TeachingWriteRecovery.vue";
import {
  prepareTeachingWrite,
  settleTeachingWrite,
  teachingWritesEvent,
} from "@/utils/teachingWrites";
const mounted = [];
const flush = async () => {
  for (let i = 0; i < 25; i++) await Promise.resolve();
  await nextTick();
};
const make = (props = {}) => {
  const host = document.createElement("div");
  document.body.append(host);
  const recovered = [];
  const app = createApp(Panel, {
    operations: ["COURSE_CREATE"],
    onRecovered: (...args) => recovered.push(args),
    ...props,
  });
  app.mount(host);
  mounted.push(() => {
    app.unmount();
    host.remove();
  });
  return { host, recovered };
};
const prepare = () =>
  prepareTeachingWrite({
    actorId: 1,
    operation: "COURSE_CREATE",
    payload: {
      title: "Original",
      description: "Keep this original intent",
      tags: "tag",
    },
  });
const receipt = (record, state = "COMPLETED", id = 81) => ({
  data: {
    data: {
      requestKey: record.requestKey,
      state,
      ...(state === "UNCONFIRMED"
        ? {}
        : { operation: record.operation, resultKind: "COURSE", resultId: id }),
    },
  },
});
const button = (host, name) =>
  Array.from(host.querySelectorAll("button")).find((item) =>
    item.textContent.includes(name),
  );

describe("teaching write recovery panel", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
    for (const mock of Object.values(state.http)) mock.mockReset();
    state.auth = reactive({
      profile: { id: 1 },
      accountRevision: 1,
      isAuthenticated: true,
    });
  });
  afterEach(() => {
    for (const unmount of mounted.splice(0)) unmount();
    vi.restoreAllMocks();
  });

  it("restores a completed ID after remount using GET only and retains it for acknowledgement", async () => {
    const record = prepare();
    state.http.get.mockResolvedValueOnce(receipt(record));
    const { host, recovered } = make();
    await flush();
    expect(
      host.querySelector('[data-testid="teaching-write-recovery"]'),
    ).not.toBeNull();
    expect(
      host.querySelector(
        `[data-request-key="${record.requestKey}"] [data-result-id="81"]`,
      ),
    ).not.toBeNull();
    expect(recovered[0][0]).toMatchObject({ resultId: 81, state: "COMPLETED" });
    expect(state.http.get).toHaveBeenCalledTimes(1);
    expect(state.http.post).not.toHaveBeenCalled();
    expect(
      JSON.parse(sessionStorage.getItem("learning_teaching_writes:v1:1"))
        .records[0].resultId,
    ).toBe(81);
  });

  it("bounds UNCONFIRMED GETs and never turns the changed event into automatic retries", async () => {
    const record = prepare();
    state.http.get.mockResolvedValue(receipt(record, "UNCONFIRMED"));
    const { host } = make();
    await flush();
    await flush();
    window.dispatchEvent(
      new window.CustomEvent(teachingWritesEvent, { detail: { actorId: "1" } }),
    );
    await flush();
    expect(state.http.get).toHaveBeenCalledTimes(1);
    expect(state.http.post).not.toHaveBeenCalled();
    expect(host.querySelector('[data-state="UNCONFIRMED"]')).not.toBeNull();
    expect(button(host, "acknowledge")).toBeUndefined();
  });

  it("retries only after an explicit click using the saved original payload and key", async () => {
    const record = prepare();
    record.payload.title = "An unrelated edit";
    state.http.get.mockResolvedValue(receipt(record, "UNCONFIRMED"));
    state.http.post.mockResolvedValueOnce({ data: { data: { id: 82 } } });
    const { host } = make();
    await flush();
    expect(state.http.post).not.toHaveBeenCalled();
    button(host, "retry").click();
    await flush();
    expect(state.http.post).toHaveBeenCalledWith(
      "/api/courses",
      {
        title: "Original",
        description: "Keep this original intent",
        tags: "tag",
      },
      expect.objectContaining({
        headers: { "Idempotency-Key": record.requestKey },
      }),
    );
    expect(host.querySelector('[data-result-id="82"]')).not.toBeNull();
  });

  it("does not expose the previous actor's late recovery response", async () => {
    const record = prepare();
    let resolve;
    state.http.get.mockReturnValueOnce(
      new Promise((done) => {
        resolve = done;
      }),
    );
    const { host, recovered } = make();
    await flush();
    const signal = state.http.get.mock.calls[0][1].signal;
    state.auth.profile.id = 2;
    state.auth.accountRevision++;
    expect(signal.aborted).toBe(true);
    resolve(receipt(record));
    await flush();
    expect(host.querySelector("[data-request-key]")).toBeNull();
    expect(recovered).toEqual([]);
    expect(state.http.post).not.toHaveBeenCalled();
  });

  it("keeps corrupted storage and reports it without creating or resetting an intent", async () => {
    sessionStorage.setItem("learning_teaching_writes:v1:1", "{damaged");
    const { host } = make();
    await flush();
    expect(host.textContent).toContain("teachingWrites.errors.corrupt");
    button(host, "check").click();
    await flush();
    expect(sessionStorage.getItem("learning_teaching_writes:v1:1")).toBe(
      "{damaged",
    );
    expect(state.http.get).not.toHaveBeenCalled();
    expect(state.http.post).not.toHaveBeenCalled();
  });

  it("shows deleted IDs without a retry button and removes them only after acknowledgement", async () => {
    const record = prepare();
    settleTeachingWrite(record, {
      state: "RESULT_DELETED",
      resultKind: "COURSE",
      resultId: 83,
    });
    const { host } = make();
    await flush();
    expect(host.querySelector('[data-result-id="83"]')).not.toBeNull();
    expect(button(host, "retry")).toBeUndefined();
    expect(state.http.post).not.toHaveBeenCalled();
    button(host, "acknowledge").click();
    await flush();
    expect(host.querySelector("[data-request-key]")).toBeNull();
  });

  it("requires file reselection and retains no File in recovery storage", async () => {
    const file = new File(["content-not-for-storage"], "original.png", {
      type: "image/png",
      lastModified: 12,
    });
    const record = prepareTeachingWrite({
      actorId: 1,
      operation: "COURSE_CREATE_WITH_COVER",
      payload: { title: "Cover", description: "", tags: "" },
      file,
    });
    state.http.get.mockResolvedValue(receipt(record, "UNCONFIRMED"));
    state.http.request.mockResolvedValueOnce({
      data: { data: { id: 84, cover: "/files/cover.png" } },
    });
    const { host } = make({ operations: ["COURSE_CREATE_WITH_COVER"] });
    await flush();
    expect(state.http.request).not.toHaveBeenCalled();
    const input = host.querySelector('input[type="file"]');
    Object.defineProperty(input, "files", {
      value: [file],
      configurable: true,
    });
    input.dispatchEvent(new window.Event("change", { bubbles: true }));
    await flush();
    expect(state.http.request.mock.calls[0][0].headers["Idempotency-Key"]).toBe(
      record.requestKey,
    );
    expect(
      sessionStorage.getItem("learning_teaching_writes:v1:1"),
    ).not.toContain("content-not-for-storage");
    expect(host.querySelector('[data-result-id="84"]')).not.toBeNull();
  });

  it("shows a known ID when persistence fails after success and fixes the journal with GET", async () => {
    const record = prepare();
    state.http.get.mockResolvedValueOnce(receipt(record, "UNCONFIRMED"));
    state.http.post.mockResolvedValueOnce({ data: { data: { id: 85 } } });
    const { host } = make();
    await flush();
    const set = window.Storage.prototype.setItem;
    const spy = vi
      .spyOn(window.Storage.prototype, "setItem")
      .mockImplementationOnce(function (...args) {
        return set.apply(this, args);
      })
      .mockImplementationOnce(() => {
        throw new Error("quota after success");
      });
    button(host, "retry").click();
    await flush();
    expect(
      host.querySelector('[data-state="COMPLETED"] [data-result-id="85"]'),
    ).not.toBeNull();
    expect(host.textContent).toContain(
      "teachingWrites.errors.storageAfterSuccess",
    );
    expect(button(host, "acknowledge").disabled).toBe(true);
    spy.mockRestore();
    state.http.get.mockResolvedValueOnce(receipt(record, "COMPLETED", 85));
    button(host, "check").click();
    await flush();
    expect(button(host, "acknowledge").disabled).toBe(false);
    expect(state.http.post).toHaveBeenCalledTimes(1);
  });
});
