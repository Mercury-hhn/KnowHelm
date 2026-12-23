import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive } from "vue";
import { useWebSocket } from "./useWebSocket";

const state = vi.hoisted(() => ({ clients: [], auth: null, get: vi.fn() }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("@/api/http", () => ({ default: { get: state.get } }));
vi.mock("sockjs-client/dist/sockjs", () => ({ default: class {} }));
vi.mock("@stomp/stompjs", () => ({
  Client: class {
    connected = false;
    subscriptions = [];
    deactivate = vi.fn(async () => {
      this.connected = false;
    });
    activate = vi.fn();
    forceDisconnect = vi.fn(() => this.onWebSocketClose());
    constructor(options) {
      Object.assign(this, options);
      state.clients.push(this);
    }
    subscribe(destination, callback) {
      this.subscriptions.push({ destination, callback });
    }
  },
}));
const apps = [];
const mount = (owner = true) => {
  let api;
  const app = createApp(
    defineComponent({
      setup() {
        api = useWebSocket({ owner });
        return () => h("div");
      },
    }),
  );
  app.mount(document.createElement("div"));
  apps.push(app);
  return api;
};
const open = (client) => {
  client.connected = true;
  client.onConnect();
};
const flush = async () => {
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
};
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
beforeEach(() => {
  vi.useFakeTimers();
  state.clients.length = 0;
  state.get.mockReset().mockResolvedValue({ data: { code: 0, data: [] } });
  state.auth = reactive({
    token: "synthetic-a",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
  });
});
afterEach(() => {
  while (apps.length) apps.pop().unmount();
  vi.clearAllTimers();
  vi.useRealTimers();
});
describe("actual shared STOMP hook lifecycle", () => {
  it("shares one owner transport and only invalidates after connect/push; no HTTP writes or storage", async () => {
    const storage = vi.spyOn(window.Storage.prototype, "setItem");
    const first = mount(),
      second = mount(),
      observer = mount(false);
    expect(state.clients).toHaveLength(1);
    const client = state.clients[0];
    expect(client.connectHeaders).toEqual({
      Authorization: "Bearer synthetic-a",
    });
    expect(client.reconnectDelay).toBe(0);
    open(client);
    await flush();
    expect(client.subscriptions.map((row) => row.destination)).toEqual([
      "/user/queue/notifications",
      "/topic/global",
    ]);
    const revision = observer.notificationRevision.value;
    client.subscriptions[0].callback({
      body: '{"read":true,"content":"untrusted"}',
    });
    client.subscriptions[0].callback({ body: "invalid" });
    await vi.advanceTimersByTimeAsync(200);
    expect(observer.notificationRevision.value).toBe(revision + 1);
    expect(first.connected.value).toBe(true);
    expect(second.connected.value).toBe(true);
    expect(storage).not.toHaveBeenCalled();
    apps.shift().unmount();
    expect(client.deactivate).not.toHaveBeenCalled();
    storage.mockRestore();
  });
  it("token rotation closes pending CONNECT and rejects late callbacks and discoveries", async () => {
    const pending = deferred();
    state.get.mockReturnValue(pending.promise);
    const api = mount();
    const first = state.clients[0];
    open(first);
    state.auth.token = "synthetic-rotated";
    expect(first.deactivate).toHaveBeenCalled();
    expect(state.clients).toHaveLength(2);
    first.onConnect();
    pending.resolve({ data: { data: [{ id: 99 }] } });
    await flush();
    expect(first.subscriptions.map((row) => row.destination)).not.toContain(
      "/topic/class/99",
    );
    expect(api.connected.value).toBe(false);
    expect(state.clients[1].connectHeaders.Authorization).toBe(
      "Bearer synthetic-rotated",
    );
  });
  it("account/role change drops old push, logout cancels reconnect, and unmount closes pending socket", async () => {
    const api = mount();
    const first = state.clients[0];
    open(first);
    await flush();
    state.auth.profile = { id: 2, role: "TEACHER" };
    const second = state.clients[1];
    const revision = api.notificationRevision.value;
    first.subscriptions[0].callback({});
    first.onWebSocketClose();
    await vi.advanceTimersByTimeAsync(30000);
    expect(api.notificationRevision.value).toBe(revision);
    expect(state.clients).toHaveLength(2);
    second.onWebSocketClose();
    state.auth.token = "";
    await vi.advanceTimersByTimeAsync(60000);
    expect(state.clients).toHaveLength(2);
    expect(second.deactivate).toHaveBeenCalled();
    state.auth.token = "synthetic-new";
    const last = state.clients.at(-1);
    apps.pop().unmount();
    expect(last.deactivate).toHaveBeenCalled();
    expect(api.connected.value).toBe(false);
  });
  it("stops the owner immediately on the shared logout event", async () => {
    const api = mount();
    const client = state.clients[0];
    open(client);
    await flush();
    window.dispatchEvent(new window.Event("learning-auth-logout"));
    expect(client.deactivate).toHaveBeenCalled();
    expect(api.connected.value).toBe(false);
    await vi.advanceTimersByTimeAsync(60000);
    expect(state.clients).toHaveLength(1);
  });
  it("backs off 5/10/20/30 seconds, re-reads after disconnect/connect, and cancels on final release", async () => {
    const api = mount();
    const revision = api.notificationRevision.value;
    for (const delay of [5000, 10000, 20000, 30000, 30000]) {
      const count = state.clients.length;
      state.clients.at(-1).onWebSocketClose();
      await vi.advanceTimersByTimeAsync(delay - 1);
      expect(state.clients).toHaveLength(count);
      await vi.advanceTimersByTimeAsync(1);
      expect(state.clients).toHaveLength(count + 1);
    }
    expect(api.notificationRevision.value).toBe(revision);
    const last = state.clients.at(-1);
    open(last);
    await flush();
    await vi.advanceTimersByTimeAsync(200);
    expect(api.connected.value).toBe(true);
    last.onWebSocketClose();
    apps.pop().unmount();
    const count = state.clients.length;
    await vi.advanceTimersByTimeAsync(60000);
    expect(state.clients).toHaveLength(count);
  });
  it("discovers only numeric member topics, deduplicates, and leaves administrator discovery empty", async () => {
    state.get.mockImplementation((path) =>
      Promise.resolve({
        data: {
          data: path.includes("classes")
            ? [{ id: 5 }, { id: 5 }, { id: "bad" }]
            : [{ courseId: 8 }],
        },
      }),
    );
    mount();
    open(state.clients[0]);
    await flush();
    expect(
      state.clients[0].subscriptions.map((row) => row.destination),
    ).toEqual([
      "/user/queue/notifications",
      "/topic/global",
      "/topic/class/5",
      "/topic/course/8",
    ]);
    state.auth.profile = { id: 3, role: "ADMIN" };
    state.get.mockClear();
    open(state.clients.at(-1));
    await flush();
    expect(state.get).not.toHaveBeenCalled();
  });
});

describe("transport generations", () => {
  it("ignores callbacks from the closed transport after reconnect within the same account", async () => {
    const api = mount();
    const first = state.clients[0];
    open(first);
    await flush();
    first.onWebSocketClose();
    await vi.advanceTimersByTimeAsync(5000);
    const next = state.clients[1];
    open(next);
    await flush();
    await vi.advanceTimersByTimeAsync(200);
    const revision = api.notificationRevision.value;
    first.onWebSocketClose();
    first.onConnect();
    first.subscriptions[0].callback({});
    await vi.advanceTimersByTimeAsync(30000);
    expect(api.connected.value).toBe(true);
    expect(api.notificationRevision.value).toBe(revision);
    expect(state.clients).toHaveLength(2);
  });
});

describe("optional topic rejection recovery", () => {
  it("recovers personal notifications without resubscribing a denied optional topic", async () => {
    state.get.mockResolvedValue({ data: { data: [{ id: 5 }] } });
    const api = mount();
    open(state.clients[0]);
    await flush();
    state.clients[0].onStompError();
    await vi.advanceTimersByTimeAsync(5000);
    const next = state.clients[1];
    state.get.mockClear();
    open(next);
    await flush();
    expect(api.connected.value).toBe(true);
    expect(next.subscriptions.map((row) => row.destination)).toEqual([
      "/user/queue/notifications",
      "/topic/global",
    ]);
    expect(state.get).not.toHaveBeenCalled();
  });
});
