import http, { API_BASE } from "./http";
import { useAuthStore } from "../store/auth";
import { getCsrfToken } from "../utils/csrf";

export const listAssistantMemoryL1Traces = (courseId) =>
  http.get("/ai/assistant/memories/l1-traces", {
    params: courseId ? { courseId } : {},
  });

export const synthesizeCourseMemory = (courseId) =>
  http.post("/ai/assistant/memories/synthesize", { courseId });

export const getAssistantMemoryGraph = (courseId) =>
  http.get("/ai/assistant/memories/graph", {
    params: courseId ? { courseId } : {},
  });

export const requestAnswerNow = (sessionId, requestId) =>
  http.post(
    `/ai/assistant/sessions/${sessionId}/turns/${encodeURIComponent(requestId)}/answer-now`,
  );

export const continueAssistantTurn = (sessionId, requestId, payload = {}) =>
  http.post(
    `/ai/assistant/sessions/${sessionId}/turns/${encodeURIComponent(requestId)}/continue`,
    payload,
  );

function buildSseHeaders(json = true) {
  const headers = { Accept: "text/event-stream" };
  if (json) {
    headers["Content-Type"] = "application/json";
  }
  const auth = useAuthStore();
  if (auth?.token) {
    headers.Authorization = `Bearer ${auth.token}`;
  }
  const csrfToken = getCsrfToken();
  if (csrfToken) {
    headers["X-CSRF-TOKEN"] = csrfToken;
  }
  return headers;
}

async function consumeSseResponse(response, { onEvent, signal } = {}) {
  if (!response.ok) {
    const error = new Error(`SSE HTTP ${response.status}`);
    error.status = response.status;
    throw error;
  }
  if (!response.body || typeof response.body.getReader !== "function") {
    return null;
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";
  let donePayload = null;

  const flushBlock = (block) => {
    const lines = block.split(/\r?\n/);
    let eventName = "message";
    const dataLines = [];
    for (const line of lines) {
      if (line.startsWith("event:")) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith("data:")) {
        dataLines.push(line.slice(5).trimStart());
      }
    }
    if (!dataLines.length) return;
    const rawData = dataLines.join("\n");
    let parsed = rawData;
    try {
      parsed = JSON.parse(rawData);
    } catch {
      // keep raw string
    }
    if (eventName === "done") {
      donePayload = parsed;
    }
    onEvent?.(eventName, parsed);
  };

  while (true) {
    if (signal?.aborted) {
      await reader.cancel().catch(() => {});
      throw new DOMException("Aborted", "AbortError");
    }
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let idx;
    while ((idx = buffer.search(/\r?\n\r?\n/)) !== -1) {
      const sepMatch = buffer.slice(idx).match(/^\r?\n\r?\n/);
      const sepLen = sepMatch ? sepMatch[0].length : 2;
      const block = buffer.slice(0, idx);
      buffer = buffer.slice(idx + sepLen);
      if (block.trim()) {
        flushBlock(block);
      }
    }
  }
  if (buffer.trim()) {
    flushBlock(buffer);
  }
  return donePayload;
}

export const streamAssistantChat = async (payload, { signal, onEvent } = {}) => {
  const response = await fetch(`${API_BASE}/ai/assistant/chat/stream`, {
    method: "POST",
    headers: buildSseHeaders(true),
    body: JSON.stringify(payload),
    signal,
  });
  return consumeSseResponse(response, { onEvent, signal });
};

export const resumeAssistantTurn = async (
  sessionId,
  requestId,
  { signal, onEvent } = {},
) => {
  const response = await fetch(
    `${API_BASE}/ai/assistant/sessions/${sessionId}/turns/${encodeURIComponent(requestId)}/resume`,
    {
      method: "GET",
      headers: buildSseHeaders(false),
      signal,
    },
  );
  return consumeSseResponse(response, { onEvent, signal });
};
