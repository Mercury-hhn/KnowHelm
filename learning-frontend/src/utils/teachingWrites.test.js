import { beforeEach, describe, expect, it, vi } from "vitest";
import { reactive } from "vue";
const state = vi.hoisted(() => ({
  auth: null,
  http: { get: vi.fn(), post: vi.fn(), request: vi.fn() },
}));
vi.mock("../store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("../api/http", () => ({ default: state.http }));
import {
  prepareTeachingWrite,
  listTeachingWrites,
  sendTeachingWrite,
  readTeachingWrite,
  settleTeachingWrite,
  dismissTeachingWrite,
} from "./teachingWrites";
const key = (id = 1) => `learning_teaching_writes:v1:${id}`;
const course = (title = "Original course") =>
  prepareTeachingWrite({
    actorId: 1,
    operation: "COURSE_CREATE",
    payload: { title, description: "Original description", tags: "tag" },
  });
const refused = (status) => ({
  response: { status: 200, data: { code: status } },
});
const stored = () => JSON.parse(sessionStorage.getItem(key())).records;

describe("durable teaching creation intent", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    for (const mock of Object.values(state.http)) mock.mockReset();
    sessionStorage.clear();
    state.auth = reactive({
      profile: { id: 1 },
      isAuthenticated: true,
      accountRevision: 1,
    });
  });

  it("persists the UUID and attempted marker before POST, and retains the confirmed ID", async () => {
    const record = course();
    state.http.post.mockImplementationOnce((_url, body, config) => {
      expect(stored()[0]).toMatchObject({
        requestKey: config.headers["Idempotency-Key"],
        attempted: true,
      });
      expect(body.title).toBe("Original course");
      return Promise.resolve({ data: { data: { id: 51, title: body.title } } });
    });
    expect(await sendTeachingWrite(record)).toMatchObject({ id: 51 });
    expect(stored()[0]).toMatchObject({
      state: "COMPLETED",
      resultId: 51,
      attempted: false,
    });
    expect(() => course()).toThrow("ALREADY_CONFIRMED");
  });

  it("reuses the original unresolved key and rejects edited parameters without replacing it", async () => {
    const first = course();
    state.http.post.mockRejectedValueOnce(new Error("response lost"));
    await expect(sendTeachingWrite(first)).rejects.toMatchObject({
      writeOutcomeUnknown: true,
    });
    expect(course().requestKey).toBe(first.requestKey);
    expect(() => course("Edited course")).toThrow("PENDING_WRITE");
    expect(stored()).toHaveLength(1);
    expect(stored()[0].payload.title).toBe("Original course");
  });

  it("restores the stored intent and checks its receipt with GET only", async () => {
    const record = course();
    state.http.get.mockResolvedValueOnce({
      data: {
        data: {
          requestKey: record.requestKey,
          state: "COMPLETED",
          operation: "COURSE_CREATE",
          resultKind: "COURSE",
          resultId: 52,
        },
      },
    });
    const restored = listTeachingWrites(1)[0];
    expect(restored.requestKey).toBe(record.requestKey);
    expect(await readTeachingWrite(restored)).toMatchObject({
      state: "COMPLETED",
      resultId: 52,
    });
    expect(state.http.post).not.toHaveBeenCalled();
    expect(stored()[0].resultId).toBe(52);
  });

  it("does not clear or change an UNCONFIRMED key after a receipt query", async () => {
    const record = course();
    state.http.get.mockResolvedValueOnce({
      data: { data: { requestKey: record.requestKey, state: "UNCONFIRMED" } },
    });
    await readTeachingWrite(record);
    expect(stored()[0].requestKey).toBe(record.requestKey);
    expect(() => dismissTeachingWrite(record)).toThrow("PENDING_WRITE");
    expect(state.http.post).not.toHaveBeenCalled();
  });

  for (const status of [400, 401, 403]) {
    it(`does not let a later ${status} disprove an earlier lost write response`, async () => {
      const record = course();
      state.http.post.mockRejectedValueOnce(new Error("lost"));
      await expect(sendTeachingWrite(record)).rejects.toMatchObject({
        writeOutcomeUnknown: true,
      });
      state.http.post.mockRejectedValueOnce(refused(status));
      await expect(sendTeachingWrite(record)).rejects.toMatchObject({
        writeOutcomeUnknown: true,
      });
      expect(stored()[0]).toMatchObject({
        attempted: true,
        rejection: null,
        requestKey: record.requestKey,
      });
      expect(() => dismissTeachingWrite(record)).toThrow("PENDING_WRITE");
      expect(() => course("Changed")).toThrow("PENDING_WRITE");
    });
  }

  it("clears the old rejection durably before retrying and keeps a later lost attempt unresolved", async () => {
    const record = course();
    state.http.post.mockRejectedValueOnce(refused(400));
    await expect(sendTeachingWrite(record)).rejects.toBeTruthy();
    expect(stored()[0]).toMatchObject({ attempted: false, rejection: 400 });
    expect(course().requestKey).toBe(record.requestKey);
    state.http.post.mockImplementationOnce(() => {
      expect(stored()[0]).toMatchObject({ attempted: true, rejection: null });
      return Promise.reject(new Error("retry response lost"));
    });
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      writeOutcomeUnknown: true,
    });
    expect(() => dismissTeachingWrite(record)).toThrow("PENDING_WRITE");
  });

  it("allows explicit acknowledgement of a first definitively rejected attempt", async () => {
    const record = course();
    state.http.post.mockRejectedValueOnce(refused(400));
    await expect(sendTeachingWrite(record)).rejects.toBeTruthy();
    dismissTeachingWrite(record);
    expect(stored()).toEqual([]);
    expect(course().requestKey).not.toBe(record.requestKey);
  });

  it("keeps conflicts unresolved and never generates a replacement key", async () => {
    const record = course();
    state.http.post.mockRejectedValueOnce(refused(409));
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      writeOutcomeUnknown: true,
    });
    expect(stored()[0]).toMatchObject({ attempted: true, rejection: null });
    expect(() => dismissTeachingWrite(record)).toThrow("PENDING_WRITE");
    expect(course().requestKey).toBe(record.requestKey);
  });

  it("blocks before HTTP when session persistence fails", async () => {
    vi.spyOn(window.Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("quota");
    });
    expect(() => course()).toThrow("STORAGE_UNAVAILABLE");
    expect(state.http.post).not.toHaveBeenCalled();
  });

  it("keeps damaged records and prevents new requests", () => {
    sessionStorage.setItem(key(), "{damaged");
    expect(() => listTeachingWrites(1)).toThrow("JOURNAL_CORRUPT");
    expect(() => course()).toThrow("JOURNAL_CORRUPT");
    expect(sessionStorage.getItem(key())).toBe("{damaged");
    expect(state.http.post).not.toHaveBeenCalled();
  });

  it("isolates actors and blocks old-account receipt reads or replay", async () => {
    const record = course();
    state.auth.profile.id = 2;
    expect(listTeachingWrites(2)).toEqual([]);
    expect(() => listTeachingWrites(1)).toThrow("ACCOUNT_CHANGED");
    await expect(readTeachingWrite(record)).rejects.toMatchObject({
      teachingWriteCode: "ACCOUNT_CHANGED",
    });
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      teachingWriteCode: "ACCOUNT_CHANGED",
    });
    expect(state.http.get).not.toHaveBeenCalled();
    expect(state.http.post).not.toHaveBeenCalled();
    expect(sessionStorage.getItem(key())).toContain(record.requestKey);
  });

  it("retains deleted IDs, blocks replay and supports only explicit acknowledgement", async () => {
    const record = course();
    settleTeachingWrite(record, {
      state: "RESULT_DELETED",
      operation: "COURSE_CREATE",
      resultKind: "COURSE",
      resultId: 53,
    });
    expect(stored()[0]).toMatchObject({
      resultId: 53,
      state: "RESULT_DELETED",
    });
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      teachingWriteCode: "ALREADY_CONFIRMED",
    });
    expect(() => course()).toThrow("ALREADY_CONFIRMED");
    expect(state.http.post).not.toHaveBeenCalled();
    dismissTeachingWrite(record);
    expect(stored()).toEqual([]);
  });

  it("stores only file metadata, requires reselection, and keeps the original key for retry", async () => {
    const file = new File(["bytes never persisted"], "original.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const record = prepareTeachingWrite({
      actorId: 1,
      operation: "RESOURCE_UPLOAD",
      payload: { courseId: 8, sectionId: 9, type: "TEXT" },
      file,
    });
    expect(sessionStorage.getItem(key())).not.toContain(
      "bytes never persisted",
    );
    expect(stored()[0].fileMetadata).toEqual({
      name: "original.txt",
      type: "text/plain",
      size: file.size,
      lastModified: 17,
    });
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      teachingWriteCode: "FILE_REQUIRED",
    });
    expect(state.http.post).not.toHaveBeenCalled();
    state.http.post.mockResolvedValueOnce({ data: { data: { id: 54 } } });
    await sendTeachingWrite(record, { file });
    expect(state.http.post.mock.calls[0][2].headers["Idempotency-Key"]).toBe(
      record.requestKey,
    );
  });

  it("does not trust matching file metadata as content identity", async () => {
    const first = new File(["a"], "same.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const changed = new File(["b"], "same.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const record = prepareTeachingWrite({
      actorId: 1,
      operation: "RESOURCE_UPLOAD",
      payload: { courseId: 8, sectionId: 9, type: "TEXT" },
      file: first,
    });
    state.http.post.mockRejectedValueOnce(new Error("lost"));
    await expect(
      sendTeachingWrite(record, { file: first }),
    ).rejects.toBeTruthy();
    expect(
      prepareTeachingWrite({
        actorId: 1,
        operation: "RESOURCE_UPLOAD",
        payload: { courseId: 8, sectionId: 9, type: "TEXT" },
        file: changed,
      }).requestKey,
    ).toBe(record.requestKey);
    state.http.post.mockRejectedValueOnce(refused(409));
    await expect(
      sendTeachingWrite(record, { file: changed }),
    ).rejects.toMatchObject({ writeOutcomeUnknown: true });
    expect(state.http.post.mock.calls[1][2].headers["Idempotency-Key"]).toBe(
      record.requestKey,
    );
    expect(stored()[0].rejection).toBeNull();
  });

  it("allows an explicitly selected untouched different file beside an unresolved upload", async () => {
    const first = new File(["a"], "first.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const other = new File(["b"], "other.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const options = {
      actorId: 1,
      operation: "RESOURCE_UPLOAD",
      payload: { courseId: 8, sectionId: 9, type: "TEXT" },
    };
    const pending = prepareTeachingWrite({ ...options, file: first });
    state.http.post.mockRejectedValueOnce(new Error("lost"));
    await expect(
      sendTeachingWrite(pending, { file: first }),
    ).rejects.toBeTruthy();
    const untouched = prepareTeachingWrite({ ...options, file: other });
    expect(untouched.requestKey).not.toBe(pending.requestKey);
    expect(stored()).toHaveLength(2);
    expect(stored()[0].requestKey).toBe(pending.requestKey);
  });

  it("reuses the original upload key when stored file metadata keys are reordered", () => {
    const file = new File(["same"], "original.txt", {
      type: "text/plain",
      lastModified: 17,
    });
    const intent = {
      actorId: 1,
      operation: "RESOURCE_UPLOAD",
      payload: { courseId: 8, sectionId: 9, type: "TEXT" },
      file,
    };
    const record = prepareTeachingWrite(intent);
    const existing = stored()[0];
    existing.fileMetadata = {
      lastModified: 17,
      type: "text/plain",
      size: file.size,
      name: "original.txt",
    };
    sessionStorage.setItem(
      key(),
      JSON.stringify({ version: 1, records: [existing] }),
    );
    expect(prepareTeachingWrite(intent).requestKey).toBe(record.requestKey);
    expect(stored()).toHaveLength(1);
  });

  it("checks the actor after an asynchronous Axios interceptor and before transport", async () => {
    const { default: axios } = await vi.importActual("axios");
    let start, release;
    const started = new Promise((done) => {
      start = done;
    });
    const gate = new Promise((done) => {
      release = done;
    });
    const adapter = vi.fn();
    const client = axios.create({ adapter });
    client.interceptors.request.use(async (config) => {
      start();
      await gate;
      return config;
    });
    state.http.post.mockImplementationOnce((...args) => client.post(...args));
    const record = course();
    const sending = sendTeachingWrite(record);
    await started;
    state.auth.profile.id = 2;
    release();
    await expect(sending).rejects.toMatchObject({
      teachingWriteCode: "ACCOUNT_CHANGED",
      writeNotSent: true,
    });
    expect(adapter).not.toHaveBeenCalled();
    expect(stored()[0].requestKey).toBe(record.requestKey);
  });

  it("guards concurrent sends of the same local request while retaining its key", async () => {
    const record = course();
    let resolve;
    state.http.post.mockReturnValueOnce(
      new Promise((done) => {
        resolve = done;
      }),
    );
    const first = sendTeachingWrite(record);
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      teachingWriteCode: "REQUEST_BUSY",
    });
    expect(state.http.post).toHaveBeenCalledTimes(1);
    resolve({ data: { data: { id: 56 } } });
    await expect(first).resolves.toMatchObject({ id: 56 });
  });

  it("preserves the known result when receipt persistence fails after HTTP success", async () => {
    const record = course();
    const set = window.Storage.prototype.setItem;
    vi.spyOn(window.Storage.prototype, "setItem")
      .mockImplementationOnce(function (...args) {
        return set.apply(this, args);
      })
      .mockImplementationOnce(() => {
        throw new Error("quota after success");
      });
    state.http.post.mockResolvedValueOnce({ data: { data: { id: 55 } } });
    await expect(sendTeachingWrite(record)).rejects.toMatchObject({
      confirmedResult: { id: 55 },
      writeOutcomeUnknown: false,
    });
    expect(stored()[0]).toMatchObject({
      attempted: true,
      state: "UNCONFIRMED",
    });
    expect(state.http.post).toHaveBeenCalledTimes(1);
  });
});
