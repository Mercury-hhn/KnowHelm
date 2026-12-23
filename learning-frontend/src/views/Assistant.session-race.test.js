import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Assistant from "./Assistant.vue";

const httpGet = vi.fn();
const routerPush = vi.fn();
const routerReplace = vi.fn();
const routeState = reactive({ path: "/assistant", query: {}, hash: "" });
const listAssistantSessions = vi.fn();
const getAssistantSession = vi.fn();
const createAssistantSession = vi.fn();
const updateAssistantSession = vi.fn();
const deleteAssistantSession = vi.fn();
const sendAssistantChat = vi.fn();
const generateAssistantQuizDraft = vi.fn();
const stopAssistantTurn = vi.fn();
const listAssistantSavedAssets = vi.fn();
const listAssistantMemories = vi.fn();
const listAssistantTurns = vi.fn();
const saveAssistantAsset = vi.fn();
const clearAssistantMemories = vi.fn();
const confirmAssistantMemory = vi.fn();
const deleteAssistantMemory = vi.fn();
const authState = reactive({
  profile: { id: 1, nickname: "Student", username: "student" },
  token: "account-a",
  accountRevision: 0,
});

vi.mock("vue-router", () => ({
  useRouter: () => ({
    push: routerPush,
    replace: routerReplace,
  }),
  useRoute: () => routeState,
}));

vi.mock("../store/auth", () => ({
  useAuthStore: () => authState,
}));

vi.mock("../api/http", () => ({
  default: {
    get: (...args) => httpGet(...args),
  },
}));

vi.mock("../api/assistantApi", () => ({
  listAssistantSessions: (...args) => listAssistantSessions(...args),
  getAssistantSession: (...args) => getAssistantSession(...args),
  createAssistantSession: (...args) => createAssistantSession(...args),
  updateAssistantSession: (...args) => updateAssistantSession(...args),
  deleteAssistantSession: (...args) => deleteAssistantSession(...args),
  sendAssistantChat: (...args) => sendAssistantChat(...args),
  generateAssistantQuizDraft: (...args) => generateAssistantQuizDraft(...args),
  stopAssistantTurn: (...args) => stopAssistantTurn(...args),
  listAssistantSavedAssets: (...args) => listAssistantSavedAssets(...args),
  listAssistantMemories: (...args) => listAssistantMemories(...args),
  listAssistantTurns: (...args) => listAssistantTurns(...args),
  saveAssistantAsset: (...args) => saveAssistantAsset(...args),
  clearAssistantMemories: (...args) => clearAssistantMemories(...args),
  confirmAssistantMemory: (...args) => confirmAssistantMemory(...args),
  deleteAssistantMemory: (...args) => deleteAssistantMemory(...args),
  updateAssistantMemory: vi.fn(),
  updateAssistantMemoryStatus: vi.fn(),
}));

vi.mock("../hooks/useAssistantMotion", () => ({
  useAssistantMotion: () => ({
    messageEnter: vi.fn(),
    saveFeedback: vi.fn(),
  }),
}));

vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: {
    name: "StudentCourseContext",
    template: '<section data-testid="student-course-context" />',
  },
}));

vi.mock("@/components/assistant/AssistantMemoryPanel.vue", () => ({
  default: {
    name: "AssistantMemoryPanel",
    props: [
      "memories",
      "scope",
      "status",
      "loading",
      "clearBusy",
      "error",
      "successMessage",
    ],
    emits: ["refresh", "filter-change", "clear", "confirm", "delete"],
    template: `<section data-testid="assistant-memory-panel" :data-loading="loading" :data-error="error">
      <span v-for="memory in memories" :key="memory.id">{{ memory.content }}</span>
      <span>{{ successMessage }}</span>
      <button @click="$emit('refresh')">Refresh memories</button>
      <button @click="$emit('filter-change', { scope: 'ACCOUNT', status: 'ALL' })">Account memories</button>
      <button @click="$emit('filter-change', { scope: 'COURSE', status: 'ALL' })">Course memories</button>
      <button @click="$emit('clear')">Clear memories</button>
      <button @click="$emit('confirm', memories[0])">Confirm memory</button>
      <button @click="$emit('delete', memories[0])">Delete memory</button>
    </section>`,
  },
}));

vi.mock("@/components/assistant/AssistantSavedAssetsPanel.vue", () => ({
  default: {
    name: "AssistantSavedAssetsPanel",
    props: ["assets", "loading", "error", "successMessage"],
    emits: ["refresh"],
    template: `<section data-testid="assistant-saved-assets-panel" :data-loading="loading" :data-error="error">
      <span v-for="asset in assets" :key="asset.id">{{ asset.title }}</span>
      <span>{{ successMessage }}</span>
      <button @click="$emit('refresh')">Refresh assets</button>
    </section>`,
  },
}));

vi.mock("@/components/ui/EvidenceCards.vue", () => ({
  default: {
    name: "EvidenceCards",
    props: { items: { type: Array, default: () => [] } },
    template:
      '<section data-testid="evidence-cards" :data-invalid="items.filter(item => item.valid === false).length" />',
  },
}));

vi.mock("@/components/VoiceInput.vue", () => ({
  default: {
    name: "VoiceInput",
    template: '<span data-testid="voice-input" />',
  },
}));

vi.mock("element-plus", () => ({
  ElMessage: {
    error: vi.fn(),
    info: vi.fn(),
    success: vi.fn(),
    warning: vi.fn(),
  },
  ElMessageBox: {
    confirm: vi.fn(),
    prompt: vi.fn(),
  },
}));

const ElInputStub = defineComponent({
  name: "ElInput",
  props: {
    modelValue: {
      type: String,
      default: "",
    },
  },
  emits: ["update:modelValue"],
  setup(props, { emit, expose }) {
    const textarea = document.createElement("textarea");
    expose({ textarea });
    return () =>
      h("textarea", {
        value: props.modelValue,
        onInput: (event) => emit("update:modelValue", event.target.value),
      });
  },
});

const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((promiseResolve, promiseReject) => {
    resolve = promiseResolve;
    reject = promiseReject;
  });
  return { promise, reject, resolve };
};

const flushPromises = () => new Promise((resolve) => setTimeout(resolve, 0));

const waitFor = async (assertion) => {
  let lastError;
  for (let index = 0; index < 20; index += 1) {
    try {
      assertion();
      return;
    } catch (error) {
      lastError = error;
      await flushPromises();
      await nextTick();
    }
  }
  throw lastError;
};

const sessions = [
  {
    id: "101",
    courseId: 7,
    title: "Session A",
    messages: [{ role: "user", content: "A existing" }],
  },
  {
    id: "202",
    courseId: 7,
    title: "Session B",
    messages: [{ role: "user", content: "B existing" }],
  },
];

const mountAssistant = () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(Assistant);
  app.use(
    createI18n({
      fallbackWarn: false,
      legacy: false,
      locale: "en",
      messages: { en: {} },
      missingWarn: false,
    }),
  );
  app.component("ElInput", ElInputStub);
  app.mount(host);
  return { app, host };
};

const findButton = (host, text) =>
  Array.from(host.querySelectorAll("button")).find((button) =>
    button.textContent.includes(text),
  );

const setComposerText = async (host, value) => {
  const textarea = host.querySelector("textarea");
  textarea.value = value;
  textarea.dispatchEvent(new window.Event("input", { bubbles: true }));
  await nextTick();
};

const applyRouteLocation = (location = {}) => {
  if (typeof location === "string") {
    routeState.path = location;
    routeState.query = {};
    routeState.hash = "";
    return;
  }
  if (location.path) routeState.path = location.path;
  if (Object.prototype.hasOwnProperty.call(location, "query")) {
    routeState.query = { ...(location.query || {}) };
  }
  if (Object.prototype.hasOwnProperty.call(location, "hash")) {
    routeState.hash = location.hash || "";
  }
};

describe("Assistant session race guards", () => {
  beforeEach(() => {
    generateAssistantQuizDraft.mockReset();
    authState.profile = { id: 1, nickname: "Student", username: "student" };
    authState.token = "account-a";
    authState.accountRevision = 0;
    saveAssistantAsset.mockReset();
    clearAssistantMemories.mockReset();
    confirmAssistantMemory.mockReset();
    deleteAssistantMemory.mockReset();
    vi.stubGlobal("crypto", {
      randomUUID: vi
        .fn()
        .mockReturnValueOnce("turn-A")
        .mockReturnValue("turn-next"),
    });
    vi.stubGlobal("matchMedia", () => ({ matches: true }));
    routerPush.mockImplementation(async (location) => {
      applyRouteLocation(location);
      return location;
    });
    routerReplace.mockImplementation(async (location) => {
      applyRouteLocation(location);
      return location;
    });
    httpGet.mockResolvedValue({
      data: { data: [{ id: 7, title: "Data Structures" }] },
    });
    listAssistantSessions.mockResolvedValue({ data: { data: sessions } });
    getAssistantSession.mockImplementation((id) => {
      const session = sessions.find((item) => item.id === String(id));
      return Promise.resolve({ data: { data: session } });
    });
    updateAssistantSession.mockResolvedValue({ data: { data: sessions[0] } });
    listAssistantSavedAssets.mockResolvedValue({ data: { data: [] } });
    listAssistantMemories.mockResolvedValue({ data: { data: [] } });
    listAssistantTurns.mockResolvedValue({ data: { data: [] } });
    createAssistantSession.mockResolvedValue({ data: { data: sessions[0] } });
    stopAssistantTurn.mockResolvedValue({ data: { code: 0 } });
    deleteAssistantSession.mockResolvedValue({ data: { data: null } });
    routeState.path = "/assistant";
    routeState.query = {};
    routeState.hash = "";
  });

  const quizDraft = (requestId = "turn-A") => ({
    kind: "QUIZ_DRAFT",
    status: "PERSISTED",
    turnId: 881,
    requestId,
    courseId: 7,
    answer: "Review this practice draft.",
    questions: [
      {
        type: "choice",
        stem: "Queue order?",
        options: ["A. First in", "B. Last in"],
        answer: "A",
        explanation: "A queue is FIFO.",
        citationIds: ["e1"],
      },
    ],
    evidence: [
      {
        evidenceId: "e1",
        title: "Queue source",
        snippet: "A queue is FIFO.",
        courseId: 7,
      },
    ],
  });

  it("generates through the existing turn lifecycle and saves only after explicit confirmation", async () => {
    const pending = deferred();
    generateAssistantQuizDraft.mockReturnValue(pending.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "assistant.workspace.draft.start").click();
    await setComposerText(host, "Queue practice");
    host.querySelector(".composer-send").click();
    host.querySelector(".composer-send").click();
    await flushPromises();
    expect(generateAssistantQuizDraft).toHaveBeenCalledTimes(1);
    expect(generateAssistantQuizDraft).toHaveBeenCalledWith("101", {
      requestId: "turn-A",
      courseId: 7,
      topic: "Queue practice",
      count: 3,
    });
    expect(host.querySelector(".composer-stop")).not.toBeNull();
    pending.resolve({ data: { data: quizDraft() } });
    await flushPromises();
    await flushPromises();
    expect(host.textContent).toContain("Queue order?");
    expect(saveAssistantAsset).not.toHaveBeenCalled();
    expect(
      updateAssistantSession.mock.calls.every(([, body]) => !body.messages),
    ).toBe(true);
    listAssistantTurns.mockResolvedValue({
      data: {
        data: [
          {
            id: 881,
            sessionId: 101,
            requestId: "turn-A",
            status: "PERSISTED",
            answer: quizDraft().answer,
            resultPayload: JSON.stringify(quizDraft()),
          },
        ],
      },
    });
    saveAssistantAsset.mockResolvedValue({
      data: {
        data: {
          id: 991,
          courseId: 7,
          sourceTurnId: 881,
          sourceRequestId: "turn-A",
          kind: "QUESTION_BANK_DRAFT",
          status: "DRAFT",
          title: "Queue practice",
        },
      },
    });
    host.querySelector("[data-save-asset-trigger]").click();
    await flushPromises();
    await flushPromises();
    expect(saveAssistantAsset).toHaveBeenCalledWith(
      "101",
      expect.objectContaining({
        sourceTurnId: 881,
        kind: "QUESTION_BANK_DRAFT",
        selectedText: null,
      }),
      expect.any(String),
    );
    app.unmount();
  });

  it("stops a quiz request and discards its late result", async () => {
    const pending = deferred();
    generateAssistantQuizDraft.mockReturnValue(pending.promise);
    stopAssistantTurn.mockResolvedValue({
      data: { data: { status: "STOPPED" } },
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "assistant.workspace.draft.start").click();
    await setComposerText(host, "Late queue");
    host.querySelector(".composer-send").click();
    await flushPromises();
    host.querySelector(".composer-stop").click();
    await flushPromises();
    expect(stopAssistantTurn).toHaveBeenCalledWith("101", "turn-A");
    pending.resolve({ data: { data: quizDraft() } });
    await flushPromises();
    await flushPromises();
    expect(host.querySelector("[data-quiz-draft]")).toBeNull();
    expect(host.querySelector("[data-save-asset-trigger]")).toBeNull();
    app.unmount();
  });

  it("restores a typed draft only on its exact durable message ID, leaving a later chat unchanged", async () => {
    getAssistantSession.mockResolvedValue({
      data: {
        data: {
          ...sessions[0],
          messages: [
            {
              role: "assistant",
              content: "Draft response",
              turnId: 881,
              evidence: [
                {
                  ...quizDraft().evidence[0],
                  valid: false,
                  invalidReason: "KNOWLEDGE_ENTITY_MISSING",
                },
              ],
            },
            { role: "assistant", content: "Later plain chat", turnId: 882 },
          ],
        },
      },
    });
    listAssistantTurns.mockResolvedValue({
      data: {
        data: [
          {
            id: 881,
            sessionId: 101,
            requestId: "q1",
            status: "PERSISTED",
            resultPayload: JSON.stringify(quizDraft()),
          },
          {
            id: 882,
            sessionId: 101,
            requestId: "c2",
            status: "PERSISTED",
            answer: "Later plain chat",
            resultPayload: "{}",
          },
        ],
      },
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    const messages = host.querySelectorAll(".message.assistant");
    expect(messages[0].querySelector("[data-quiz-draft]")).not.toBeNull();
    expect(
      messages[0].querySelector(
        "[data-quiz-draft] [data-testid=evidence-cards]",
      ).dataset.invalid,
    ).toBe("1");
    expect(messages[1].querySelector("[data-quiz-draft]")).toBeNull();
    expect(messages[1].textContent).toContain("Later plain chat");
    app.unmount();
  });

  it.each([
    [403, "forbidden", "denied"],
    [409, "ASSISTANT_QUIZ_DRAFT_EVIDENCE_REQUIRED", "noEvidence"],
    [409, "ASSISTANT_QUIZ_DRAFT_OUTPUT_INVALID", "invalidOutput"],
    [503, "unavailable", "unavailable"],
  ])(
    "keeps draft failure %s/%s explicit and unsaveable",
    async (code, msg, label) => {
      generateAssistantQuizDraft.mockRejectedValue({
        response: { data: { code, msg } },
      });
      const { app, host } = mountAssistant();
      await flushPromises();
      await flushPromises();
      findButton(host, "assistant.workspace.draft.start").click();
      await setComposerText(host, "Queue practice");
      host.querySelector(".composer-send").click();
      await flushPromises();
      await flushPromises();
      expect(host.textContent).toContain(`assistant.workspace.draft.${label}`);
      expect(host.querySelector("[data-save-asset-trigger]")).toBeNull();
      expect(saveAssistantAsset).not.toHaveBeenCalled();
      app.unmount();
    },
  );

  it("does not restore typed state from an old session after its source read arrives late", async () => {
    const slow = deferred();
    listAssistantTurns.mockImplementation((id) =>
      String(id) === "101"
        ? slow.promise
        : Promise.resolve({ data: { data: [] } }),
    );
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "Session B").click();
    await flushPromises();
    slow.resolve({
      data: {
        data: [
          {
            id: 881,
            sessionId: 101,
            requestId: "q1",
            status: "PERSISTED",
            resultPayload: JSON.stringify(quizDraft()),
          },
        ],
      },
    });
    await flushPromises();
    await flushPromises();
    expect(host.textContent).toContain("B existing");
    expect(host.querySelector("[data-quiz-draft]")).toBeNull();
    expect(host.querySelector("[data-save-asset-trigger]")).toBeNull();
    app.unmount();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.clearAllMocks();
    document.body.innerHTML = "";
  });

  const viewportComposer = async () => {
    const viewport = new window.EventTarget();
    Object.assign(viewport, { height: 844, offsetTop: 0 });
    const frames = new Map();
    let frameId = 0;
    const scroll = vi.fn();
    vi.stubGlobal("innerWidth", 390);
    vi.stubGlobal("innerHeight", 844);
    vi.stubGlobal("visualViewport", viewport);
    vi.stubGlobal("scrollBy", scroll);
    vi.stubGlobal("requestAnimationFrame", (callback) => {
      frames.set(++frameId, callback);
      return frameId;
    });
    vi.stubGlobal("cancelAnimationFrame", (id) => frames.delete(id));
    const add = vi.spyOn(viewport, "addEventListener");
    const remove = vi.spyOn(viewport, "removeEventListener");
    const mounted = mountAssistant();
    await flushPromises();
    await flushPromises();
    const shell = mounted.host.querySelector(".composer-shell");
    shell.getBoundingClientRect = () => ({ top: 603, bottom: 760 });
    mounted.host.querySelector("textarea").focus();
    const shrink = () => {
      window.innerHeight = 500;
      viewport.height = 500;
      window.dispatchEvent(new window.Event("resize"));
      viewport.dispatchEvent(new window.Event("resize"));
    };
    const flushFrames = () => {
      for (const callback of frames.values()) callback();
      frames.clear();
    };
    return {
      ...mounted,
      viewport,
      frames,
      scroll,
      add,
      remove,
      shrink,
      flushFrames,
    };
  };

  it("keeps the focused mobile composer visible once for duplicate window/visual viewport shrink events", async () => {
    const view = await viewportComposer();
    try {
      await setComposerText(view.host, "Preserved draft");
      view.shrink();
      expect(view.frames.size).toBe(1);
      view.flushFrames();
      expect(view.scroll).toHaveBeenCalledExactlyOnceWith({
        top: 272,
        behavior: "instant",
      });
      expect(view.host.querySelector("textarea").value).toBe("Preserved draft");
      expect(sendAssistantChat).not.toHaveBeenCalled();
      expect(generateAssistantQuizDraft).not.toHaveBeenCalled();
      window.innerHeight = 844;
      view.viewport.height = 844;
      window.dispatchEvent(new window.Event("resize"));
      view.flushFrames();
      expect(view.scroll).toHaveBeenCalledTimes(1);
    } finally {
      view.app.unmount();
      view.host.remove();
    }
  });

  it("keeps reduced viewport tracking when first send creates its own session route", async () => {
    listAssistantSessions.mockResolvedValue({ data: { data: [] } });
    const creation = deferred();
    createAssistantSession.mockReturnValue(creation.promise);
    sendAssistantChat.mockReturnValue(new Promise(() => {}));
    const view = await viewportComposer();
    try {
      await setComposerText(view.host, "First synthetic message");
      view.shrink();
      view.flushFrames();
      const send = view.host.querySelector(".composer-send");
      send.focus();
      send.click();
      expect(createAssistantSession).toHaveBeenCalledTimes(1);
      creation.resolve({
        data: {
          data: {
            id: 303,
            courseId: 7,
            title: "New owned session",
            messages: [],
          },
        },
      });
      await flushPromises();
      await flushPromises();
      expect(routeState.query.session).toBe("303");
      expect(sendAssistantChat).toHaveBeenCalledTimes(1);
      expect(view.host.querySelector(".composer-stop")).toBe(send);
      expect(document.activeElement).toBe(send);
      expect(view.frames.size).toBe(1);
      view.flushFrames();
      expect(view.scroll).toHaveBeenCalledTimes(2);
    } finally {
      view.app.unmount();
      view.host.remove();
      view.add.mockRestore();
      view.remove.mockRestore();
    }
  });

  for (const boundary of ["blur", "route", "session", "unmount", "desktop"])
    it(`does not scroll a stale or unfocused composer across ${boundary}`, async () => {
      const view = await viewportComposer();
      let unmounted = false;
      try {
        if (boundary === "desktop") window.innerWidth = 1440;
        view.shrink();
        const pending = [...view.frames.values()];
        if (boundary === "blur") view.host.querySelector("textarea").blur();
        if (boundary === "route") routeState.path = "/courses";
        if (boundary === "session") routeState.query = { session: "202" };
        if (boundary === "unmount") {
          view.app.unmount();
          unmounted = true;
          const callback = view.add.mock.calls.find(
            ([name]) => name === "resize",
          )[1];
          expect(view.remove).toHaveBeenCalledWith("resize", callback);
        }
        expect(view.frames.size).toBe(0);
        for (const callback of pending) callback();
        expect(view.scroll).not.toHaveBeenCalled();
        if (boundary === "unmount") {
          window.innerHeight = 300;
          view.viewport.height = 300;
          window.dispatchEvent(new window.Event("resize"));
          view.viewport.dispatchEvent(new window.Event("resize"));
          expect(view.frames.size).toBe(0);
        }
      } finally {
        if (!unmounted) view.app.unmount();
        view.host.remove();
        view.add.mockRestore();
        view.remove.mockRestore();
      }
    });

  it("ignores late bootstrap data from the previous account", async () => {
    const oldCourses = deferred();
    httpGet.mockReset();
    httpGet.mockReturnValueOnce(oldCourses.promise);
    httpGet.mockResolvedValue({
      data: { data: [{ id: 8, title: "New account course" }] },
    });
    listAssistantSessions.mockResolvedValue({ data: { data: [] } });
    const { app, host } = mountAssistant();

    authState.profile = { id: 2, nickname: "New", username: "new" };
    authState.token = "account-b";
    authState.accountRevision = 1;
    await flushPromises();
    await flushPromises();

    oldCourses.resolve({
      data: { data: [{ id: 7, title: "Old account course" }] },
    });
    await flushPromises();
    await flushPromises();

    expect(host.textContent).not.toContain("Old account course");
    expect(host.textContent).toContain("New account course");
    app.unmount();
  });

  it("invalidates a pending answer when changing course", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: [
          { id: 7, title: "Data Structures" },
          { id: 8, title: "New course" },
        ],
      },
    });
    const chat = deferred();
    sendAssistantChat.mockReturnValueOnce(chat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "Question in course A");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledOnce());
    host.querySelector(".dropdown-trigger").click();
    await nextTick();
    findButton(host, "New course").click();
    await flushPromises();
    chat.resolve({ data: { data: { answer: "LATE COURSE A ANSWER" } } });
    await flushPromises();
    await flushPromises();
    expect(host.textContent).not.toContain("LATE COURSE A ANSWER");
    expect(host.querySelector(".composer-stop")).toBeNull();
    app.unmount();
  });

  it("does not send chat after a pending session update is invalidated by switching course", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: [
          { id: 7, title: "Data Structures" },
          { id: 8, title: "New course" },
        ],
      },
    });
    const update = deferred();
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    updateAssistantSession.mockReturnValueOnce(update.promise);
    await setComposerText(host, "Question before course switch");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(updateAssistantSession).toHaveBeenCalled());
    host.querySelector(".dropdown-trigger").click();
    await nextTick();
    findButton(host, "New course").click();
    await flushPromises();
    update.resolve({ data: { data: sessions[0] } });
    await flushPromises();
    await flushPromises();
    expect(sendAssistantChat).not.toHaveBeenCalled();
    expect(host.querySelector(".composer-stop")).toBeNull();
    app.unmount();
  });

  it("does not let an initial session read overwrite a newer course choice", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: [
          { id: 7, title: "Data Structures" },
          { id: 8, title: "New course" },
        ],
      },
    });
    const oldSession = deferred();
    getAssistantSession.mockReturnValueOnce(oldSession.promise);
    const { app, host } = mountAssistant();
    await waitFor(() =>
      expect(getAssistantSession).toHaveBeenCalledWith("101"),
    );
    host.querySelector(".dropdown-trigger").click();
    await nextTick();
    findButton(host, "New course").click();
    await flushPromises();
    oldSession.resolve({
      data: {
        data: {
          ...sessions[0],
          messages: [{ role: "assistant", content: "STALE RESTORE" }],
        },
      },
    });
    await flushPromises();
    await flushPromises();
    expect(host.querySelector(".dropdown-label").textContent).toContain(
      "New course",
    );
    expect(host.textContent).not.toContain("STALE RESTORE");
    app.unmount();
  });

  it("does not start an automatic session restore after the user chooses a course during initial listing", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: [
          { id: 7, title: "Data Structures" },
          { id: 8, title: "New course" },
        ],
      },
    });
    const oldList = deferred();
    listAssistantSessions.mockReturnValueOnce(oldList.promise);
    const { app, host } = mountAssistant();
    await waitFor(() => expect(listAssistantSessions).toHaveBeenCalled());
    host.querySelector(".dropdown-trigger").click();
    await nextTick();
    findButton(host, "New course").click();
    oldList.resolve({ data: { data: sessions } });
    await flushPromises();
    await flushPromises();
    expect(getAssistantSession).not.toHaveBeenCalled();
    expect(host.querySelector(".dropdown-label").textContent).toContain(
      "New course",
    );
    app.unmount();
  });

  it("locks repeated sends during creation and ignores a late created session from the previous account", async () => {
    listAssistantSessions.mockResolvedValue({ data: { data: [] } });
    const creation = deferred();
    createAssistantSession.mockReturnValueOnce(creation.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "New account-sensitive question");
    host.querySelector(".composer-send").click();
    host.querySelector(".composer-send").click();
    await nextTick();
    expect(createAssistantSession).toHaveBeenCalledOnce();
    authState.profile = { id: 2, nickname: "Second", username: "second" };
    authState.token = "new-account";
    authState.accountRevision++;
    await flushPromises();
    await flushPromises();
    creation.resolve({
      data: {
        data: {
          id: 999,
          courseId: 7,
          title: "OLD PRIVATE CREATED SESSION",
          messages: [],
        },
      },
    });
    await flushPromises();
    await flushPromises();
    expect(host.textContent).not.toContain("OLD PRIVATE CREATED SESSION");
    expect(sendAssistantChat).not.toHaveBeenCalled();
    app.unmount();
  });

  it.each(["rename", "delete"])(
    "does not execute an old %s confirmation after changing account",
    async (action) => {
      const { ElMessageBox } = await import("element-plus");
      const prompt = deferred();
      if (action === "rename")
        ElMessageBox.prompt.mockReturnValueOnce(prompt.promise);
      else ElMessageBox.confirm.mockReturnValueOnce(prompt.promise);
      const { app, host } = mountAssistant();
      await flushPromises();
      await flushPromises();
      host
        .querySelectorAll(".session-item__action")
        [action === "rename" ? 0 : 1].click();
      listAssistantSessions.mockResolvedValue({ data: { data: [] } });
      authState.profile = { id: 2, username: "new" };
      authState.token = "new-account";
      authState.accountRevision++;
      await flushPromises();
      await flushPromises();
      updateAssistantSession.mockClear();
      deleteAssistantSession.mockClear();
      prompt.resolve(
        action === "rename" ? { value: "Old account title" } : true,
      );
      await flushPromises();
      await flushPromises();
      expect(updateAssistantSession).not.toHaveBeenCalled();
      expect(deleteAssistantSession).not.toHaveBeenCalled();
      app.unmount();
    },
  );

  it("ignores a manual new-session result after changing account", async () => {
    const created = deferred();
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    createAssistantSession.mockReturnValueOnce(created.promise);
    findButton(host, "assistant.workspace.sessions.newChat").click();
    listAssistantSessions.mockResolvedValue({ data: { data: [] } });
    authState.profile = { id: 2, username: "new" };
    authState.token = "new-account";
    authState.accountRevision++;
    await flushPromises();
    await flushPromises();
    created.resolve({
      data: {
        data: {
          id: 999,
          courseId: 7,
          title: "OLD PRIVATE MANUAL SESSION",
          messages: [],
        },
      },
    });
    await flushPromises();
    await flushPromises();
    expect(host.textContent).not.toContain("OLD PRIVATE MANUAL SESSION");
    app.unmount();
  });

  it("keeps the latest memory filter when an earlier response arrives last", async () => {
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    const oldLoad = deferred();
    listAssistantMemories.mockReturnValueOnce(oldLoad.promise);
    findButton(host, "Refresh memories").click();
    listAssistantMemories.mockResolvedValueOnce({
      data: {
        data: [{ id: 2, scopeType: "account", content: "Account preference" }],
      },
    });
    findButton(host, "Account memories").click();
    await waitFor(() =>
      expect(host.textContent).toContain("Account preference"),
    );
    oldLoad.resolve({
      data: {
        data: [
          { id: 1, scopeType: "course", content: "Stale course preference" },
        ],
      },
    });
    await flushPromises();
    expect(host.textContent).toContain("Account preference");
    expect(host.textContent).not.toContain("Stale course preference");
    expect(
      host.querySelector('[data-testid="assistant-memory-panel"]').dataset
        .loading,
    ).toBe("false");
    app.unmount();
  });

  it("does not clear a different scope after an outstanding confirmation", async () => {
    const { ElMessageBox } = await import("element-plus");
    const confirmation = deferred();
    ElMessageBox.prompt.mockReturnValueOnce(confirmation.promise);
    listAssistantMemories.mockResolvedValue({
      data: {
        data: [
          {
            id: 1,
            scopeType: "course",
            courseId: 7,
            content: "Course preference",
          },
        ],
      },
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "Clear memories").click();
    expect(ElMessageBox.prompt).toHaveBeenCalledTimes(1);
    findButton(host, "Account memories").click();
    await flushPromises();
    confirmation.resolve({ value: "COURSE:1" });
    await flushPromises();
    expect(clearAssistantMemories).not.toHaveBeenCalled();
    app.unmount();
  });

  it("invalidates a clear confirmation even when the user returns to the original course", async () => {
    const { ElMessageBox } = await import("element-plus");
    const confirmation = deferred();
    ElMessageBox.prompt.mockReturnValueOnce(confirmation.promise);
    getAssistantSession.mockImplementation((id) =>
      Promise.resolve({
        data: {
          data: {
            ...sessions.find((s) => s.id === String(id)),
            courseId: String(id) === "202" ? 8 : 7,
          },
        },
      }),
    );
    listAssistantMemories.mockResolvedValue({
      data: {
        data: [
          {
            id: 1,
            scopeType: "course",
            courseId: 7,
            content: "Course preference",
          },
        ],
      },
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "Clear memories").click();
    findButton(host, "Session B").click();
    await flushPromises();
    findButton(host, "Session A").click();
    await flushPromises();
    confirmation.resolve({ value: "COURSE:1" });
    await flushPromises();
    expect(clearAssistantMemories).not.toHaveBeenCalled();
    app.unmount();
  });

  it("clears only the confirmed course and ignores a late pre-clear list", async () => {
    const { ElMessageBox } = await import("element-plus");
    ElMessageBox.prompt.mockResolvedValueOnce({ value: "COURSE:1" });
    const memory = {
      id: 1,
      scopeType: "course",
      courseId: 7,
      content: "Removed preference",
    };
    listAssistantMemories.mockResolvedValue({ data: { data: [memory] } });
    clearAssistantMemories.mockResolvedValueOnce({ data: { data: 1 } });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    const oldLoad = deferred();
    listAssistantMemories.mockReturnValueOnce(oldLoad.promise);
    findButton(host, "Refresh memories").click();
    findButton(host, "Clear memories").click();
    await waitFor(() =>
      expect(clearAssistantMemories).toHaveBeenCalledWith({
        scopeType: "course",
        courseId: 7,
      }),
    );
    oldLoad.resolve({ data: { data: [memory] } });
    await flushPromises();
    expect(host.textContent).not.toContain("Removed preference");
    app.unmount();
  });

  it("does not apply late memory mutations or send deletion after the scope changes", async () => {
    const { ElMessageBox } = await import("element-plus");
    const mutation = deferred();
    const confirmation = deferred();
    const memory = {
      id: 1,
      scopeType: "course",
      courseId: 7,
      content: "Course suggestion",
    };
    listAssistantMemories.mockResolvedValue({ data: { data: [memory] } });
    confirmAssistantMemory.mockReturnValueOnce(mutation.promise);
    ElMessageBox.confirm.mockReturnValueOnce(confirmation.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "Delete memory").click();
    findButton(host, "Confirm memory").click();
    findButton(host, "Confirm memory").click();
    expect(confirmAssistantMemory).toHaveBeenCalledTimes(1);
    listAssistantMemories.mockResolvedValueOnce({
      data: {
        data: [
          {
            id: 2,
            scopeType: "account",
            content: "Current account preference",
          },
        ],
      },
    });
    findButton(host, "Account memories").click();
    await flushPromises();
    mutation.resolve({ data: { data: { ...memory, status: "active" } } });
    confirmation.resolve(true);
    await flushPromises();
    expect(host.textContent).toContain("Current account preference");
    expect(host.textContent).not.toContain("Course suggestion");
    expect(deleteAssistantMemory).not.toHaveBeenCalled();
    app.unmount();
  });

  it("ignores older asset refresh errors and clears private panels on account change", async () => {
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    const oldLoad = deferred();
    listAssistantSavedAssets.mockReturnValueOnce(oldLoad.promise);
    findButton(host, "Refresh assets").click();
    listAssistantSavedAssets.mockResolvedValueOnce({
      data: { data: [{ id: 1, title: "Current asset" }] },
    });
    findButton(host, "Refresh assets").click();
    await flushPromises();
    oldLoad.reject(new Error("old request failure"));
    await flushPromises();
    expect(host.textContent).toContain("Current asset");
    expect(
      host.querySelector('[data-testid="assistant-saved-assets-panel"]').dataset
        .error,
    ).toBe("");
    const pendingLoad = deferred();
    listAssistantSavedAssets.mockReturnValueOnce(pendingLoad.promise);
    findButton(host, "Refresh assets").click();
    authState.profile = { id: 2 };
    await nextTick();
    pendingLoad.resolve({
      data: { data: [{ id: 3, title: "Previous account asset" }] },
    });
    await flushPromises();
    expect(host.textContent).not.toContain("Current asset");
    expect(host.textContent).not.toContain("Previous account asset");
    app.unmount();
  });

  it("stops a save before writing if its source lookup resolves after switching sessions", async () => {
    sendAssistantChat.mockResolvedValue({
      data: { data: { answer: "Answer A" } },
    });
    const lookup = deferred();
    listAssistantTurns.mockReturnValueOnce(lookup.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "Question A");
    host.querySelector(".composer-send").click();
    await waitFor(() =>
      expect(
        host.querySelector('[data-save-asset-trigger="true"]'),
      ).not.toBeNull(),
    );
    host.querySelector('[data-save-asset-trigger="true"]').click();
    expect(listAssistantTurns).toHaveBeenCalledWith("101");
    findButton(host, "Session B").click();
    await flushPromises();
    lookup.resolve({
      data: {
        data: [
          {
            id: 91,
            requestId: "turn-A",
            status: "PERSISTED",
            answer: "Answer A",
          },
        ],
      },
    });
    await flushPromises();
    expect(saveAssistantAsset).not.toHaveBeenCalled();
    expect(host.textContent).toContain("B existing");
    app.unmount();
  });

  it("does not insert a late saved asset into another session or show stale success", async () => {
    const { ElMessage } = await import("element-plus");
    sendAssistantChat.mockResolvedValue({
      data: { data: { answer: "Answer A" } },
    });
    listAssistantTurns.mockResolvedValue({
      data: {
        data: [
          {
            id: 91,
            requestId: "turn-A",
            status: "PERSISTED",
            answer: "Answer A",
          },
        ],
      },
    });
    const save = deferred();
    saveAssistantAsset.mockReturnValueOnce(save.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "Question A");
    host.querySelector(".composer-send").click();
    await waitFor(() =>
      expect(
        host.querySelector('[data-save-asset-trigger="true"]'),
      ).not.toBeNull(),
    );
    host.querySelector('[data-save-asset-trigger="true"]').click();
    await waitFor(() =>
      expect(saveAssistantAsset).toHaveBeenCalledWith(
        "101",
        expect.objectContaining({ title: "Question A", sourceTurnId: 91 }),
        expect.any(String),
      ),
    );
    findButton(host, "Session B").click();
    await flushPromises();
    save.resolve({ data: { data: { id: 44, title: "Late A asset" } } });
    await flushPromises();
    expect(host.textContent).not.toContain("Late A asset");
    expect(ElMessage.success).not.toHaveBeenCalled();
    app.unmount();
  });

  it.each(["success", "failure"])(
    "ignores an old clear %s after switching to account memories",
    async (result) => {
      const { ElMessageBox, ElMessage } = await import("element-plus");
      ElMessageBox.prompt.mockResolvedValueOnce({ value: "COURSE:1" });
      listAssistantMemories.mockResolvedValue({
        data: {
          data: [
            {
              id: 1,
              scopeType: "course",
              courseId: 7,
              content: "Course preference",
            },
          ],
        },
      });
      const clear = deferred();
      clearAssistantMemories.mockReturnValueOnce(clear.promise);
      const { app, host } = mountAssistant();
      await flushPromises();
      await flushPromises();
      findButton(host, "Clear memories").click();
      await waitFor(() =>
        expect(clearAssistantMemories).toHaveBeenCalledWith({
          scopeType: "course",
          courseId: 7,
        }),
      );
      listAssistantMemories.mockResolvedValueOnce({
        data: {
          data: [
            { id: 2, scopeType: "account", content: "Keep account preference" },
          ],
        },
      });
      findButton(host, "Account memories").click();
      await flushPromises();
      if (result === "success") clear.resolve({ data: { data: 1 } });
      else clear.reject(new Error("previous course clear failed"));
      await flushPromises();
      expect(host.textContent).toContain("Keep account preference");
      expect(
        host.querySelector('[data-testid="assistant-memory-panel"]').dataset
          .error,
      ).toBe("");
      expect(ElMessage.error).not.toHaveBeenCalled();
      app.unmount();
    },
  );

  it("keeps successful saved assets when an older list arrives and rejects duplicate clicks", async () => {
    sendAssistantChat.mockResolvedValue({
      data: { data: { answer: "Answer A" } },
    });
    listAssistantTurns.mockResolvedValue({
      data: {
        data: [
          {
            id: 91,
            requestId: "turn-A",
            status: "PERSISTED",
            answer: "Answer A",
          },
        ],
      },
    });
    const save = deferred();
    saveAssistantAsset.mockReturnValueOnce(save.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "Question A");
    host.querySelector(".composer-send").click();
    await waitFor(() =>
      expect(
        host.querySelector('[data-save-asset-trigger="true"]'),
      ).not.toBeNull(),
    );
    const oldLoad = deferred();
    listAssistantSavedAssets.mockReturnValueOnce(oldLoad.promise);
    findButton(host, "Refresh assets").click();
    host.querySelector('[data-save-asset-trigger="true"]').click();
    host.querySelector('[data-save-asset-trigger="true"]').click();
    await waitFor(() => expect(saveAssistantAsset).toHaveBeenCalledTimes(1));
    save.resolve({ data: { data: { id: 44, title: "Saved A asset" } } });
    await flushPromises();
    oldLoad.resolve({ data: { data: [] } });
    await flushPromises();
    expect(host.textContent).toContain("Saved A asset");
    expect(
      host.querySelector('[data-save-asset-trigger="true"]').disabled,
    ).toBe(false);
    app.unmount();
  });

  it("does not mix chat memory suggestions into a newly selected memory scope", async () => {
    const chat = deferred();
    sendAssistantChat.mockReturnValueOnce(chat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    await setComposerText(host, "Question A");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    findButton(host, "Account memories").click();
    await flushPromises();
    chat.resolve({
      data: {
        data: {
          answer: "Answer A",
          memories: [
            {
              id: 1,
              scopeType: "course",
              courseId: 7,
              content: "Late course suggestion",
            },
          ],
        },
      },
    });
    await flushPromises();
    expect(host.textContent).toContain("Answer A");
    expect(
      host.querySelector('[data-testid="assistant-memory-panel"]').textContent,
    ).not.toContain("Late course suggestion");
    app.unmount();
  });

  it("does not complete a destructive confirmation after unmount", async () => {
    const { ElMessageBox } = await import("element-plus");
    const confirmation = deferred();
    ElMessageBox.prompt.mockReturnValueOnce(confirmation.promise);
    listAssistantMemories.mockResolvedValue({
      data: {
        data: [
          { id: 1, scopeType: "course", courseId: 7, content: "Preference" },
        ],
      },
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();
    findButton(host, "Clear memories").click();
    app.unmount();
    confirmation.resolve({ value: "COURSE:1" });
    await flushPromises();
    expect(clearAssistantMemories).not.toHaveBeenCalled();
  });

  it("does not append a late answer from session A into session B", async () => {
    const chat = deferred();
    sendAssistantChat.mockReturnValue(chat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    await setComposerText(host, "Explain trees");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    findButton(host, "Session B").click();
    await flushPromises();

    chat.resolve({ data: { data: { answer: "late A answer" } } });
    await flushPromises();
    await nextTick();

    expect(sendAssistantChat).toHaveBeenCalledWith(
      expect.objectContaining({ sessionId: 101, turnId: "turn-A" }),
    );
    expect(host.textContent).toContain("B existing");
    expect(host.textContent).not.toContain("late A answer");

    app.unmount();
  });

  it("does not append a late answer from session A after switching A to B to A", async () => {
    const chat = deferred();
    sendAssistantChat.mockReturnValue(chat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    await setComposerText(host, "Explain red-black trees");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    findButton(host, "Session B").click();
    await flushPromises();
    findButton(host, "Session A").click();
    await flushPromises();

    chat.resolve({ data: { data: { answer: "late resurrected A answer" } } });
    await flushPromises();
    await nextTick();

    expect(host.textContent).toContain("A existing");
    expect(host.textContent).not.toContain("late resurrected A answer");

    app.unmount();
  });

  it("does not send a mixed stop request after switching sessions", async () => {
    const chat = deferred();
    sendAssistantChat.mockReturnValue(chat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    await setComposerText(host, "Explain graphs");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    findButton(host, "Session B").click();
    await flushPromises();

    expect(host.querySelector(".composer-stop")).toBeNull();
    expect(stopAssistantTurn).not.toHaveBeenCalled();

    chat.resolve({ data: { data: { answer: "late A answer" } } });
    await flushPromises();
    app.unmount();
  });

  it("keeps a cleared active session empty when a pending answer resolves late", async () => {
    const chat = deferred();
    sendAssistantChat.mockReturnValue(chat.promise);
    updateAssistantSession.mockImplementation((id, payload) =>
      Promise.resolve({
        data: {
          data: {
            ...sessions[0],
            id: String(id),
            messages: payload.messages ?? sessions[0].messages,
          },
        },
      }),
    );
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    await setComposerText(host, "Explain heaps");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    findButton(host, "clearHistory").click();
    await flushPromises();
    await nextTick();

    expect(host.querySelector(".composer-stop")).toBeNull();
    expect(host.textContent).not.toContain("Explain heaps");
    expect(updateAssistantSession).toHaveBeenCalledWith(
      "101",
      expect.objectContaining({ messages: [] }),
    );

    chat.resolve({ data: { data: { answer: "late cleared answer" } } });
    await flushPromises();
    await nextTick();

    const persistedMessageUpdates = updateAssistantSession.mock.calls.filter(
      ([, payload]) =>
        Object.prototype.hasOwnProperty.call(payload || {}, "messages"),
    );
    expect(persistedMessageUpdates).toHaveLength(1);
    expect(persistedMessageUpdates[0]).toEqual([
      "101",
      expect.objectContaining({ messages: [] }),
    ]);
    expect(host.textContent).not.toContain("late cleared answer");
    expect(host.textContent).not.toContain("Explain heaps");
    expect(stopAssistantTurn).not.toHaveBeenCalled();

    app.unmount();
  });

  it("allows a new token with a reused turn id after an older stopped request", async () => {
    globalThis.crypto.randomUUID.mockReset();
    globalThis.crypto.randomUUID.mockReturnValue("turn-reused");
    const firstChat = deferred();
    const secondChat = deferred();
    sendAssistantChat
      .mockReturnValueOnce(firstChat.promise)
      .mockReturnValueOnce(secondChat.promise);
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    await setComposerText(host, "Explain stacks");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(1));
    await waitFor(() =>
      expect(host.querySelector(".composer-stop")).not.toBeNull(),
    );
    host.querySelector(".composer-stop").click();
    await flushPromises();

    await setComposerText(host, "Explain queues");
    host.querySelector(".composer-send").click();
    await waitFor(() => expect(sendAssistantChat).toHaveBeenCalledTimes(2));
    secondChat.resolve({ data: { data: { answer: "fresh reused answer" } } });
    await flushPromises();
    await nextTick();

    expect(sendAssistantChat).toHaveBeenNthCalledWith(
      1,
      expect.objectContaining({ sessionId: 101, turnId: "turn-reused" }),
    );
    expect(sendAssistantChat).toHaveBeenNthCalledWith(
      2,
      expect.objectContaining({ sessionId: 101, turnId: "turn-reused" }),
    );
    expect(host.textContent).toContain("fresh reused answer");

    firstChat.resolve({ data: { data: { answer: "old stopped answer" } } });
    await flushPromises();
    await nextTick();

    expect(host.textContent).not.toContain("old stopped answer");

    app.unmount();
  });

  it("keeps normal clear history behavior for an idle session", async () => {
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    expect(host.textContent).toContain("A existing");

    findButton(host, "clearHistory").click();
    await flushPromises();
    await nextTick();

    expect(updateAssistantSession).toHaveBeenCalledWith(
      "101",
      expect.objectContaining({ messages: [] }),
    );
    expect(host.textContent).not.toContain("A existing");
    expect(stopAssistantTurn).not.toHaveBeenCalled();

    app.unmount();
  });

  it("restores the requested session from the query on mount", async () => {
    routeState.query = { session: "202" };
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    expect(getAssistantSession).toHaveBeenCalledWith("202");
    expect(host.textContent).toContain("B existing");
    expect(host.textContent).not.toContain("A existing");

    app.unmount();
  });

  it("syncs the session query when a session is selected or created", async () => {
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    routerReplace.mockClear();
    findButton(host, "Session B").click();
    await flushPromises();
    await flushPromises();

    expect(routerReplace).toHaveBeenCalledWith(
      expect.objectContaining({
        query: expect.objectContaining({ session: "202" }),
      }),
    );

    routerReplace.mockClear();
    createAssistantSession.mockResolvedValueOnce({
      data: {
        data: {
          ...sessions[1],
          id: "303",
          title: "Fresh session",
        },
      },
    });
    const createButton = host.querySelector(".assistant-side-btn");
    createButton.click();
    await flushPromises();
    await flushPromises();

    expect(routerReplace).toHaveBeenCalledWith(
      expect.objectContaining({
        query: expect.objectContaining({ session: "303" }),
      }),
    );

    app.unmount();
  });

  it("supports renaming and deleting the visible session actions", async () => {
    const { ElMessageBox } = await import("element-plus");
    ElMessageBox.prompt.mockResolvedValueOnce({ value: "Renamed Session" });
    const { app, host } = mountAssistant();
    await flushPromises();
    await flushPromises();

    const firstSession = host.querySelectorAll(".session-item")[0];
    firstSession.querySelector(".session-item__action").click();
    await flushPromises();
    await flushPromises();

    expect(updateAssistantSession).toHaveBeenCalledWith("101", {
      title: "Renamed Session",
    });
    expect(host.textContent).toContain("Renamed Session");

    ElMessageBox.confirm.mockResolvedValueOnce(true);
    firstSession.querySelectorAll(".session-item__action")[1].click();
    await flushPromises();
    await flushPromises();

    expect(deleteAssistantSession).toHaveBeenCalledWith("101");
    expect(host.textContent).toContain("B existing");
    expect(host.textContent).not.toContain("Renamed Session");
    expect(routerReplace).toHaveBeenCalledWith(
      expect.objectContaining({
        query: expect.objectContaining({ session: "202" }),
      }),
    );

    app.unmount();
  });

  it("ignores an older loadSession result after a newer session is selected", async () => {
    const slowA = deferred();
    getAssistantSession.mockImplementation((id) => {
      if (String(id) === "101") return slowA.promise;
      return Promise.resolve({ data: { data: sessions[1] } });
    });
    const { app, host } = mountAssistant();
    await flushPromises();
    await nextTick();

    findButton(host, "Session B").click();
    await flushPromises();
    slowA.resolve({ data: { data: sessions[0] } });
    await flushPromises();
    await nextTick();

    expect(findButton(host, "Session B")?.getAttribute("aria-current")).toBe(
      "true",
    );
    expect(host.textContent).toContain("B existing");
    expect(host.textContent).not.toContain("A existing");

    app.unmount();
  });
});
