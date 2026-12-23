import { describe, expect, it, vi, beforeEach } from "vitest";
import http from "./http";
import {
  clearAssistantMemories,
  confirmAssistantMemory,
  deleteAssistantMemory,
  deleteAssistantSession,
  listAssistantSavedAssets,
  listAssistantTurnActivities,
  listAssistantTurns,
  listAssistantMemories,
  saveAssistantAsset,
  stopAssistantTurn,
  updateAssistantMemory,
  updateAssistantMemoryStatus,
} from "./assistantApi";

vi.mock("./http", () => ({
  default: {
    delete: vi.fn(),
    get: vi.fn(),
    patch: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
  },
}));

describe("assistant memory API", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("uses backend query params for listing and clearing memories", () => {
    const params = { scopeType: "course", courseId: 7, status: "active" };

    listAssistantMemories(params);
    clearAssistantMemories(params);

    expect(http.get).toHaveBeenCalledWith("/ai/assistant/memories", { params });
    expect(http.delete).toHaveBeenCalledWith("/ai/assistant/memories", {
      params,
    });
  });

  it("uses item endpoints for confirm, edit, status changes, and delete", () => {
    confirmAssistantMemory("m1");
    updateAssistantMemory("m1", { content: "Use examples" });
    updateAssistantMemoryStatus("m1", "deactivated");
    deleteAssistantMemory("m1");

    expect(http.post).toHaveBeenCalledWith("/ai/assistant/memories/m1/confirm");
    expect(http.put).toHaveBeenCalledWith("/ai/assistant/memories/m1", {
      content: "Use examples",
    });
    expect(http.patch).toHaveBeenCalledWith(
      "/ai/assistant/memories/m1/status",
      { status: "deactivated" },
    );
    expect(http.delete).toHaveBeenCalledWith("/ai/assistant/memories/m1");
  });

  it("uses durable turn and activity endpoints with encoded request ids", () => {
    listAssistantTurns(11);
    listAssistantTurnActivities(11, "turn/a");
    stopAssistantTurn(11, "turn/a");

    expect(http.get).toHaveBeenCalledWith("/ai/assistant/sessions/11/turns");
    expect(http.get).toHaveBeenCalledWith(
      "/ai/assistant/sessions/11/turns/turn%2Fa/activities",
    );
    expect(http.post).toHaveBeenCalledWith(
      "/ai/assistant/sessions/11/turns/turn%2Fa/stop",
    );
  });

  it("uses the existing session delete endpoint", () => {
    deleteAssistantSession(11);

    expect(http.delete).toHaveBeenCalledWith("/ai/assistant/sessions/11");
  });

  it("uses saved-assets endpoints with an idempotency header", () => {
    const payload = {
      sourceTurnId: 91,
      kind: "NOTEBOOK",
      title: "Notebook",
      selectedText: "trusted text",
    };

    saveAssistantAsset(11, payload, "asset-intent-1");
    listAssistantSavedAssets({ courseId: 7, kind: "NOTEBOOK" });

    expect(http.post).toHaveBeenCalledWith(
      "/ai/assistant/sessions/11/saved-assets",
      payload,
      { headers: { "Idempotency-Key": "asset-intent-1" } },
    );
    expect(http.get).toHaveBeenCalledWith("/ai/assistant/saved-assets", {
      params: { courseId: 7, kind: "NOTEBOOK" },
    });
  });
});
