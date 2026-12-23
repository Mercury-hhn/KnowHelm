import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";

const httpGet = vi.fn();
const routerReplace = vi.fn();
const routeState = reactive({ path: "/assistant", query: {}, hash: "" });
const authState = reactive({
  profile: { id: 1, nickname: "Student", username: "student" },
  token: "token-a",
  accountRevision: 0,
});

const listAssistantSessions = vi.fn();
const getAssistantSession = vi.fn();
const createAssistantSession = vi.fn();
const updateAssistantSession = vi.fn();
const listAssistantTurns = vi.fn();
const listAssistantSavedAssets = vi.fn();
const listAssistantMemories = vi.fn();
const streamAssistantChat = vi.fn();
const continueAssistantTurn = vi.fn();
const stopAssistantTurn = vi.fn();
const sendAssistantChat = vi.fn();

vi.mock("vue-router", () => ({
  useRouter: () => ({ push: vi.fn(), replace: routerReplace }),
  useRoute: () => routeState,
}));

vi.mock("@/store/auth", () => ({
  useAuthStore: () => authState,
}));

vi.mock("@/api/http", () => ({
  API_BASE: "/api",
  default: { get: (...args) => httpGet(...args) },
}));

vi.mock("@/api/assistantApi", () => ({
  listAssistantSessions: (...args) => listAssistantSessions(...args),
  getAssistantSession: (...args) => getAssistantSession(...args),
  createAssistantSession: (...args) => createAssistantSession(...args),
  updateAssistantSession: (...args) => updateAssistantSession(...args),
  deleteAssistantSession: vi.fn(),
  listTrashedAssistantSessions: vi.fn().mockResolvedValue({ data: { data: [] } }),
  restoreAssistantSession: vi.fn(),
  permanentlyDeleteAssistantSession: vi.fn(),
  updateAssistantSessionPinnedRefs: vi.fn(),
  listAssistantReferenceCandidates: vi.fn(),
  sendAssistantChat: (...args) => sendAssistantChat(...args),
  streamAssistantChat: (...args) => streamAssistantChat(...args),
  resumeAssistantTurn: vi.fn(),
  requestAnswerNow: vi.fn(),
  continueAssistantTurn: (...args) => continueAssistantTurn(...args),
  generateAssistantQuizDraft: vi.fn(),
  stopAssistantTurn: (...args) => stopAssistantTurn(...args),
  listAssistantSavedAssets: (...args) => listAssistantSavedAssets(...args),
  listTrashedAssistantSavedAssets: vi.fn().mockResolvedValue({ data: { data: [] } }),
  restoreAssistantSavedAsset: vi.fn(),
  permanentlyDeleteAssistantSavedAsset: vi.fn(),
  softDeleteAssistantSavedAsset: vi.fn(),
  listAssistantMemories: (...args) => listAssistantMemories(...args),
  listAssistantMemoryL1Traces: vi.fn().mockResolvedValue({ data: { data: [] } }),
  synthesizeCourseMemory: vi.fn(),
  getAssistantMemoryGraph: vi.fn(),
  listAssistantTurns: (...args) => listAssistantTurns(...args),
  saveAssistantAsset: vi.fn(),
  clearAssistantMemories: vi.fn(),
  confirmAssistantMemory: vi.fn(),
  deleteAssistantMemory: vi.fn(),
  updateAssistantMemory: vi.fn(),
  updateAssistantMemoryStatus: vi.fn(),
}));

vi.mock("@/api/assistantStreamApi", () => ({
  streamAssistantChat: (...args) => streamAssistantChat(...args),
  resumeAssistantTurn: vi.fn(),
  requestAnswerNow: vi.fn(),
  continueAssistantTurn: (...args) => continueAssistantTurn(...args),
  listAssistantMemoryL1Traces: vi.fn().mockResolvedValue({ data: { data: [] } }),
  synthesizeCourseMemory: vi.fn(),
  getAssistantMemoryGraph: vi.fn(),
}));

vi.mock("@/hooks/useAssistantMotion", () => ({
  useAssistantMotion: () => ({
    messageEnter: vi.fn(),
    saveFeedback: vi.fn(),
  }),
}));

import Assistant from "../Assistant.vue";

const i18n = createI18n({
  legacy: false,
  locale: "zh-CN",
  messages: { "zh-CN": zhCN },
});

const flushPromises = () => new Promise((r) => setTimeout(r, 15));

describe("M2 Assistant Streaming Abort & Truncation Continuation", () => {
  const apps = [];

  beforeEach(() => {
    vi.clearAllMocks();
    authState.profile = { id: 1, nickname: "Student", username: "student" };
    authState.token = "token-a";
    authState.accountRevision = 0;

    httpGet.mockResolvedValue({ data: { data: [{ id: 100, title: "算法设计" }] } });
    listAssistantSessions.mockResolvedValue({
      data: { data: [{ id: "11", courseId: 100, title: "Session A", messages: [] }] },
    });
    getAssistantSession.mockResolvedValue({
      data: { data: { id: "11", courseId: 100, title: "Session A", messages: [] } },
    });
    updateAssistantSession.mockResolvedValue({
      data: { data: { id: "11", courseId: 100, title: "Session A", messages: [] } },
    });
    listAssistantTurns.mockResolvedValue({ data: { data: [] } });
    listAssistantSavedAssets.mockResolvedValue({ data: { data: [] } });
    listAssistantMemories.mockResolvedValue({ data: { data: [] } });
  });

  afterEach(() => {
    while (apps.length) {
      const { app, host } = apps.pop();
      app.unmount();
      host.remove();
    }
  });

  function mountAssistant() {
    const host = document.createElement("div");
    document.body.appendChild(host);
    const app = createApp({ render: () => h(Assistant) });
    app.use(i18n);
    app.component("el-input", {
      props: ["modelValue"],
      emits: ["update:modelValue"],
      template:
        '<textarea class="composer-el" :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)" />',
    });
    app.component("el-dialog", { template: "<div><slot /></div>" });
    app.mount(host);
    apps.push({ app, host });
    return host;
  }

  it("aborts active SSE stream on account switch and supports truncation continuation", async () => {
    let capturedSignal = null;
    streamAssistantChat.mockImplementationOnce(async (_payload, { signal, onEvent }) => {
      capturedSignal = signal;
      onEvent("delta", { delta: "第一部分输出" });
      await new Promise((resolve) => setTimeout(resolve, 60));
      if (!signal.aborted) {
        onEvent("done", { answer: "第一部分输出", finishReason: "stop" });
      }
    });

    const host = mountAssistant();
    await flushPromises();
    await flushPromises();

    const textarea = host.querySelector(".composer-el");
    textarea.value = "请讲解分治法";
    textarea.dispatchEvent(new Event("input"));
    await nextTick();

    host.querySelector(".composer-send").click();
    await flushPromises();

    expect(streamAssistantChat).toHaveBeenCalledTimes(1);
    expect(capturedSignal).not.toBeNull();
    expect(capturedSignal.aborted).toBe(false);

    // Switch account -> active SSE AbortController must abort immediately
    authState.profile = { id: 2, nickname: "Other", username: "other" };
    authState.token = "token-b";
    authState.accountRevision += 1;
    await flushPromises();
    expect(capturedSignal.aborted).toBe(true);

    // Next truncated turn renders continue banner & appends continuation answer
    streamAssistantChat.mockImplementationOnce(async (_payload, { onEvent }) => {
      onEvent("delta", { delta: "初始半截回答" });
      onEvent("done", {
        turnId: 91,
        answer: "初始半截回答",
        finishReason: "length",
        truncated: true,
      });
    });
    continueAssistantTurn.mockResolvedValueOnce({
      data: {
        data: {
          requestId: "req-cont",
          continuationOfTurnId: 91,
          response: { answer: "续写补全部分。", finishReason: "stop", truncated: false },
        },
      },
    });

    textarea.value = "长回答 [MOCK_TRUNCATE]";
    textarea.dispatchEvent(new Event("input"));
    await nextTick();
    host.querySelector(".composer-send").click();
    await flushPromises();
    await flushPromises();

    expect(host.textContent).toContain("初始半截回答");
    expect(host.textContent).toContain("继续生成");

    const contBtn = Array.from(host.querySelectorAll("button")).find((b) =>
      b.textContent.includes("继续生成"),
    );
    contBtn.click();
    await flushPromises();
    await flushPromises();

    expect(continueAssistantTurn).toHaveBeenCalledTimes(1);
    expect(host.textContent).toContain("续写补全部分。");
    expect(host.querySelector(".message-truncation-bar")).toBeNull();
  });
});
