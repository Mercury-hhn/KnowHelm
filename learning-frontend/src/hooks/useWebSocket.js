import SockJS from "sockjs-client/dist/sockjs";
import { Client } from "@stomp/stompjs";
import { onMounted, onBeforeUnmount, readonly, ref, watch } from "vue";
import { useAuthStore } from "@/store/auth";
import http from "@/api/http";

// One transport per application, with no private payloads in browser storage.
// Push is an invalidation signal: the existing HTTP APIs remain authoritative.
const connected = ref(false);
const notificationRevision = ref(0);
let owners = 0;
let epoch = 0;
let sessionKey = "";
let client = null;
let discovery = null;
let reconnectTimer = null;
let invalidationTimer = null;
let retry = 0;
let skipOptionalTopics = false;

const identity = (auth) =>
  JSON.stringify([
    auth.accountRevision,
    auth.profile?.id,
    auth.profile?.role,
    auth.token,
  ]);
const eligible = (auth) =>
  Boolean(
    auth.token &&
      auth.profile?.id &&
      ["STUDENT", "TEACHER", "ADMIN"].includes(auth.profile?.role),
  );

const stop = () => {
  ++epoch;
  clearTimeout(reconnectTimer);
  clearTimeout(invalidationTimer);
  reconnectTimer = null;
  invalidationTimer = null;
  discovery?.abort();
  discovery = null;
  const previous = client;
  client = null;
  connected.value = false;
  // force also closes a socket whose CONNECT has not finished yet.
  if (previous) {
    // Ask STOMP to send a DISCONNECT first so the server can remove the
    // session cleanly. A bounded force close handles CONNECT-in-flight and
    // transports that never acknowledge the graceful shutdown.
    const graceful = previous.deactivate().catch(() => {});
    const force = window.setTimeout(() => {
      try {
        previous.forceDisconnect();
      } catch {
        // The transport may already be closed.
      }
    }, 1000);
    void graceful.finally(() => window.clearTimeout(force));
  }
};

const start = (auth) => {
  if (!owners || !eligible(auth)) return;
  const scope = epoch;
  const key = identity(auth);
  const current = () =>
    owners > 0 &&
    scope === epoch &&
    sessionKey === key &&
    identity(auth) === key &&
    client === transport;
  const transport = new Client({
    webSocketFactory: () => new SockJS("/ws"),
    connectHeaders: { Authorization: `Bearer ${auth.token}` },
    reconnectDelay: 0,
    connectionTimeout: 10000,
    debug: () => {},
  });
  client = transport;
  const invalidate = () => {
    if (!current()) return;
    clearTimeout(invalidationTimer);
    invalidationTimer = setTimeout(() => {
      invalidationTimer = null;
      if (current()) ++notificationRevision.value;
    }, 200);
  };
  let established = false;
  const subscriptions = new Set();
  const subscribe = (destination) => {
    if (!current() || !transport.connected || subscriptions.has(destination))
      return;
    subscriptions.add(destination);
    transport.subscribe(destination, invalidate);
  };
  transport.onConnect = () => {
    if (!current()) {
      void transport.deactivate({ force: true }).catch(() => {});
      return;
    }
    connected.value = true;
    established = true;
    retry = 0;
    subscribe("/user/queue/notifications");
    subscribe("/topic/global");
    invalidate();
    if (auth.profile.role === "ADMIN" || skipOptionalTopics) return;
    discovery?.abort();
    const controller = new window.AbortController();
    discovery = controller;
    const teacher = auth.profile.role === "TEACHER";
    const get = (path) =>
      http.get(path, { signal: controller.signal, silentHttpError: true });
    void Promise.allSettled([
      get(teacher ? "/api/classes/teaching" : "/api/classes/learning"),
      get(teacher ? "/api/courses/teaching" : "/api/enrollments"),
    ]).then(([classes, courses]) => {
      if (!current() || controller.signal.aborted) return;
      const items = (result) =>
        result.status === "fulfilled" && Array.isArray(result.value?.data?.data)
          ? result.value.data.data
          : [];
      for (const item of items(classes)) {
        if (/^\d+$/.test(String(item?.id)))
          subscribe(`/topic/class/${item.id}`);
      }
      for (const item of items(courses)) {
        if (/^\d+$/.test(String(item?.courseId ?? item?.id)))
          subscribe(`/topic/course/${item.courseId ?? item.id}`);
      }
    });
  };
  transport.onStompError = () => {
    if (current()) {
      // One denied optional topic must not permanently disconnect the personal queue.
      skipOptionalTopics = true;
      transport.forceDisconnect();
    }
  };
  transport.onWebSocketClose = () => {
    if (!current()) return;
    connected.value = false;
    discovery?.abort();
    if (established) invalidate();
    clearTimeout(reconnectTimer);
    // Quiet recovery, bounded at one attempt per 30 seconds.
    const delay = Math.min(30000, 5000 * 2 ** Math.min(retry++, 3));
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      if (current()) start(auth);
    }, delay);
  };
  transport.activate();
};

/** Shell owns the connection; pages observe revision and reload their HTTP state. */
export function useWebSocket({ owner = true } = {}) {
  const auth = useAuthStore();
  let mounted = false;
  const handleLogout = () => {
    if (!owner || !mounted) return;
    stop();
    sessionKey = "";
    retry = 0;
  };
  const sync = () => {
    if (!mounted || !owner) return;
    const next = identity(auth);
    if (next === sessionKey) return;
    stop();
    sessionKey = next;
    retry = 0;
    skipOptionalTopics = false;
    start(auth);
  };
  onMounted(() => {
    mounted = true;
    window.addEventListener("learning-auth-logout", handleLogout);
    if (!owner) return;
    ++owners;
    if (sessionKey !== identity(auth)) sync();
    else if (!client) start(auth);
  });
  // Keep the lifecycle tied to each reactive session field. Pinia setup-store
  // unwrapping can otherwise hide an intermediate token/profile mutation from
  // a serialized identity watcher during logout.
  watch(
    [
      () => auth.accountRevision,
      () => auth.token,
      () => auth.profile?.id,
      () => auth.profile?.role,
    ],
    sync,
    { flush: "sync" },
  );
  onBeforeUnmount(() => {
    mounted = false;
    window.removeEventListener("learning-auth-logout", handleLogout);
    if (!owner) return;
    if (--owners === 0) {
      stop();
      sessionKey = "";
      retry = 0;
    }
  });
  return {
    connected: readonly(connected),
    notificationRevision: readonly(notificationRevision),
  };
}

export default useWebSocket;
