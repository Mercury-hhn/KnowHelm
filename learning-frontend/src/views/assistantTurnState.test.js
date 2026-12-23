import { describe, expect, it } from "vitest";
import {
  createAssistantTurnToken,
  shouldAppendAssistantTurn,
  shouldCleanActiveTurn,
  stopAssistantTurnToken,
} from "./assistantTurnState";

describe("assistant turn state", () => {
  it("blocks a late successful assistant response after stop was requested", () => {
    const token = createAssistantTurnToken({
      epoch: 1,
      requestTurnId: "turn-stopped",
      sessionId: "session-a",
    });
    stopAssistantTurnToken(token);

    expect(
      shouldAppendAssistantTurn({
        activeSessionId: "session-a",
        activeToken: token,
        currentEpoch: 1,
        requestSessionId: "session-a",
        requestToken: token,
      }),
    ).toBe(false);
  });

  it("allows a normal successful assistant response and cleans only its own turn", () => {
    const token = createAssistantTurnToken({
      epoch: 2,
      requestTurnId: "turn-active",
      sessionId: "session-a",
    });

    expect(
      shouldAppendAssistantTurn({
        activeSessionId: "session-a",
        activeToken: token,
        currentEpoch: 2,
        requestSessionId: "session-a",
        requestToken: token,
      }),
    ).toBe(true);
    expect(
      shouldCleanActiveTurn({
        activeSessionId: "session-a",
        activeToken: token,
        currentEpoch: 2,
        requestSessionId: "session-a",
        requestToken: token,
      }),
    ).toBe(true);
  });

  it("keeps the next turn loading when an older stopped request settles late", () => {
    const oldToken = createAssistantTurnToken({
      epoch: 3,
      requestTurnId: "turn-stopped",
      sessionId: "session-a",
    });
    const nextToken = createAssistantTurnToken({
      epoch: 4,
      requestTurnId: "turn-next",
      sessionId: "session-a",
    });

    expect(
      shouldCleanActiveTurn({
        activeSessionId: "session-a",
        activeToken: nextToken,
        currentEpoch: 4,
        requestSessionId: "session-a",
        requestToken: oldToken,
      }),
    ).toBe(false);
  });

  it("does not deny a fresh request that reuses a stopped turn id", () => {
    const stoppedToken = createAssistantTurnToken({
      epoch: 5,
      requestTurnId: "turn-reused",
      sessionId: "session-a",
    });
    const reusedToken = createAssistantTurnToken({
      epoch: 6,
      requestTurnId: "turn-reused",
      sessionId: "session-a",
    });
    stopAssistantTurnToken(stoppedToken);

    expect(
      shouldAppendAssistantTurn({
        activeSessionId: "session-a",
        activeToken: reusedToken,
        currentEpoch: 6,
        requestSessionId: "session-a",
        requestToken: reusedToken,
      }),
    ).toBe(true);
  });

  it("rejects same-session late responses after the epoch moves on", () => {
    const oldToken = createAssistantTurnToken({
      epoch: 7,
      requestTurnId: "turn-old",
      sessionId: "session-a",
    });
    const nextToken = createAssistantTurnToken({
      epoch: 8,
      requestTurnId: "turn-next",
      sessionId: "session-a",
    });

    expect(
      shouldAppendAssistantTurn({
        activeSessionId: "session-a",
        activeToken: nextToken,
        currentEpoch: 8,
        requestSessionId: "session-a",
        requestToken: oldToken,
      }),
    ).toBe(false);
  });
});
