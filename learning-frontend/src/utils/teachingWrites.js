import http from "../api/http";
import { useAuthStore } from "../store/auth";

const PREFIX = "learning_teaching_writes:v1:";
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const STATES = ["UNCONFIRMED", "COMPLETED", "RESULT_DELETED"];
const DEFINITIONS = {
  COURSE_CREATE: {
    fields: ["title", "description", "tags"],
    kind: "COURSE",
    family: "COURSE_CREATE",
  },
  COURSE_CREATE_WITH_COVER: {
    fields: ["title", "description", "tags"],
    kind: "COURSE",
    family: "COURSE_CREATE",
    file: true,
  },
  CLASS_CREATE: {
    fields: ["name", "description", "teacherId"],
    kind: "CLASSROOM",
  },
  SECTION_CREATE: { fields: ["courseId", "title", "sort"], kind: "SECTION" },
  COURSE_CLONE: { fields: ["sourceCourseId"], kind: "COURSE" },
  RESOURCE_UPLOAD: {
    fields: ["courseId", "sectionId", "type"],
    kind: "RESOURCE",
    file: true,
  },
};
const RECORD_FIELDS = [
  "version",
  "actorId",
  "requestKey",
  "operation",
  "payload",
  "fileMetadata",
  "createdAt",
  "state",
  "resultKind",
  "resultId",
  "rejection",
  "attempted",
];
const EVENTS = "teaching-writes-changed";
const inFlight = new Set();

const fail = (code, extra = {}) =>
  Object.assign(new Error(code), { teachingWriteCode: code, ...extra });
const actor = (value) => {
  const id = String(value ?? "");
  if (!/^[1-9]\d*$/.test(id)) throw fail("ACCOUNT_CHANGED");
  return id;
};
const assertActor = (value) => {
  const id = actor(value);
  const auth = useAuthStore();
  if (auth?.isAuthenticated === false || String(auth?.profile?.id ?? "") !== id)
    throw fail("ACCOUNT_CHANGED");
  return id;
};
const storage = () => {
  try {
    const store = window.sessionStorage;
    if (!store) throw new Error();
    return store;
  } catch {
    throw fail("STORAGE_UNAVAILABLE");
  }
};
const definition = (operation) => {
  const value = Object.prototype.hasOwnProperty.call(DEFINITIONS, operation)
    ? DEFINITIONS[operation]
    : null;
  if (!value) throw fail("INVALID_RECORD");
  return value;
};
const payloadFor = (operation, payload) => {
  const fields = definition(operation).fields;
  if (
    !payload ||
    typeof payload !== "object" ||
    Array.isArray(payload) ||
    Object.keys(payload).some((key) => !fields.includes(key))
  )
    throw fail("INVALID_RECORD");
  const result = {};
  for (const key of fields) {
    const value = payload[key] ?? null;
    if (
      value !== null &&
      !["string", "number", "boolean"].includes(typeof value)
    )
      throw fail("INVALID_RECORD");
    if (typeof value === "number" && !Number.isFinite(value))
      throw fail("INVALID_RECORD");
    result[key] = value;
  }
  return result;
};
const metadata = (file) => {
  if (
    !file ||
    typeof file.name !== "string" ||
    typeof file.type !== "string" ||
    !Number.isSafeInteger(file.size) ||
    file.size < 0 ||
    !Number.isFinite(file.lastModified)
  )
    throw fail("FILE_REQUIRED");
  return {
    name: file.name,
    size: file.size,
    type: file.type,
    lastModified: file.lastModified,
  };
};
const canonical = (value) => {
  if (Array.isArray(value)) return value.map(canonical);
  if (value && typeof value === "object")
    return Object.fromEntries(
      Object.keys(value)
        .sort()
        .map((key) => [key, canonical(value[key])]),
    );
  return value;
};
const same = (a, b) =>
  JSON.stringify(canonical(a)) === JSON.stringify(canonical(b));
const validateRecord = (record, id) => {
  if (
    !record ||
    Object.keys(record).some((key) => !RECORD_FIELDS.includes(key)) ||
    record.version !== 1 ||
    record.actorId !== id ||
    !UUID.test(record.requestKey) ||
    !STATES.includes(record.state) ||
    !Number.isFinite(record.createdAt) ||
    typeof record.attempted !== "boolean" ||
    (record.attempted && record.rejection !== null) ||
    !(
      record.rejection === null ||
      (Number.isInteger(record.rejection) &&
        record.rejection >= 400 &&
        record.rejection < 500 &&
        record.rejection !== 409)
    )
  )
    throw fail("JOURNAL_CORRUPT");
  const def = definition(record.operation);
  if (!same(payloadFor(record.operation, record.payload), record.payload))
    throw fail("JOURNAL_CORRUPT");
  if (def.file) {
    if (!same(metadata(record.fileMetadata), record.fileMetadata))
      throw fail("JOURNAL_CORRUPT");
  } else if (record.fileMetadata !== null) throw fail("JOURNAL_CORRUPT");
  if (
    record.state !== "UNCONFIRMED" &&
    (record.resultKind !== def.kind ||
      !/^[1-9]\d*$/.test(String(record.resultId)))
  )
    throw fail("JOURNAL_CORRUPT");
  return record;
};
const readRecords = (id) => {
  let raw;
  try {
    raw = storage().getItem(PREFIX + id);
  } catch {
    throw fail("STORAGE_UNAVAILABLE");
  }
  if (raw === null) return [];
  try {
    const data = JSON.parse(raw);
    if (
      data?.version !== 1 ||
      !Array.isArray(data.records) ||
      data.records.length > 100
    )
      throw new Error();
    const keys = new Set();
    return data.records.map((record) => {
      validateRecord(record, id);
      if (keys.has(record.requestKey)) throw new Error();
      keys.add(record.requestKey);
      return record;
    });
  } catch {
    throw fail("JOURNAL_CORRUPT");
  }
};
const writeRecords = (id, records) => {
  try {
    const store = storage();
    const serialized = JSON.stringify({ version: 1, records });
    store.setItem(PREFIX + id, serialized);
    if (store.getItem(PREFIX + id) !== serialized) throw new Error();
  } catch {
    throw fail("STORAGE_UNAVAILABLE");
  }
  window.dispatchEvent(
    new window.CustomEvent(EVENTS, { detail: { actorId: id } }),
  );
};
const storedRecord = (record) => {
  const id = actor(record?.actorId);
  const records = readRecords(id);
  const index = records.findIndex(
    (item) => item.requestKey === record?.requestKey,
  );
  if (index < 0) throw fail("INVALID_RECORD");
  return { id, records, index, record: records[index] };
};
const scopeOf = (record) =>
  JSON.stringify(
    canonical([
      definition(record.operation).family || record.operation,
      record.payload.courseId ?? record.payload.sourceCourseId ?? null,
      record.payload.sectionId ?? null,
      record.operation === "RESOURCE_UPLOAD" ? record.fileMetadata : null,
    ]),
  );

/** Persist before POST. Unresolved intent parameters/key are never replaced by edits. */
export function prepareTeachingWrite({
  actorId,
  operation,
  payload,
  file = null,
}) {
  const id = assertActor(actorId);
  const def = definition(operation);
  const record = {
    version: 1,
    actorId: id,
    requestKey: "",
    operation,
    payload: payloadFor(operation, payload),
    fileMetadata: def.file ? metadata(file) : null,
    createdAt: Date.now(),
    state: "UNCONFIRMED",
    resultKind: null,
    resultId: null,
    rejection: null,
    attempted: false,
  };
  const records = readRecords(id);
  const pending = records.find(
    (item) =>
      item.state === "UNCONFIRMED" &&
      (item.attempted || !item.rejection) &&
      scopeOf(item) === scopeOf(record),
  );
  if (pending) {
    if (
      pending.operation === operation &&
      same(pending.payload, record.payload) &&
      same(pending.fileMetadata, record.fileMetadata)
    )
      return pending;
    throw fail("PENDING_WRITE", {
      teachingWrite: pending,
      writeOutcomeUnknown: true,
    });
  }
  const rejectedSame = records.find(
    (item) =>
      item.state === "UNCONFIRMED" &&
      item.rejection &&
      !item.attempted &&
      item.operation === operation &&
      same(item.payload, record.payload) &&
      same(item.fileMetadata, record.fileMetadata),
  );
  if (rejectedSame) return rejectedSame;
  const confirmed =
    operation !== "RESOURCE_UPLOAD" &&
    records.find(
      (item) =>
        ["COMPLETED", "RESULT_DELETED"].includes(item.state) &&
        item.operation === operation &&
        same(item.payload, record.payload) &&
        same(item.fileMetadata, record.fileMetadata),
    );
  if (confirmed) throw fail("ALREADY_CONFIRMED", { teachingWrite: confirmed });
  if (records.length >= 100) throw fail("JOURNAL_FULL");
  try {
    if (typeof window.crypto?.randomUUID === "function")
      record.requestKey = window.crypto.randomUUID();
    else {
      const bytes = window.crypto.getRandomValues(new Uint8Array(16));
      bytes[6] = (bytes[6] & 15) | 64;
      bytes[8] = (bytes[8] & 63) | 128;
      const hex = Array.from(bytes, (byte) =>
        byte.toString(16).padStart(2, "0"),
      ).join("");
      record.requestKey = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    }
  } catch {
    throw fail("STORAGE_UNAVAILABLE");
  }
  writeRecords(id, [...records, record]);
  return record;
}

export function listTeachingWrites(
  actorId,
  { operations = null, courseId = null } = {},
) {
  const records = readRecords(assertActor(actorId));
  return records.filter(
    (item) =>
      (!operations || operations.includes(item.operation)) &&
      (courseId === null ||
        String(item.payload.courseId ?? item.payload.sourceCourseId) ===
          String(courseId)),
  );
}

export function settleTeachingWrite(input, outcome) {
  const current = storedRecord(input);
  const record = current.record;
  if (
    !STATES.includes(outcome?.state) ||
    (outcome.requestKey && outcome.requestKey !== record.requestKey) ||
    (outcome.operation && outcome.operation !== record.operation)
  )
    throw fail("INVALID_RECEIPT");
  let next = { ...record, state: outcome.state };
  if (outcome.state !== "UNCONFIRMED") {
    if (
      outcome.resultKind !== definition(record.operation).kind ||
      !/^[1-9]\d*$/.test(String(outcome.resultId))
    )
      throw fail("INVALID_RECEIPT");
    next = {
      ...next,
      resultKind: outcome.resultKind,
      resultId: outcome.resultId,
      rejection: null,
      attempted: false,
    };
  } else if (record.state !== "UNCONFIRMED") {
    // A missing/foreign receipt cannot undo an already confirmed result.
    throw fail("INVALID_RECEIPT");
  }
  current.records[current.index] = next;
  writeRecords(current.id, current.records);
  return next;
}

/** A receipt read is GET-only; UNCONFIRMED does not mean safe to create again. */
export async function readTeachingWrite(input, { signal } = {}) {
  assertActor(input?.actorId);
  const { record } = storedRecord(input);
  const { data } = await http.get(`/api/teaching-writes/${record.requestKey}`, {
    signal,
  });
  const receipt = data?.data;
  if (receipt?.requestKey !== record.requestKey) throw fail("INVALID_RECEIPT");
  if (input.state !== "UNCONFIRMED" && receipt.state === "UNCONFIRMED")
    throw fail("INVALID_RECEIPT");
  let updated;
  try {
    updated = settleTeachingWrite(record, receipt);
  } catch (error) {
    if (
      error.teachingWriteCode === "STORAGE_UNAVAILABLE" &&
      receipt.state !== "UNCONFIRMED"
    ) {
      error.confirmedReceipt = receipt;
      window.dispatchEvent(
        new window.CustomEvent(EVENTS, {
          detail: { actorId: record.actorId, confirmedReceipt: receipt },
        }),
      );
    }
    throw error;
  }
  return {
    requestKey: updated.requestKey,
    state: updated.state,
    operation: updated.operation,
    resultKind: updated.resultKind,
    resultId: updated.resultId,
  };
}

/** Send only persisted intent parameters. A selected File is never retained in the journal. */
export async function sendTeachingWrite(input, { file = null, signal } = {}) {
  assertActor(input?.actorId);
  const { record } = storedRecord(input);
  if (record.state !== "UNCONFIRMED")
    throw fail("ALREADY_CONFIRMED", { teachingWrite: record });
  const def = definition(record.operation);
  if (def.file && !same(metadata(file), record.fileMetadata))
    throw fail("FILE_MISMATCH");
  const config = {
    headers: { "Idempotency-Key": record.requestKey },
    signal,
    transformRequest: [
      function (body) {
        try {
          assertActor(record.actorId);
        } catch (error) {
          error.writeNotSent = true;
          throw error;
        }
        return body;
      },
      ...(http.defaults?.transformRequest || []),
    ],
  };
  let url;
  let body = { ...record.payload };
  switch (record.operation) {
    case "COURSE_CREATE":
      url = "/api/courses";
      break;
    case "CLASS_CREATE":
      url = "/api/classes";
      break;
    case "SECTION_CREATE":
      url = "/api/sections";
      break;
    case "COURSE_CLONE":
      url = `/api/courses/${record.payload.sourceCourseId}/clone`;
      body = {};
      break;
    case "COURSE_CREATE_WITH_COVER":
      url = "/api/courses/with-cover";
      body = new FormData();
      body.append(
        "course",
        new Blob([JSON.stringify(record.payload)], {
          type: "application/json",
        }),
      );
      body.append("file", file);
      break;
    case "RESOURCE_UPLOAD":
      url = "/api/resources/upload";
      body = new FormData();
      for (const [key, value] of Object.entries(record.payload))
        if (value !== null) body.append(key, String(value));
      body.append("file", file);
      break;
    default:
      throw fail("INVALID_RECORD");
  }
  const flightKey = `${record.actorId}/${record.requestKey}`;
  if (inFlight.has(flightKey))
    throw fail("REQUEST_BUSY", { teachingWrite: record, writeNotSent: true });
  const hadEarlierUnresolvedAttempt = record.attempted;
  const active = storedRecord(record);
  active.records[active.index] = {
    ...active.record,
    attempted: true,
    rejection: null,
  };
  // This durable marker precedes HTTP. A later refusal cannot disprove an older lost response.
  writeRecords(active.id, active.records);
  inFlight.add(flightKey);
  let result;
  try {
    const response =
      record.operation === "COURSE_CREATE_WITH_COVER"
        ? await http.request({ method: "post", url, data: body, ...config })
        : await http.post(url, body, config);
    result = response.data?.data;
    if (
      !/^[1-9]\d*$/.test(String(result?.id)) ||
      (record.operation === "COURSE_CREATE_WITH_COVER" && !result.cover)
    )
      throw fail("INVALID_RECEIPT", { writeOutcomeUnknown: true });
  } catch (error) {
    const status = Number(
      error?.response?.data?.code || error?.response?.status,
    );
    if (
      !error.response ||
      status >= 500 ||
      status === 409 ||
      hadEarlierUnresolvedAttempt ||
      error.writeOutcomeUnknown
    )
      error.writeOutcomeUnknown = true;
    if (
      status >= 400 &&
      status < 500 &&
      status !== 409 &&
      !hadEarlierUnresolvedAttempt
    ) {
      const current = storedRecord(record);
      current.records[current.index] = {
        ...current.record,
        rejection: status,
        attempted: false,
      };
      writeRecords(current.id, current.records);
    }
    error.teachingWrite = record;
    throw error;
  } finally {
    inFlight.delete(flightKey);
  }
  try {
    settleTeachingWrite(record, {
      state: "COMPLETED",
      operation: record.operation,
      resultKind: def.kind,
      resultId: result.id,
    });
  } catch (error) {
    error.confirmedResult = result;
    error.writeOutcomeUnknown = false;
    window.dispatchEvent(
      new window.CustomEvent(EVENTS, {
        detail: {
          actorId: record.actorId,
          confirmedReceipt: {
            requestKey: record.requestKey,
            state: "COMPLETED",
            operation: record.operation,
            resultKind: def.kind,
            resultId: result.id,
          },
        },
      }),
    );
    throw error;
  }
  return result;
}

/** Explicit acknowledgement only; unresolved/conflict/read-failed records cannot disappear. */
export function dismissTeachingWrite(input) {
  assertActor(input?.actorId);
  const current = storedRecord(input);
  if (
    !["COMPLETED", "RESULT_DELETED"].includes(current.record.state) &&
    !(current.record.rejection && !current.record.attempted)
  )
    throw fail("PENDING_WRITE");
  current.records.splice(current.index, 1);
  writeRecords(current.id, current.records);
}

export function teachingWriteErrorKey(error) {
  if (error?.confirmedResult || error?.confirmedReceipt)
    return "teachingWrites.errors.storageAfterSuccess";
  const status = Number(error?.response?.data?.code || error?.response?.status);
  if (status === 409) return "teachingWrites.errors.conflict";
  if (status === 401 || status === 403)
    return "teachingWrites.errors.permission";
  const names = {
    ACCOUNT_CHANGED: "account",
    STORAGE_UNAVAILABLE: "storage",
    JOURNAL_CORRUPT: "corrupt",
    INVALID_RECORD: "corrupt",
    REQUEST_BUSY: "pending",
    JOURNAL_FULL: "full",
    PENDING_WRITE: "pending",
    FILE_REQUIRED: "file",
    FILE_MISMATCH: "fileMismatch",
    INVALID_RECEIPT: "receipt",
    ALREADY_CONFIRMED: "confirmed",
  };
  return `teachingWrites.errors.${names[error?.teachingWriteCode] || "request"}`;
}

export const teachingWritesEvent = EVENTS;
