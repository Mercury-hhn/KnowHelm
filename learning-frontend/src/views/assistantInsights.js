export const buildAssistantInsights = ({
  t,
  messages,
  lastUserMessage,
  assistantEvidenceCount,
  isTyping,
}) => {
  const hasMessages = Array.isArray(messages) && messages.length > 0;
  const userText = lastUserMessage?.content?.trim() || "";

  const currentFocus = userText
    ? userText.length > 28
      ? `${userText.slice(0, 28)}...`
      : userText
    : t("assistant.workspace.insights.emptyFocus");

  const currentFocusHint = userText
    ? t("assistant.workspace.insights.focusHintActive")
    : t("assistant.workspace.insights.focusHintEmpty");

  const evidenceHint =
    !hasMessages || !lastUserMessage
      ? t("assistant.workspace.insights.evidenceHintPending")
      : assistantEvidenceCount > 0
        ? t("assistant.workspace.insights.evidenceHintReady", {
            count: assistantEvidenceCount,
          })
        : t("assistant.workspace.insights.evidenceHintEmpty");

  const nextAction = !hasMessages
    ? t("assistant.workspace.insights.nextActionStart")
    : isTyping
      ? t("assistant.workspace.insights.nextActionWait")
      : assistantEvidenceCount > 0
        ? t("assistant.workspace.insights.nextActionContinue")
        : t("assistant.workspace.insights.nextActionInspect");

  const nextActionHint = !hasMessages
    ? t("assistant.workspace.insights.nextActionStartHint")
    : isTyping
      ? t("assistant.workspace.insights.nextActionWaitHint")
      : assistantEvidenceCount > 0
        ? t("assistant.workspace.insights.nextActionContinueHint")
        : t("assistant.workspace.insights.nextActionInspectHint");

  const summary = !hasMessages
    ? t("assistant.workspace.insights.summaryEmpty")
    : t("assistant.workspace.insights.summaryActive", {
        messages: messages.length,
        evidence: assistantEvidenceCount,
      });

  return {
    currentFocus,
    currentFocusHint,
    evidenceHint,
    nextAction,
    nextActionHint,
    summary,
  };
};
