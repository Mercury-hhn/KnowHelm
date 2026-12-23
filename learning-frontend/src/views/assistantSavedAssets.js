const ASSET_KIND_BY_CAPABILITY = {
  CHAT: "NOTEBOOK",
  RESEARCH: "NOTEBOOK",
  QUIZ: "QUESTION_BANK_DRAFT",
  SOLVE: "QUESTION_BANK_DRAFT",
};

const textHash = (value) => {
  let hash = 0;
  const input = String(value || "");
  for (let index = 0; index < input.length; index += 1) {
    hash = (hash * 31 + input.charCodeAt(index)) >>> 0;
  }
  return hash.toString(36);
};

export const normalizeSavedAsset = (item) => ({
  id: item?.id == null ? null : String(item.id),
  courseId: item?.courseId ?? null,
  sourceSessionId: item?.sourceSessionId ?? null,
  sourceTurnId: item?.sourceTurnId ?? null,
  sourceRequestId: item?.sourceRequestId || "",
  sourceCapability: String(item?.sourceCapability || "").toUpperCase(),
  kind: String(item?.kind || "").toUpperCase(),
  status: String(item?.status || "").toUpperCase(),
  title: String(item?.title || ""),
  selectedText: String(item?.selectedText || ""),
  createdAt: item?.createdAt || null,
  updatedAt: item?.updatedAt || null,
});

export const normalizeSavedAssetList = (payload) => {
  const list = Array.isArray(payload)
    ? payload
    : Array.isArray(payload?.items)
      ? payload.items
      : Array.isArray(payload?.records)
        ? payload.records
        : [];
  return list.map(normalizeSavedAsset).filter((item) => item.id);
};

export const normalizeTurnList = (payload) => {
  const list = Array.isArray(payload)
    ? payload
    : Array.isArray(payload?.items)
      ? payload.items
      : Array.isArray(payload?.records)
        ? payload.records
        : [];
  return list
    .map((turn) => ({
      id: turn?.id ?? null,
      requestId: String(turn?.requestId || ""),
      status: String(turn?.status || "").toUpperCase(),
      answer: String(turn?.answer || ""),
      resultPayload: turn?.resultPayload || "",
      completedAt: turn?.completedAt || null,
      createdAt: turn?.createdAt || null,
    }))
    .filter((turn) => turn.id != null && turn.requestId);
};

export const deriveTurnCapability = (turn) => {
  if (!turn?.resultPayload) return "CHAT";
  try {
    const payload =
      typeof turn.resultPayload === "string"
        ? JSON.parse(turn.resultPayload)
        : turn.resultPayload;
    if (payload?.kind === "RESEARCH_REPORT") return "RESEARCH";
    if (payload?.kind === "QUIZ_DRAFT") return "QUIZ";
    if (payload?.kind === "SOLVE_DRAFT") return "SOLVE";
  } catch {
    return "CHAT";
  }
  return "CHAT";
};

export const buildSavedAssetIntent = ({
  sessionId,
  requestId,
  kind,
  selectedText,
}) =>
  [
    "assistant-saved-asset",
    sessionId,
    requestId,
    kind,
    textHash(selectedText),
  ].join(":");

export const resolveLatestPersistedAssetSource = ({
  turns,
  expectedRequestId,
  selectedText,
}) => {
  const persisted = normalizeTurnList(turns).filter(
    (turn) => turn.status === "PERSISTED",
  );
  const latest = persisted.at(-1);
  if (!latest || latest.requestId !== expectedRequestId) {
    return {
      ok: false,
      reason: "stale",
    };
  }
  const capability = deriveTurnCapability(latest);
  const kind = ASSET_KIND_BY_CAPABILITY[capability];
  if (!kind) {
    return {
      ok: false,
      reason: "unsupported",
    };
  }
  if (kind === "NOTEBOOK" && !latest.answer.includes(selectedText)) {
    return {
      ok: false,
      reason: "selection",
    };
  }
  return {
    ok: true,
    turn: latest,
    capability,
    kind,
  };
};
