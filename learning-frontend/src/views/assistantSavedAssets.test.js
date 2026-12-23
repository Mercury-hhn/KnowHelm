import { describe, expect, it } from "vitest";
import {
  buildSavedAssetIntent,
  normalizeSavedAssetList,
  resolveLatestPersistedAssetSource,
} from "./assistantSavedAssets";

describe("assistant saved-assets contract", () => {
  it("normalizes saved asset API envelopes", () => {
    expect(
      normalizeSavedAssetList({
        items: [
          {
            id: 1,
            sourceCapability: "chat",
            kind: "notebook",
            status: "saved",
            title: "Notebook",
          },
        ],
      }),
    ).toEqual([
      expect.objectContaining({
        id: "1",
        sourceCapability: "CHAT",
        kind: "NOTEBOOK",
        status: "SAVED",
        title: "Notebook",
      }),
    ]);
  });

  it("selects only the latest server PERSISTED turn with the expected request id", () => {
    const result = resolveLatestPersistedAssetSource({
      expectedRequestId: "turn-2",
      selectedText: "trusted answer",
      turns: [
        {
          id: 90,
          requestId: "turn-1",
          status: "PERSISTED",
          answer: "old trusted answer",
        },
        {
          id: 91,
          requestId: "turn-2",
          status: "PERSISTED",
          answer: "latest trusted answer",
          resultPayload: JSON.stringify({ answer: "latest trusted answer" }),
        },
      ],
    });

    expect(result).toEqual(
      expect.objectContaining({
        ok: true,
        capability: "CHAT",
        kind: "NOTEBOOK",
        turn: expect.objectContaining({ id: 91, requestId: "turn-2" }),
      }),
    );
  });

  it("fails closed instead of inferring from messages, order, or similar text", () => {
    expect(
      resolveLatestPersistedAssetSource({
        expectedRequestId: "turn-2",
        selectedText: "trusted answer",
        turns: [
          {
            id: 91,
            requestId: "turn-1",
            status: "PERSISTED",
            answer: "trusted answer",
          },
        ],
      }),
    ).toEqual({ ok: false, reason: "stale" });
    expect(
      resolveLatestPersistedAssetSource({
        expectedRequestId: "turn-2",
        selectedText: "trusted answer",
        turns: [
          {
            id: 92,
            requestId: "turn-2",
            status: "RUNNING",
            answer: "trusted answer",
          },
        ],
      }),
    ).toEqual({ ok: false, reason: "stale" });
    expect(
      resolveLatestPersistedAssetSource({
        expectedRequestId: "turn-2",
        selectedText: "client-only text",
        turns: [
          {
            id: 93,
            requestId: "turn-2",
            status: "PERSISTED",
            answer: "server answer",
          },
        ],
      }),
    ).toEqual({ ok: false, reason: "selection" });
  });

  it("uses server payload capability for question-bank drafts without trusting client drafts", () => {
    const result = resolveLatestPersistedAssetSource({
      expectedRequestId: "quiz-1",
      selectedText: "ignored client text",
      turns: [
        {
          id: 101,
          requestId: "quiz-1",
          status: "PERSISTED",
          answer: "quiz draft ready",
          resultPayload: JSON.stringify({
            kind: "QUIZ_DRAFT",
            questions: [{ stem: "Q", answer: "A" }],
          }),
        },
      ],
    });

    expect(result).toEqual(
      expect.objectContaining({
        ok: true,
        capability: "QUIZ",
        kind: "QUESTION_BANK_DRAFT",
      }),
    );
  });

  it("keeps duplicate clicks on the same user intent idempotent", () => {
    const first = buildSavedAssetIntent({
      sessionId: 11,
      requestId: "turn-2",
      kind: "NOTEBOOK",
      selectedText: "trusted answer",
    });
    const second = buildSavedAssetIntent({
      sessionId: 11,
      requestId: "turn-2",
      kind: "NOTEBOOK",
      selectedText: "trusted answer",
    });
    const nextAnswer = buildSavedAssetIntent({
      sessionId: 11,
      requestId: "turn-3",
      kind: "NOTEBOOK",
      selectedText: "trusted answer",
    });

    expect(second).toBe(first);
    expect(nextAnswer).not.toBe(first);
  });
});
