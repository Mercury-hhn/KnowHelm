import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive, ref } from "vue";
import { createI18n } from "vue-i18n";
import Messages from "./Messages.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn(), put: vi.fn(), post: vi.fn() },
  auth: {},
  confirm: vi.fn(),
  error: vi.fn(),
  leave: null,
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("element-plus", () => ({
  ElMessage: { error: mocks.error },
  ElMessageBox: { confirm: mocks.confirm },
}));
vi.mock("vue-router", () => ({
  onBeforeRouteLeave: (callback) => {
    mocks.leave = callback;
  },
}));
const realtime = { notificationRevision: ref(0) };
vi.mock("@/hooks/useWebSocket", () => ({ useWebSocket: () => realtime }));
const ok = (data) => ({ data: { code: 0, data } });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let i = 0; i < 15; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
let app, host, rows;
const peers = [
  { peerId: 2, peerName: "Peer two", unread: 1 },
  { peerId: 3, peerName: "Peer three", unread: 0 },
];
const normalGet = async (url) =>
  ok(url.endsWith("conversations") ? peers.map((p) => ({ ...p })) : rows);
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Messages);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.component("ElInput", {
    props: ["modelValue", "disabled"],
    emits: ["update:modelValue"],
    template:
      '<textarea :value="modelValue" :disabled="disabled" @input="$emit(\'update:modelValue\',$event.target.value)" />',
  });
  app.component("ElDialog", {
    props: ["modelValue"],
    template: '<div v-if="modelValue"><slot /></div>',
  });
  app.config.warnHandler = () => {};
  app.mount(host);
  await flush();
};
const open = async (index = 0) => {
  host.querySelectorAll(".conv-item")[index].click();
  await flush();
};
const draft = async (text = "Synthetic draft") => {
  const input = host.querySelector("textarea");
  input.value = text;
  input.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
};
const send = async () => {
  host.querySelector(".send-btn").click();
  await flush();
};
beforeEach(() => {
  vi.clearAllMocks();
  mocks.auth.state = reactive({
    token: "synthetic",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
  });
  rows = [];
  mocks.http.get.mockImplementation(normalGet);
  mocks.http.put.mockResolvedValue(ok(null));
  mocks.confirm.mockResolvedValue(true);
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Messages account, draft and delivery lifecycle", () => {
  it("preserves fetched messages and unread metadata when marking read fails", async () => {
    rows = [{ id: 1, senderId: 2, receiverId: 1, content: "Fetched message" }];
    mocks.http.put.mockRejectedValue({ response: { status: 403 } });
    await mount();
    await open();
    expect(host.querySelector(".chat-bubble").textContent).toBe(
      "Fetched message",
    );
    expect(host.textContent).toContain("messagesPage.messages.readUnconfirmed");
    expect(host.querySelectorAll(".message-metrics span")[1].textContent).toBe(
      "1",
    );
  });
  it("ignores delayed older history after changing peer", async () => {
    rows = Array.from({ length: 50 }, (_, i) => ({
      id: i + 51,
      senderId: 2,
      receiverId: 1,
      content: "Recent " + i,
    }));
    await mount();
    await open();
    const pending = deferred();
    mocks.http.get.mockImplementation((url, config) =>
      config?.params?.page === 2
        ? pending.promise
        : Promise.resolve(ok(url.endsWith("conversations") ? peers : [])),
    );
    host.querySelector(".chat-header button").click();
    await flush();
    await open(1);
    pending.resolve(
      ok([{ id: 1, senderId: 2, receiverId: 1, content: "Stale history" }]),
    );
    await flush();
    expect(host.querySelector(".chat-peer-name").textContent).toBe(
      "Peer three",
    );
    expect(host.textContent).not.toContain("Stale history");
  });
  it("retries a failed history page without skipping it", async () => {
    rows = Array.from({ length: 50 }, (_, i) => ({
      id: i + 51,
      senderId: 2,
      receiverId: 1,
      content: "Recent " + i,
    }));
    await mount();
    await open();
    mocks.http.get.mockRejectedValueOnce(new Error("network"));
    host.querySelector(".chat-header button").click();
    await flush();
    expect(host.querySelectorAll(".chat-bubble")).toHaveLength(50);
    rows = [];
    host.querySelector(".chat-header button").click();
    await flush();
    expect(
      mocks.http.get.mock.calls.filter(
        ([, config]) => config?.params?.page === 2,
      ),
    ).toHaveLength(2);
  });
  it("shows unknown counts after failure and the actual retry button recovers", async () => {
    mocks.http.get.mockRejectedValueOnce(new Error("unavailable"));
    await mount();
    expect(
      [...host.querySelectorAll(".message-metrics span")].map(
        (x) => x.textContent,
      ),
    ).toEqual(["--", "--"]);
    host.querySelector(".state-action").click();
    await flush();
    expect(host.querySelectorAll(".conv-item")).toHaveLength(2);
  });
  it("rejects invalid successful lists instead of rendering a false empty state", async () => {
    mocks.http.get.mockResolvedValue(ok(null));
    await mount();
    expect(host.querySelector("[role=alert]")).not.toBeNull();
    expect(host.querySelector(".message-metrics span").textContent).toBe("--");
  });
  it("allows only one in-flight send and requires a server record before success", async () => {
    await mount();
    await open();
    await draft();
    const pending = deferred();
    mocks.http.post.mockReturnValue(pending.promise);
    await send();
    host
      .querySelector("textarea")
      .dispatchEvent(
        new window.KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
      );
    await flush();
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
    pending.resolve(
      ok({ id: 8, senderId: 1, receiverId: 2, content: "Synthetic draft" }),
    );
    await flush();
    expect(host.querySelector(".chat-bubble").textContent).toBe(
      "Synthetic draft",
    );
    expect(host.querySelector("textarea").value).toBe("");
  });
  it("does not fabricate a sent bubble from a null response and locks duplicate sends", async () => {
    await mount();
    await open();
    await draft();
    mocks.http.post.mockResolvedValue(ok(null));
    await send();
    expect(host.querySelector(".chat-bubble")).toBeNull();
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
    expect(host.querySelector(".send-btn").disabled).toBe(true);
    expect(host.textContent).toContain("messagesPage.messages.sendUncertain");
  });
  it("does not infer delivery from identical messages and requires explicit draft disposal", async () => {
    rows = [{ id: 5, senderId: 1, receiverId: 2, content: "Synthetic draft" }];
    await mount();
    await open();
    await draft();
    mocks.http.post.mockRejectedValue({ response: { status: 502 } });
    await send();
    expect(host.querySelector(".send-btn").disabled).toBe(true);
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
    rows.push({
      id: 6,
      senderId: 1,
      receiverId: 2,
      content: "Synthetic draft",
    });
    host.querySelector(".state-inline .state-link").click();
    await flush();
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
    expect(host.querySelectorAll(".chat-bubble")).toHaveLength(2);
    expect(host.querySelector(".send-btn").disabled).toBe(true);
    host.querySelectorAll(".state-inline .state-link")[1].click();
    await flush();
    expect(host.querySelector("textarea").value).toBe("");
    expect(mocks.http.post).toHaveBeenCalledTimes(1);
  });
  it("keeps draft editable after explicit rejection without adding a sent message", async () => {
    await mount();
    await open();
    await draft();
    mocks.http.post.mockRejectedValue({ response: { status: 403 } });
    await send();
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
    expect(host.querySelector(".send-btn").disabled).toBe(false);
    expect(host.querySelector(".chat-bubble")).toBeNull();
  });
  it("prioritizes HTTP or business 5xx over a conflicting 4xx", async () => {
    await mount();
    await open();
    await draft();
    mocks.http.post.mockRejectedValue({
      response: { status: 502, data: { code: 403 } },
    });
    await send();
    expect(host.querySelector(".send-btn").disabled).toBe(true);
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
  });
  it("rejects an older peer confirmation after a newer selection", async () => {
    await mount();
    await open();
    await draft();
    const confirmation = deferred();
    mocks.confirm.mockReturnValueOnce(confirmation.promise);
    await open(1);
    await open();
    await draft("Current peer draft");
    confirmation.resolve(true);
    await flush();
    expect(host.querySelector(".chat-peer-name").textContent).toBe("Peer two");
    expect(host.querySelector("textarea").value).toBe("Current peer draft");
  });
  it("requests newest 50 explicitly and loads older pages without losing current messages", async () => {
    rows = Array.from({ length: 50 }, (_, i) => ({
      id: i + 51,
      senderId: 2,
      receiverId: 1,
      content: "Recent " + i,
    }));
    await mount();
    await open();
    expect(mocks.http.get).toHaveBeenCalledWith(
      "/api/messages/conversation/2",
      { params: { page: 1, size: 50, order: "desc" } },
    );
    rows = [{ id: 1, senderId: 2, receiverId: 1, content: "Earliest" }];
    host.querySelector(".chat-header button").click();
    await flush();
    expect(host.querySelectorAll(".chat-bubble")).toHaveLength(51);
    expect(host.querySelector(".chat-bubble").textContent).toBe("Earliest");
    expect(host.querySelector(".chat-header button")).toBeNull();
  });
  it("guards switching conversations and leaving with unsaved input", async () => {
    await mount();
    await open();
    await draft();
    mocks.confirm.mockRejectedValue("cancel");
    await open(1);
    expect(host.querySelector(".chat-peer-name").textContent).toBe("Peer two");
    expect(host.querySelector("textarea").value).toBe("Synthetic draft");
    expect(await mocks.leave()).toBe(false);
  });
  it("clears account drafts and rejects a late send response without toast or new reads", async () => {
    await mount();
    await open();
    await draft();
    const pending = deferred();
    mocks.http.post.mockReturnValue(pending.promise);
    await send();
    mocks.auth.state.token = "";
    mocks.auth.state.profile = null;
    await flush();
    const reads = mocks.http.get.mock.calls.length;
    pending.resolve(
      ok({ id: 9, senderId: 1, receiverId: 2, content: "Synthetic draft" }),
    );
    await flush();
    expect(host.querySelector("textarea")).toBeNull();
    expect(host.querySelector(".chat-bubble")).toBeNull();
    expect(mocks.http.get).toHaveBeenCalledTimes(reads);
    expect(mocks.error).not.toHaveBeenCalled();
  });
  it("ignores a delayed previous peer read and does not mark the wrong conversation read", async () => {
    await mount();
    const pending = deferred();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/2") ? pending.promise : normalGet(url),
    );
    await open();
    await open(1);
    pending.resolve(
      ok([{ id: 8, senderId: 2, receiverId: 1, content: "Old peer" }]),
    );
    await flush();
    expect(host.querySelector(".chat-peer-name").textContent).toBe(
      "Peer three",
    );
    expect(host.textContent).not.toContain("Old peer");
    expect(mocks.http.put.mock.calls.map((x) => x[0])).toEqual([
      "/api/messages/read/3",
    ]);
  });
});

describe("message realtime HTTP refresh", () => {
  it("merges fetched messages while keeping draft and issuing no read receipt or send", async () => {
    await mount();
    await open();
    await draft("Keep this unsent text");
    mocks.http.put.mockClear();
    rows = [
      { id: 19, senderId: 2, receiverId: 1, content: "HTTP new message" },
    ];
    realtime.notificationRevision.value++;
    await flush();
    expect(host.textContent).toContain("HTTP new message");
    expect(host.querySelector("textarea").value).toBe("Keep this unsent text");
    expect(mocks.http.put).not.toHaveBeenCalled();
    expect(mocks.http.post).not.toHaveBeenCalled();
  });
  it("rejects a previous account's delayed realtime read", async () => {
    await mount();
    await open();
    const pending = deferred();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/2") ? pending.promise : normalGet(url),
    );
    realtime.notificationRevision.value++;
    await flush();
    mocks.auth.state.accountRevision++;
    await flush();
    pending.resolve(
      ok([
        {
          id: 19,
          senderId: 2,
          receiverId: 1,
          content: "Stale realtime private content",
        },
      ]),
    );
    await flush();
    expect(host.textContent).not.toContain("Stale realtime private content");
    expect(host.querySelector(".chat-bubble")).toBeNull();
  });
});
describe("realtime read recovery", () => {
  it("clears a failed realtime source only after a successful HTTP retry", async () => {
    await mount();
    await open();
    await draft("Keep on reconnect");
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/2")
        ? Promise.reject(new Error("offline"))
        : normalGet(url),
    );
    realtime.notificationRevision.value++;
    await flush();
    expect(host.textContent).toContain(
      "messagesPage.messages.loadMessagesFailed",
    );
    mocks.http.get.mockImplementation(normalGet);
    realtime.notificationRevision.value++;
    await flush();
    expect(host.querySelector("textarea").value).toBe("Keep on reconnect");
    expect(host.querySelector("textarea").disabled).toBe(false);
  });
});

describe("message role revocation", () => {
  it("clears same-id PENDING drafts and rejects late private HTTP reads", async () => {
    await mount();
    await open();
    await draft("Revoked draft");
    const pending = deferred();
    mocks.http.get.mockReturnValue(pending.promise);
    realtime.notificationRevision.value++;
    await flush();
    mocks.auth.state.profile.role = "PENDING";
    await flush();
    const reads = mocks.http.get.mock.calls.length;
    pending.resolve(
      ok([
        {
          id: 99,
          senderId: 2,
          receiverId: 1,
          content: "Revoked private message",
        },
      ]),
    );
    await flush();
    realtime.notificationRevision.value++;
    await flush();
    expect(host.querySelector("textarea")).toBeNull();
    expect(host.textContent).not.toContain("Revoked private message");
    expect(host.textContent).not.toContain("Peer two");
    expect(mocks.http.get).toHaveBeenCalledTimes(reads);
  });
});
