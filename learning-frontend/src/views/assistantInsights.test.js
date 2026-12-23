import { describe, it, expect } from "vitest";
import { buildAssistantInsights } from "./assistantInsights";

const t = (key, params = {}) => {
  const dict = {
    "assistant.workspace.insights.emptyFocus": "等待问题",
    "assistant.workspace.insights.focusHintActive":
      "这是最近一条用户问题，助手会围绕它继续回答。",
    "assistant.workspace.insights.focusHintEmpty":
      "先输入问题，摘要会自动追踪本轮主题。",
    "assistant.workspace.insights.evidenceHintPending":
      "还没有返回结果，证据会在回答完成后出现。",
    "assistant.workspace.insights.evidenceHintEmpty":
      "本轮还没有找到可展开的课程依据。",
    "assistant.workspace.insights.evidenceHintReady": `本轮已经关联 ${params.count} 条课程依据。`,
    "assistant.workspace.insights.nextActionStart": "先提问",
    "assistant.workspace.insights.nextActionStartHint":
      "从一个问题开始，助手会给出回答和可追踪依据。",
    "assistant.workspace.insights.nextActionWait": "等待回答",
    "assistant.workspace.insights.nextActionWaitHint":
      "当前问题还在处理，先等本轮完成。",
    "assistant.workspace.insights.nextActionInspect": "查看证据",
    "assistant.workspace.insights.nextActionInspectHint":
      "回答已经回来，但还没有证据，建议先核对课程材料。",
    "assistant.workspace.insights.nextActionContinue": "继续追问",
    "assistant.workspace.insights.nextActionContinueHint":
      "可以继续追问、缩小范围或转成练习。",
    "assistant.workspace.insights.summaryEmpty":
      "先发起一个问题，这里会显示当前问题、证据数量和下一步建议。",
    "assistant.workspace.insights.summaryActive": `已记录 ${params.messages} 条消息，当前收集到 ${params.evidence} 条证据。`,
  };
  return dict[key];
};

describe("buildAssistantInsights", () => {
  it("returns the empty-state guidance before the first question", () => {
    const result = buildAssistantInsights({
      t,
      messages: [],
      lastUserMessage: null,
      assistantEvidenceCount: 0,
      isTyping: false,
    });

    expect(result.currentFocus).toBe("等待问题");
    expect(result.evidenceHint).toBe(
      "还没有返回结果，证据会在回答完成后出现。",
    );
    expect(result.nextAction).toBe("先提问");
    expect(result.summary).toBe(
      "先发起一个问题，这里会显示当前问题、证据数量和下一步建议。",
    );
  });

  it("summarizes the current thread and follow-up action when evidence exists", () => {
    const result = buildAssistantInsights({
      t,
      messages: [
        { role: "user", content: "请总结这门课最近一章的核心知识点" },
        { role: "assistant", content: "答案" },
      ],
      lastUserMessage: {
        role: "user",
        content: "请总结这门课最近一章的核心知识点",
      },
      assistantEvidenceCount: 2,
      isTyping: false,
    });

    expect(result.currentFocus).toBe("请总结这门课最近一章的核心知识点");
    expect(result.evidenceHint).toBe("本轮已经关联 2 条课程依据。");
    expect(result.nextAction).toBe("继续追问");
    expect(result.summary).toBe("已记录 2 条消息，当前收集到 2 条证据。");
  });
});
