import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import en from "../locales/en-US.json";
import Page from "./QuizAttempt.vue";

const auth = reactive({
  accountRevision: 0,
  profile: { id: 1 },
  isAuthenticated: true,
});
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
const route = reactive({ params: { id: "10" } });
const get = vi.fn();
const post = vi.fn();
const put = vi.fn();
const confirm = vi.fn();
vi.mock("vue-router", () => ({
  useRoute: () => route,
  useRouter: () => ({ back: vi.fn(), push: vi.fn() }),
}));
vi.mock("@/api/http", () => ({
  default: {
    get: (...a) => get(...a),
    post: (...a) => post(...a),
    put: (...a) => put(...a),
  },
}));
vi.mock("element-plus", () => ({
  ElMessageBox: { confirm: (...a) => confirm(...a) },
}));
vi.mock("@/utils/notify", () => ({
  default: { error: vi.fn(), warning: vi.fn() },
}));
const detail = (id) => ({
  data: {
    data: {
      quiz: { id, title: `Quiz ${id}`, durationMinutes: 60 },
      questions: [
        { id: 1, type: "SINGLE", content: "Choose", options: '["One","Two"]' },
      ],
    },
  },
});
const response = (row) => ({ data: { data: row } });
const flush = async () => {
  for (let i = 0; i < 10; i++) await Promise.resolve();
  await nextTick();
};
const deferred = () => {
  let resolve;
  const promise = new Promise((r) => {
    resolve = r;
  });
  return { promise, resolve };
};
let app;
let host;
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Page);
  app.component("ElInput", { template: "<textarea />" });
  app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
  app.mount(host);
  await flush();
};
beforeEach(() => {
  vi.clearAllMocks();
  auth.accountRevision = 0;
  auth.profile = { id: 1 };
  auth.isAuthenticated = true;
  route.params.id = "10";
  get.mockImplementation((url) =>
    Promise.resolve(
      url.endsWith("/attempt")
        ? response(null)
        : detail(Number(url.split("/").at(-1))),
    ),
  );
  post.mockResolvedValue(
    response({ status: "IN_PROGRESS", remainingSeconds: 65 }),
  );
  put.mockResolvedValue(response({ status: "PENDING_REVIEW", score: 4 }));
  confirm.mockResolvedValue(true);
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});

describe("quiz attempt lifecycle", () => {
  it("restores pending review without presenting a final score or restarting answers", async () => {
    post.mockResolvedValue(response({ status: "PENDING_REVIEW", score: 4 }));
    await mount();
    expect(host.textContent).toContain("awaiting teacher review");
    expect(host.querySelector(".result-score strong").textContent).toBe(
      "Pending review",
    );
    expect(host.querySelector(".question-panel")).toBeNull();
    expect(put).not.toHaveBeenCalled();
  });
  it("uses server remaining time and preserves zero instead of resetting one hour", async () => {
    await mount();
    expect(host.querySelector(".timer").textContent).toContain("01:05");
    route.params.id = "11";
    post.mockResolvedValue(
      response({ status: "IN_PROGRESS", remainingSeconds: 0 }),
    );
    await flush();
    expect(host.querySelector(".timer").textContent).toContain("00:00");
    expect(host.querySelector(".submit-btn").disabled).toBe(true);
    expect(host.querySelector('[role="radio"]').disabled).toBe(true);
    expect(host.textContent).toContain("answering time has ended");
    expect(put).not.toHaveBeenCalled();
  });
  it("late detail never starts or replaces the next quiz", async () => {
    const old = deferred();
    get.mockReturnValueOnce(old.promise);
    await mount();
    route.params.id = "11";
    await flush();
    old.resolve(detail(10));
    await flush();
    expect(host.textContent).toContain("Quiz 11");
    expect(post).toHaveBeenCalledTimes(1);
    expect(post.mock.calls[0][0]).toBe("/api/quizzes/11/start");
  });
  it("confirmation belonging to the old quiz cannot submit the next quiz", async () => {
    const old = deferred();
    confirm.mockReturnValueOnce(old.promise);
    await mount();
    host.querySelector(".submit-btn").click();
    await flush();
    route.params.id = "11";
    await flush();
    old.resolve(true);
    await flush();
    expect(put).not.toHaveBeenCalled();
  });
  it("discards old account details and ignores a confirmation resolved after logout", async () => {
    const pending = deferred();
    confirm.mockReturnValueOnce(pending.promise);
    await mount();
    host.querySelector('[role="radio"]').click();
    host.querySelector(".submit-btn").click();
    await flush();
    auth.isAuthenticated = false;
    await flush();
    pending.resolve(true);
    await flush();
    expect(put).not.toHaveBeenCalled();
    expect(host.querySelector(".question-panel")).toBeNull();
    expect(host.querySelector(".timer")).toBeNull();
  });
  it("rejects late details from an old account", async () => {
    const pending = deferred();
    get.mockReturnValueOnce(pending.promise);
    await mount();
    auth.accountRevision++;
    await flush();
    pending.resolve(detail(99));
    await flush();
    expect(host.textContent).toContain("Quiz 10");
    expect(host.textContent).not.toContain("Quiz 99");
  });
  it("keeps the answer and blocks retries when a gateway error cannot be confirmed", async () => {
    put.mockRejectedValue({ response: { status: 502 } });
    await mount();
    host.querySelector('[role="radio"]').click();
    host.querySelector(".submit-btn").click();
    await flush();
    expect(host.querySelector('[role="alert"]')?.textContent).toContain(
      en.quizAttempt.messages.submitUnknown,
    );
    expect(
      host.querySelector('[role="radio"]').getAttribute("aria-checked"),
    ).toBe("true");
    expect(host.querySelector(".submit-btn").disabled).toBe(true);
    host.querySelector(".submit-btn").click();
    await flush();
    expect(put).toHaveBeenCalledTimes(1);
  });
  it("restores an existing expired result through a read without starting", async () => {
    get.mockImplementation((url) =>
      Promise.resolve(
        url.endsWith("/attempt")
          ? response({ status: "SUBMITTED", score: 10, remainingSeconds: 0 })
          : detail(10),
      ),
    );
    await mount();
    expect(host.textContent).toContain("Submitted");
    expect(post).not.toHaveBeenCalled();
  });
  it("normal submit sends the current answers once and presents pending state", async () => {
    await mount();
    host.querySelector('[role="radio"]').click();
    host.querySelector(".submit-btn").click();
    await flush();
    expect(put).toHaveBeenCalledTimes(1);
    expect(put.mock.calls[0][0]).toBe("/api/quizzes/10/submit");
    expect(put.mock.calls[0][1]).toEqual({ 1: "A" });
    expect(put.mock.calls[0][2]).toEqual(
      expect.objectContaining({ signal: expect.any(globalThis.AbortSignal) }),
    );
    expect(host.textContent).toContain("awaiting teacher review");
  });

  it("re-reads the idempotent attempt after a submit timeout", async () => {
    let reads = 0;
    get.mockImplementation((url) => {
      if (url.endsWith("/attempt"))
        return Promise.resolve(
          response(++reads > 1 ? { status: "SUBMITTED", score: 8 } : null),
        );
      return Promise.resolve(detail(10));
    });
    let starts = 0;
    post.mockImplementation((url) => {
      if (url.endsWith("/start")) {
        starts += 1;
        return Promise.resolve(
          response(
            starts > 1
              ? { status: "SUBMITTED", score: 8 }
              : { status: "IN_PROGRESS", remainingSeconds: 65 },
          ),
        );
      }
      return Promise.resolve(
        response({ status: "IN_PROGRESS", remainingSeconds: 65 }),
      );
    });
    const timeout = new globalThis.DOMException("aborted", "AbortError");
    put.mockRejectedValue(timeout);
    await mount();
    host.querySelector('[role="radio"]').click();
    host.querySelector(".submit-btn").click();
    await flush();
    expect(put).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith("/api/quizzes/10/attempt", {
      silentHttpError: true,
    });
    expect(host.textContent).toContain("Submitted");
  });

  it("treats Axios cancellation as an unknown result and re-reads the attempt", async () => {
    let reads = 0;
    get.mockImplementation((url) =>
      Promise.resolve(
        url.endsWith("/attempt")
          ? response(++reads > 1 ? { status: "SUBMITTED", score: 9 } : null)
          : detail(10),
      ),
    );
    let starts = 0;
    post.mockImplementation((url) => {
      if (url.endsWith("/start")) {
        starts += 1;
        return Promise.resolve(
          response(
            starts > 1
              ? { status: "SUBMITTED", score: 9 }
              : { status: "IN_PROGRESS", remainingSeconds: 65 },
          ),
        );
      }
      return Promise.resolve(
        response({ status: "IN_PROGRESS", remainingSeconds: 65 }),
      );
    });
    put.mockRejectedValue({
      code: "ERR_CANCELED",
      config: { signal: { aborted: true } },
    });
    await mount();
    host.querySelector('[role="radio"]').click();
    host.querySelector(".submit-btn").click();
    await flush();
    expect(get).toHaveBeenCalledWith("/api/quizzes/10/attempt", {
      silentHttpError: true,
    });
    expect(host.textContent).toContain("Submitted");
  });
});
