import http from "./http";

export const listAssistantSessions = (params = {}) =>
  http.get("/ai/assistant/sessions", { params });

export const getAssistantSession = (sessionId) =>
  http.get(`/ai/assistant/sessions/${sessionId}`);

export const createAssistantSession = (payload) =>
  http.post("/ai/assistant/sessions", payload);

export const updateAssistantSession = (sessionId, payload) =>
  http.put(`/ai/assistant/sessions/${sessionId}`, payload);

export const deleteAssistantSession = (sessionId) =>
  http.delete(`/ai/assistant/sessions/${sessionId}`);

export const listTrashedAssistantSessions = () =>
  http.get("/ai/assistant/sessions/trash");

export const restoreAssistantSession = (sessionId) =>
  http.post(`/ai/assistant/sessions/${sessionId}/restore`);

export const permanentlyDeleteAssistantSession = (sessionId) =>
  http.delete(`/ai/assistant/sessions/${sessionId}/permanent`);

export const updateAssistantSessionPinnedRefs = (sessionId, refs) =>
  http.put(`/ai/assistant/sessions/${sessionId}/pinned-refs`, refs);

export const listAssistantReferenceCandidates = (courseId, q = "") =>
  http.get("/ai/assistant/reference-candidates", {
    params: q ? { courseId, q } : { courseId },
  });

export const sendAssistantChat = (payload) =>
  http.post("/ai/assistant/chat", payload);

export const generateAssistantQuizDraft = (sessionId, payload) =>
  http.post(`/ai/assistant/sessions/${sessionId}/quiz-drafts`, payload);

export const listAssistantTurns = (sessionId) =>
  http.get(`/ai/assistant/sessions/${sessionId}/turns`);

export const saveAssistantAsset = (sessionId, payload, idempotencyKey) =>
  http.post(`/ai/assistant/sessions/${sessionId}/saved-assets`, payload, {
    headers: { "Idempotency-Key": idempotencyKey },
  });

export const listAssistantSavedAssets = (params = {}) =>
  http.get("/ai/assistant/saved-assets", { params });

export const softDeleteAssistantSavedAsset = (assetId) =>
  http.delete(`/ai/assistant/saved-assets/${assetId}`);

export const listTrashedAssistantSavedAssets = () =>
  http.get("/ai/assistant/saved-assets/trash");

export const restoreAssistantSavedAsset = (assetId) =>
  http.post(`/ai/assistant/saved-assets/${assetId}/restore`);

export const permanentlyDeleteAssistantSavedAsset = (assetId) =>
  http.delete(`/ai/assistant/saved-assets/${assetId}/permanent`);

export const listAssistantTurnActivities = (sessionId, requestId) =>
  http.get(
    `/ai/assistant/sessions/${sessionId}/turns/${encodeURIComponent(requestId)}/activities`,
  );

export const stopAssistantTurn = (sessionId, requestId) =>
  http.post(
    `/ai/assistant/sessions/${sessionId}/turns/${encodeURIComponent(requestId)}/stop`,
  );

export const listAssistantMemories = (params = {}) =>
  http.get("/ai/assistant/memories", { params });

export const confirmAssistantMemory = (memoryId) =>
  http.post(`/ai/assistant/memories/${memoryId}/confirm`);

export const updateAssistantMemory = (memoryId, payload) =>
  http.put(`/ai/assistant/memories/${memoryId}`, payload);

export const updateAssistantMemoryStatus = (memoryId, status) =>
  http.patch(`/ai/assistant/memories/${memoryId}/status`, { status });

export const deleteAssistantMemory = (memoryId) =>
  http.delete(`/ai/assistant/memories/${memoryId}`);

export const clearAssistantMemories = (params = {}) =>
  http.delete("/ai/assistant/memories", { params });

export {
  listAssistantMemoryL1Traces,
  synthesizeCourseMemory,
  getAssistantMemoryGraph,
  requestAnswerNow,
  continueAssistantTurn,
  streamAssistantChat,
  resumeAssistantTurn,
} from "./assistantStreamApi";
