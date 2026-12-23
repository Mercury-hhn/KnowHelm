import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive, ref } from "vue";
import { createI18n } from "vue-i18n";
import Notices from "./Notices.vue";

const { http, auth, notify, push } = vi.hoisted(() => ({
  http: { get: vi.fn(), put: vi.fn(), delete: vi.fn() },
  auth: {},
  notify: { success: vi.fn(), error: vi.fn() },
  push: vi.fn(),
}));
vi.mock("@/api/http", () => ({ default: http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth.state }));
vi.mock("@/utils/notify", () => ({ default: notify }));
vi.mock("vue-router", () => ({ useRouter: () => ({ push }) }));
const realtime = { notificationRevision: ref(0), connected: ref(false) };
vi.mock("@/hooks/useWebSocket", () => ({ useWebSocket: () => realtime }));
const ok = (data) => ({ data: { code: 0, data } });
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const flush = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
let app, host;
let history, count, missed, announcements;
const mount = async () => {
  host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp(Notices);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.component("el-dialog", {
    props: ["modelValue"],
    template: '<div v-if="modelValue"><slot /></div>',
  });
  app.config.warnHandler = () => {};
  app.mount(host);
  await flush();
};
const button = (key) =>
  [...host.querySelectorAll("button")].find((el) =>
    el.textContent.includes(key),
  );
const metrics = () =>
  [...host.querySelectorAll(".system-stat-copy strong")].map(
    (el) => el.textContent,
  );
beforeEach(() => {
  vi.clearAllMocks();
  auth.state = reactive({
    token: "owned-test-token",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
  });
  history = [
    {
      id: 1,
      title: "Current notice",
      content: "Personal message",
      read: false,
    },
  ];
  count = 1;
  missed = [];
  announcements = [];
  http.get.mockImplementation(async (url) =>
    ok(
      url.endsWith("history")
        ? history
        : url.endsWith("unread-count")
          ? { count }
          : url.endsWith("missed")
            ? missed
            : announcements,
    ),
  );
  http.put.mockResolvedValue(ok(null));
  http.delete.mockResolvedValue(ok(null));
});
afterEach(() => {
  app?.unmount();
  app = null;
  host?.remove();
});

describe("notice read/write and account lifecycle", () => {
  it("shows a read error instead of an empty inbox and retries from the visible button", async () => {
    const get = http.get.getMockImplementation();
    http.get.mockImplementation((url) =>
      url.endsWith("history")
        ? Promise.reject({ response: { status: 403 } })
        : get(url),
    );
    await mount();
    expect(host.textContent).toContain("noticesPage.states.forbidden");
    expect(host.querySelector(".empty-state")).toBeNull();
    http.get.mockImplementation(get);
    button("common.retry").click();
    await flush();
    expect(host.textContent).toContain("Current notice");
  });

  it("keeps failed counts unknown and refreshes metadata on a DOM click", async () => {
    const get = http.get.getMockImplementation();
    http.get.mockImplementation((url) =>
      url.endsWith("unread-count")
        ? Promise.reject(new Error("offline"))
        : get(url),
    );
    await mount();
    expect(metrics()[0]).toBe("--");
    expect(host.textContent).toContain("noticesPage.states.metaFailed");
    count = 7;
    http.get.mockImplementation(get);
    button("noticesPage.actions.refreshMeta").click();
    await flush();
    expect(metrics()[0]).toBe("7");
  });

  it("rejects older metadata after a newer refresh", async () => {
    await mount();
    const old = deferred();
    const get = http.get.getMockImplementation();
    http.get.mockImplementationOnce(() => old.promise).mockImplementation(get);
    button("noticesPage.actions.refreshMeta").click();
    count = 9;
    button("noticesPage.actions.refreshMeta").click();
    await flush();
    old.resolve(ok({ count: 99 }));
    await flush();
    expect(metrics()[0]).toBe("9");
  });

  it("clears old content synchronously on account switch and rejects old reads", async () => {
    const old = deferred();
    const get = http.get.getMockImplementation();
    http.get.mockImplementation((url) =>
      url.endsWith("history") ? old.promise : get(url),
    );
    await mount();
    history = [{ id: 2, title: "New account", read: false }];
    http.get.mockImplementation(get);
    auth.state.accountRevision++;
    await flush();
    old.resolve(ok([{ id: 1, title: "Old secret", read: false }]));
    await flush();
    expect(host.textContent).toContain("New account");
    expect(host.textContent).not.toContain("Old secret");
    auth.state.token = "";
    await flush();
    expect(host.textContent).not.toContain("New account");
    expect(metrics()).toEqual(["--", "--", "--", "--"]);
  });

  it("does not decrement a partial-page unread count twice after reading", async () => {
    count = 2;
    await mount();
    http.put.mockImplementation(async () => {
      count = 1;
      history = [{ ...history[0], read: true }];
      return ok(null);
    });
    host.querySelector(".notice-card").click();
    await flush();
    expect(metrics()[0]).toBe("1");
    expect(host.querySelector(".notice-card.unread")).toBeNull();
  });

  it("keeps a denied deletion visible and prevents duplicate writes", async () => {
    const pending = deferred();
    http.delete.mockReturnValue(pending.promise);
    await mount();
    const remove = host.querySelector(".delete-btn");
    remove.click();
    remove.click();
    await flush();
    expect(http.delete).toHaveBeenCalledTimes(1);
    pending.resolve(Promise.reject({ response: { status: 403 } }));
    await flush();
    expect(host.textContent).toContain("Current notice");
    expect(notify.success).not.toHaveBeenCalled();
  });

  it("ignores a previous account's write result and navigation", async () => {
    const pending = deferred();
    history[0].link = "/assignments";
    http.put.mockReturnValue(pending.promise);
    await mount();
    host.querySelector(".notice-card").click();
    history = [{ id: 2, title: "Next account", read: false }];
    auth.state.accountRevision++;
    await flush();
    pending.resolve(ok(null));
    await flush();
    expect(host.textContent).toContain("Next account");
    expect(push).not.toHaveBeenCalled();
  });

  it("shows announcement errors rather than a fake empty success", async () => {
    const get = http.get.getMockImplementation();
    http.get.mockImplementation((url) =>
      url === "/api/notices" ? Promise.reject(new Error("offline")) : get(url),
    );
    await mount();
    button("noticesPage.tabs.announcements").click();
    await flush();
    expect(host.querySelector(".tab-content [role=alert]")).not.toBeNull();
    expect(metrics().slice(2)).toEqual(["--", "--"]);
    expect(host.querySelector(".empty-state")).toBeNull();
  });
});

describe("announcement detail", () => {
  it("renders the sanitized announcement body in the detail dialog", async () => {
    announcements = [
      {
        id: 9,
        title: "Exam week",
        content: "Bring your **student ID**\n<img src=x onerror=alert(1)>",
        createdAt: "2026-11-01T08:00:00",
      },
    ];
    await mount();
    button("noticesPage.actions.openAnnouncement").click();
    await flush();
    const body = host.querySelector(".detail-body");
    expect(body).not.toBeNull();
    expect(body.querySelector("strong")?.textContent).toBe("student ID");
    expect(body.querySelector("br")).not.toBeNull();
    expect(body.querySelector("img")).toBeNull();
    expect(body.textContent).toContain("Bring your");
  });
});

describe("notice realtime invalidation", () => {
  it("re-reads HTTP history and count without pushing read writes, then ignores logout", async () => {
    await mount();
    history = [{ id: 10, title: "HTTP confirmed update", read: false }];
    count = 7;
    realtime.notificationRevision.value++;
    await flush();
    expect(host.textContent).toContain("HTTP confirmed update");
    expect(metrics()[0]).toBe("7");
    expect(http.put).not.toHaveBeenCalled();
    expect(http.delete).not.toHaveBeenCalled();
    auth.state.token = "";
    await flush();
    const reads = http.get.mock.calls.length;
    realtime.notificationRevision.value++;
    await flush();
    expect(http.get).toHaveBeenCalledTimes(reads);
    expect(host.textContent).not.toContain("HTTP confirmed update");
  });
});

describe("notice role revocation", () => {
  it("clears same-id PENDING identity and rejects late private HTTP reads", async () => {
    await mount();
    const pending = deferred();
    http.get.mockReturnValue(pending.promise);
    realtime.notificationRevision.value++;
    await flush();
    auth.state.profile.role = "PENDING";
    await flush();
    const reads = http.get.mock.calls.length;
    pending.resolve(ok([{ id: 99, title: "Revoked private notice" }]));
    await flush();
    realtime.notificationRevision.value++;
    await flush();
    expect(host.textContent).not.toContain("Current notice");
    expect(host.textContent).not.toContain("Revoked private notice");
    expect(http.get).toHaveBeenCalledTimes(reads);
    expect(metrics()[0]).toBe("--");
  });
});
