/* eslint-disable vue/one-component-per-file */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import PodcastsPage from "./PodcastsPage.vue";
import en from "@/locales/en-US.json";

const get = vi.fn(),
  post = vi.fn(),
  remove = vi.fn(),
  confirm = vi.fn();
const messages = {
  error: vi.fn(),
  success: vi.fn(),
  warning: vi.fn(),
  info: vi.fn(),
};
let auth, route, leave, update, app, host;
vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => get(...args),
    post: (...args) => post(...args),
    delete: (...args) => remove(...args),
  },
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("vue-router", () => ({
  useRoute: () => route,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  onBeforeRouteLeave: (fn) => {
    leave = fn;
  },
  onBeforeRouteUpdate: (fn) => {
    update = fn;
  },
}));
vi.mock("element-plus", () => ({
  ElMessageBox: { confirm: (...args) => confirm(...args) },
}));
vi.mock("@/utils/notify", () => ({
  default: {
    error: (...args) => messages.error(...args),
    success: (...args) => messages.success(...args),
    warning: (...args) => messages.warning(...args),
    info: (...args) => messages.info(...args),
  },
}));
vi.mock("@/components/student/StudentMetricRail.vue", () => ({
  default: {
    props: ["items"],
    template:
      '<div data-metrics><span v-for="item in items" :key="item.label">{{ item.value }}</span></div>',
  },
}));
vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: { props: ["courseName"], template: "<div>{{ courseName }}</div>" },
}));
vi.mock("@/components/ui/EvidenceCards.vue", () => ({
  default: { template: "<div />" },
}));
vi.mock("@/components/ProtectedAudio.vue", () => ({
  default: {
    props: ["src"],
    emits: ["load-error"],
    template:
      '<audio :data-protected-src="src" controls @error="$emit(\'load-error\', $event)" />',
  },
}));
const response = (data) => ({ data: { data } });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const normalGet = (url) => {
  if (url === "/api/enrollments")
    return Promise.resolve(
      response([
        { id: 1, title: "Course A" },
        { id: 2, title: "Course B" },
      ]),
    );
  if (url === "/api/podcast/list")
    return Promise.resolve(
      response([
        { id: 11, title: "Track A", status: "new_unknown" },
        {
          id: 12,
          title: "Track B",
          status: "completed",
          audioUrl: "/files/audio.wav",
        },
      ]),
    );
  if (url.startsWith("/api/podcast/"))
    return Promise.resolve(
      response({
        id: Number(url.split("/").at(-1)),
        title: "Fetched detail",
        script: "Verified full script",
      }),
    );
  throw new Error(`Unexpected ${url}`);
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(PodcastsPage);
  app.use(
    createI18n({ legacy: false, locale: "en-US", messages: { "en-US": en } }),
  );
  app.component("ElButton", {
    props: { disabled: Boolean, loading: Boolean },
    template: '<button :disabled="disabled || loading"><slot /></button>',
  });
  app.component("ElDialog", {
    props: { modelValue: [String, Number, Boolean] },
    template:
      '<section v-if="modelValue" role="dialog"><slot /><slot name="footer" /></section>',
  });
  app.component("ElForm", {
    template: "<form @submit.prevent><slot /></form>",
  });
  app.component("ElFormItem", {
    props: { label: String },
    template: "<label>{{label}}<slot /></label>",
  });
  app.component("ElInput", {
    props: { modelValue: [String, Number, Boolean] },
    emits: ["update:modelValue"],
    template:
      '<input :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)" />',
  });
  app.component("ElSelect", {
    props: { modelValue: [String, Number, Boolean] },
    emits: ["update:modelValue"],
    template:
      '<select :value="modelValue" @change="$emit(\'update:modelValue\', Number($event.target.value))"><slot /></select>',
  });
  app.component("ElOption", {
    props: { value: [String, Number], label: String },
    template: '<option :value="value">{{label}}</option>',
  });
  app.component("ElTag", { template: "<span><slot /></span>" });
  app.mount(host);
  await flush();
};
const click = async (selector) => {
  host.querySelector(selector).click();
  await flush();
};
const input = async (index, value) => {
  const el = host.querySelectorAll("input")[index];
  el.value = value;
  el.dispatchEvent(new window.Event("input", { bubbles: true }));
  await flush();
};
const openGenerate = () => click(".workspace-action--primary");
beforeEach(() => {
  auth = reactive({
    profile: { id: 1 },
    accountRevision: 0,
    isAuthenticated: true,
    isTeacher: false,
    isAdmin: false,
  });
  route = reactive({ path: "/podcasts", query: { courseId: "1" } });
  get.mockReset().mockImplementation(normalGet);
  post.mockReset();
  remove.mockReset().mockResolvedValue(response({}));
  confirm.mockReset().mockResolvedValue("confirm");
  Object.values(messages).forEach((fn) => fn.mockReset());
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});

describe("PodcastsPage real component lifecycle", () => {
  it("offers teachers only owned courses even when another course is enrolled", async () => {
    auth.isTeacher = true;
    get.mockImplementation((url) =>
      url === "/api/courses/teaching"
        ? Promise.resolve(response([{ id: 7, title: "Owned teaching course" }]))
        : normalGet(url),
    );
    await mount();
    await openGenerate();
    expect(
      [...host.querySelectorAll("option")].map((option) => option.textContent),
    ).toContain("Owned teaching course");
    expect(
      [...host.querySelectorAll("option")].map((option) => option.textContent),
    ).not.toContain("Course A");
    expect(get.mock.calls.some(([url]) => url === "/api/enrollments")).toBe(
      false,
    );
  });
  it("list failure shows unknown metrics without a false empty state, and retry recovers", async () => {
    get.mockImplementation((url) =>
      url === "/api/podcast/list"
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector("[role=alert]")).not.toBeNull();
    expect(host.querySelector(".empty-state")).toBeNull();
    expect(host.querySelector("[data-metrics]").textContent).toBe("------");
    get.mockImplementation(normalGet);
    await click(".content-error button");
    expect(host.querySelectorAll(".podcast-card")).toHaveLength(2);
    expect(host.textContent).toContain(en.podcastsPage.card.unknown);
    expect(host.querySelector("audio")).toBeNull();
  });
  it("course change reloads the scoped list and ignores the old response", async () => {
    const old = deferred();
    get.mockImplementation((url, config) =>
      url === "/api/podcast/list" && Number(config.params.courseId) === 1
        ? old.promise
        : normalGet(url),
    );
    await mount();
    route.query = { courseId: "2" };
    await flush();
    expect(get).toHaveBeenCalledWith(
      "/api/podcast/list",
      expect.objectContaining({ params: { courseId: 2 } }),
    );
    old.resolve(response([{ id: 99, title: "STALE COURSE" }]));
    await flush();
    expect(host.textContent).not.toContain("STALE COURSE");
    expect(host.textContent).toContain("Course B");
  });
  it("account change immediately clears detail and rejects a late private response", async () => {
    const old = deferred();
    get.mockImplementation((url) =>
      url === "/api/podcast/11" ? old.promise : normalGet(url),
    );
    await mount();
    await click(".detail-btn");
    auth.profile = { id: 2 };
    auth.accountRevision++;
    await flush();
    old.resolve(
      response({ id: 11, title: "OLD ACCOUNT PRIVATE", script: "secret" }),
    );
    await flush();
    expect(host.textContent).not.toContain("OLD ACCOUNT PRIVATE");
    expect(host.querySelector("[role=dialog]")).toBeNull();
  });
  it("detail failure never substitutes the card as a successful detail", async () => {
    get.mockImplementation((url) =>
      url === "/api/podcast/11"
        ? Promise.reject({ response: { status: 403 } })
        : normalGet(url),
    );
    await mount();
    await click(".detail-btn");
    expect(host.querySelector("[role=dialog] [role=alert]")).not.toBeNull();
    expect(host.querySelector(".detail-body")).toBeNull();
    get.mockImplementation(normalGet);
    await click("[role=dialog] [role=alert] button");
    expect(host.querySelector(".detail-script").textContent).toContain(
      "Verified full script",
    );
  });
  it("delete confirmation captures the clicked id even when another detail opens", async () => {
    const confirmation = deferred();
    confirm.mockReturnValue(confirmation.promise);
    await mount();
    await click(".detail-btn--danger");
    await click(".podcast-card:nth-child(2) .podcast-actions .detail-btn");
    confirmation.resolve("confirm");
    await flush();
    expect(remove).toHaveBeenCalledExactlyOnceWith("/api/podcast/11");
    expect(host.querySelector(".detail-body")).not.toBeNull();
  });
  it("generation is single flight, snapshots the payload and ignores a later account result", async () => {
    const pending = deferred();
    post.mockReturnValue(pending.promise);
    await mount();
    await openGenerate();
    await input(1, "My review");
    await input(2, "My guidance");
    const button = host.querySelector(".podcasts-generate-footer__submit");
    button.click();
    button.click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post.mock.calls[0][1]).toEqual({
      courseId: 1,
      sectionId: null,
      title: "My review",
      content: "My guidance",
    });
    auth.profile = { id: 2 };
    await flush();
    pending.resolve(response({ status: "processing" }));
    await flush();
    expect(messages.success).not.toHaveBeenCalled();
    expect(host.querySelector("[role=dialog]")).toBeNull();
  });
  it("ambiguous generation failure preserves input and blocks automatic duplicate retry", async () => {
    post.mockRejectedValue(new Error("network"));
    await mount();
    await openGenerate();
    await input(1, "Keep title");
    await click(".podcasts-generate-footer__submit");
    expect(
      host.querySelector(".podcasts-generate-footer__submit").disabled,
    ).toBe(true);
    expect(host.querySelectorAll("input")[1].value).toBe("Keep title");
    expect(host.textContent).toContain(en.podcastsPage.messages.writeUncertain);
    expect(post).toHaveBeenCalledTimes(1);
  });
  it("empty AI draft does not overwrite manual text or report success", async () => {
    post.mockResolvedValue(response({ script: "" }));
    await mount();
    await openGenerate();
    await input(1, "Title");
    await input(2, "Manual notes");
    await click(".podcasts-generate-form__draft");
    expect(host.querySelectorAll("input")[2].value).toBe("Manual notes");
    expect(messages.success).not.toHaveBeenCalled();
    expect(messages.warning).toHaveBeenCalledWith(
      en.podcastsPage.messages.draftEmpty,
    );
  });
  it("cancelled discard keeps draft; route update/leave and tab close protect unsaved input", async () => {
    await mount();
    await openGenerate();
    await input(1, "Unsaved");
    confirm.mockRejectedValue("cancel");
    await click(".podcasts-generate-footer__cancel");
    expect(host.querySelector("[role=dialog]")).not.toBeNull();
    expect(await leave()).toBe(false);
    expect(
      await update({ query: { courseId: "2" } }, { query: { courseId: "1" } }),
    ).toBe(false);
    const event = new window.Event("beforeunload", { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
    confirm.mockResolvedValue("confirm");
    await click(".podcasts-generate-footer__cancel");
    expect(host.querySelector("[role=dialog]")).toBeNull();
    expect(await leave()).toBe(true);
  });
  it("protected audio is mounted only after an explicit listen action and removed on logout", async () => {
    await mount();
    expect(host.querySelector("audio")).toBeNull();
    await click(".podcast-player-shell button");
    expect(host.querySelector("audio").dataset.protectedSrc).toBe(
      "/files/audio.wav",
    );
    auth.isAuthenticated = false;
    await flush();
    expect(host.querySelector("audio")).toBeNull();
  });
  it("late AI draft cannot overwrite a newer local edit and repeated clicks stay single flight", async () => {
    const pending = deferred();
    post.mockReturnValue(pending.promise);
    await mount();
    await openGenerate();
    await input(1, "Draft title");
    await input(2, "Original text");
    const button = host.querySelector(".podcasts-generate-form__draft");
    button.click();
    button.click();
    await flush();
    expect(post).toHaveBeenCalledTimes(1);
    await input(2, "New manual text");
    pending.resolve(response({ script: "OLD AI DRAFT" }));
    await flush();
    expect(host.querySelectorAll("input")[2].value).toBe("New manual text");
    expect(messages.success).not.toHaveBeenCalled();
  });
  it("account switch before deletion confirmation prevents a stale write", async () => {
    const pending = deferred();
    confirm.mockReturnValue(pending.promise);
    await mount();
    await click(".detail-btn--danger");
    auth.profile = { id: 2 };
    await flush();
    pending.resolve("confirm");
    await flush();
    expect(remove).not.toHaveBeenCalled();
  });
  it("external audio URLs never mount an unprotected player", async () => {
    get.mockImplementation((url) =>
      url === "/api/podcast/list"
        ? Promise.resolve(
            response([
              {
                id: 11,
                title: "External",
                status: "completed",
                audioUrl: "https://external.invalid/files/audio.wav",
              },
            ]),
          )
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector("audio")).toBeNull();
    expect(host.querySelector(".podcast-player-shell button")).toBeNull();
  });
  it("audio error is explicit and a fresh user retry remounts the player", async () => {
    await mount();
    await click(".podcast-player-shell button");
    host.querySelector("audio").dispatchEvent(new window.Event("error"));
    await flush();
    expect(host.querySelector("audio")).toBeNull();
    expect(
      host.querySelector(".podcast-player-shell [role=alert]"),
    ).not.toBeNull();
    await click(".podcast-player-shell button");
    expect(host.querySelector("audio")).not.toBeNull();
    expect(host.querySelector(".podcast-player-shell [role=alert]")).toBeNull();
  });
  it("ambiguous delete is reconciled with a read and never automatically repeated", async () => {
    remove.mockRejectedValue({ response: { status: 503 } });
    await mount();
    const reads = get.mock.calls.filter(
      ([url]) => url === "/api/podcast/list",
    ).length;
    await click(".detail-btn--danger");
    expect(remove).toHaveBeenCalledTimes(1);
    expect(
      get.mock.calls.filter(([url]) => url === "/api/podcast/list"),
    ).toHaveLength(reads + 1);
    expect(messages.error).toHaveBeenCalledWith(
      en.podcastsPage.messages.writeUncertain,
    );
    expect(messages.success).not.toHaveBeenCalled();
  });
  it.each([{ status: "processing" }, { id: 13 }])(
    "incomplete generation acceptance %j preserves the draft and blocks duplicate submission",
    async (payload) => {
      post.mockResolvedValue(response(payload));
      await mount();
      await openGenerate();
      await input(1, "Keep uncertain draft");
      await click(".podcasts-generate-footer__submit");
      expect(host.querySelectorAll("input")[1].value).toBe(
        "Keep uncertain draft",
      );
      expect(
        host.querySelector(".podcasts-generate-footer__submit").disabled,
      ).toBe(true);
      expect(
        host.querySelector("[role=dialog] [role=alert]").textContent,
      ).toContain(en.podcastsPage.messages.writeUncertain);
      expect(messages.success).not.toHaveBeenCalled();
      expect(post).toHaveBeenCalledTimes(1);
    },
  );
  it("confirmed generation acceptance clears the submitted draft and refreshes the list", async () => {
    post.mockResolvedValue(response({ id: 13, status: "processing" }));
    await mount();
    await openGenerate();
    await input(1, "Confirmed draft");
    await click(".podcasts-generate-footer__submit");
    expect(host.querySelector("[role=dialog]")).toBeNull();
    expect(messages.success).toHaveBeenCalled();
    expect(post).toHaveBeenCalledTimes(1);
  });
});
