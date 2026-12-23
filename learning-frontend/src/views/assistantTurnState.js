export const createAssistantTurnToken = ({
  requestTurnId,
  sessionId,
  epoch,
}) =>
  requestTurnId && sessionId
    ? {
        requestTurnId,
        sessionId: String(sessionId),
        epoch,
        stopped: false,
      }
    : null;

export const stopAssistantTurnToken = (token) => {
  if (token) token.stopped = true;
};

export const isCurrentAssistantTurnToken = ({
  activeSessionId,
  activeToken,
  currentEpoch,
  requestSessionId,
  requestToken,
}) =>
  Boolean(requestToken) &&
  requestToken === activeToken &&
  requestToken.epoch === currentEpoch &&
  !requestToken.stopped &&
  String(requestToken.sessionId) === String(requestSessionId) &&
  String(activeSessionId) === String(requestSessionId);

export const shouldAppendAssistantTurn = ({
  activeSessionId,
  activeToken,
  currentEpoch,
  requestSessionId,
  requestToken,
}) =>
  isCurrentAssistantTurnToken({
    activeSessionId,
    activeToken,
    currentEpoch,
    requestSessionId,
    requestToken,
  });

export const shouldCleanActiveTurn = ({
  activeSessionId,
  activeToken,
  currentEpoch,
  requestSessionId,
  requestToken,
}) =>
  Boolean(requestToken) &&
  requestToken === activeToken &&
  requestToken.epoch === currentEpoch &&
  String(requestToken.sessionId) === String(requestSessionId) &&
  String(activeSessionId) === String(requestSessionId);
