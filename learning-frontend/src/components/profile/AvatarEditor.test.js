import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import en from "@/locales/en-US.json";
import AvatarEditor from "./AvatarEditor.vue";

let auth, app, host;
const upload = vi.fn(),
  get = vi.fn(),
  load = vi.fn(),
  revoke = vi.fn(),
  createUrl = vi.fn();
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("@/api/authApi", () => ({
  uploadProfileAvatar: (...args) => upload(...args),
}));
vi.mock("@/api/http", () => ({ default: { get: (...args) => get(...args) } }));
vi.mock("@/utils/protectedAsset", () => ({
  loadAuthenticatedBlob: (...args) => load(...args),
}));
vi.mock("element-plus", () => ({
  ElDialog: {
    props: ["modelValue"],
    emits: ["update:modelValue", "close"],
    template: '<div v-if="modelValue" role="dialog"><slot /></div>',
  },
}));
const response = (avatar = "/files/new.png", id = 1) => ({
  data: { code: 0, data: { id, role: "STUDENT", avatar } },
});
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
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(AvatarEditor);
  app.use(
    createI18n({ legacy: false, locale: "en-US", messages: { "en-US": en } }),
  );
  app.mount(host);
  await flush();
};
const click = async (selector) => {
  host.querySelector(selector).click();
  await flush();
};
const choose = async (
  file = new File(["synthetic"], "portrait.png", { type: "image/png" }),
) => {
  const input = host.querySelector("input[type=file]");
  Object.defineProperty(input, "files", { configurable: true, value: [file] });
  input.dispatchEvent(new window.Event("change"));
  await flush();
  return file;
};
const open = async () => {
  await mount();
  await click(".avatar-edit-trigger");
};
beforeEach(() => {
  auth = reactive({
    token: "synthetic",
    profile: { id: 1, role: "STUDENT", nickname: "First", avatar: null },
    accountRevision: 0,
    mergeProfile: vi.fn((value) => {
      auth.profile = { ...auth.profile, ...value };
    }),
  });
  upload.mockReset().mockResolvedValue(response());
  get.mockReset().mockResolvedValue(response());
  load
    .mockReset()
    .mockResolvedValue({ data: new Blob(["png"], { type: "image/png" }) });
  revoke.mockReset();
  let serial = 0;
  createUrl.mockReset().mockImplementation(() => `blob:owned-${++serial}`);
  vi.stubGlobal(
    "URL",
    class extends URL {
      static createObjectURL(...args) {
        return createUrl(...args);
      }
      static revokeObjectURL(...args) {
        revoke(...args);
      }
    },
  );
});
afterEach(() => {
  app?.unmount();
  host?.remove();
  vi.unstubAllGlobals();
});

describe("explicit private avatar saving", () => {
  it("only previews on selection and releases it on cancel without uploading", async () => {
    await open();
    await choose();
    expect(
      host.querySelector('img[alt="Selected avatar preview"]'),
    ).not.toBeNull();
    expect(upload).not.toHaveBeenCalled();
    await click(".avatar-editor__actions button");
    expect(host.querySelector("[role=dialog]")).toBeNull();
    expect(revoke).toHaveBeenCalledWith("blob:owned-1");
    await click(".avatar-edit-trigger");
    expect(host.querySelector("img")).toBeNull();
  });
  it("rejects mismatched formats, empty and oversized files without uploading", async () => {
    await open();
    for (const file of [
      new File(["x"], "portrait.svg", { type: "image/svg+xml" }),
      new File(["x"], "portrait.jpg", { type: "image/png" }),
      new File([], "portrait.png", { type: "image/png" }),
      new File([new Uint8Array(5 * 1024 * 1024 + 1)], "portrait.png", {
        type: "image/png",
      }),
    ]) {
      await choose(file);
      expect(host.querySelector("[role=alert]")).not.toBeNull();
      expect(host.querySelector(".avatar-editor__save").disabled).toBe(true);
    }
    expect(upload).not.toHaveBeenCalled();
    expect(createUrl).not.toHaveBeenCalled();
  });
  it("locks duplicate clicks and confirms the same account and reference before success", async () => {
    const pending = deferred();
    upload.mockReturnValue(pending.promise);
    await open();
    const file = await choose();
    await click(".avatar-editor__save");
    await click(".avatar-editor__save");
    expect(upload).toHaveBeenCalledTimes(1);
    expect(get).not.toHaveBeenCalled();
    expect(upload.mock.calls[0].slice(0, 3)).toEqual([file, "", "synthetic"]);
    pending.resolve(response());
    await flush();
    expect(get).toHaveBeenCalledWith(
      "/api/auth/profile",
      expect.objectContaining({ signal: expect.any(window.AbortSignal) }),
    );
    expect(auth.profile.avatar).toBe("/files/new.png");
    expect(host.textContent).toContain(en.me.avatar.saved);
    expect(host.querySelector("[role=dialog]")).toBeNull();
  });
  it("does not accept an unrelated profile reference as a confirmed save", async () => {
    get.mockResolvedValue(response("/files/other-device.png"));
    await open();
    await choose();
    await click(".avatar-editor__save");
    expect(host.textContent).not.toContain(en.me.avatar.saved);
    expect(host.textContent).toContain(en.me.avatar.uncertain);
    expect(host.querySelector(".avatar-editor__save").disabled).toBe(true);
    await click(".avatar-editor__check");
    expect(upload).toHaveBeenCalledTimes(1);
    expect(host.textContent).toContain(en.me.avatar.checked);
    expect(host.querySelector(".avatar-editor__save").disabled).toBe(false);
    get.mockResolvedValue(response());
    await click(".avatar-editor__save");
    expect(upload.mock.calls[1][1]).toBe("/files/other-device.png");
    expect(host.textContent).toContain(en.me.avatar.saved);
  });
  it("keeps an unknown result and requires read-only reconciliation before an explicit retry", async () => {
    upload.mockRejectedValueOnce(new Error("transport failure"));
    await open();
    await choose();
    await click(".avatar-editor__save");
    expect(get).not.toHaveBeenCalled();
    expect(
      host.querySelector('img[alt="Selected avatar preview"]'),
    ).not.toBeNull();
    get.mockRejectedValueOnce(new Error("read failed"));
    await click(".avatar-editor__check");
    expect(host.querySelector(".avatar-editor__save").disabled).toBe(true);
    expect(host.textContent).toContain(en.me.avatar.checkFailed);
    get.mockResolvedValue(response("/files/current.png"));
    await click(".avatar-editor__check");
    expect(upload).toHaveBeenCalledTimes(1);
    expect(host.textContent).not.toContain(en.me.avatar.saved);
    get.mockResolvedValue(response());
    await click(".avatar-editor__save");
    expect(upload).toHaveBeenCalledTimes(2);
    expect(upload.mock.calls[1][1]).toBe("/files/current.png");
  });
  it("treats a malformed HTTP success envelope as an unknown mutation result", async () => {
    upload.mockRejectedValue({ response: { status: 200, data: {} } });
    await open();
    await choose();
    await click(".avatar-editor__save");
    expect(host.textContent).toContain(en.me.avatar.uncertain);
    expect(host.querySelector(".avatar-editor__save").disabled).toBe(true);
    expect(get).not.toHaveBeenCalled();
  });
  it("recovers a known successful POST through GET without automatically uploading again", async () => {
    get.mockRejectedValueOnce(new Error("GET interrupted"));
    await open();
    await choose();
    await click(".avatar-editor__save");
    expect(host.textContent).toContain(en.me.avatar.uncertain);
    await click(".avatar-editor__check");
    expect(upload).toHaveBeenCalledTimes(1);
    expect(host.textContent).toContain(en.me.avatar.saved);
  });
  it("does not confirm a newly selected image using an earlier successful POST", async () => {
    get.mockRejectedValueOnce(new Error("GET interrupted"));
    await open();
    await choose();
    await click(".avatar-editor__save");
    await choose(new File(["new"], "different.png", { type: "image/png" }));
    await click(".avatar-editor__check");
    expect(host.querySelector("[role=dialog]")).not.toBeNull();
    expect(host.textContent).not.toContain(en.me.avatar.saved);
    expect(host.querySelector("figcaption:last-child")).not.toBeNull();
    expect(upload).toHaveBeenCalledTimes(1);
  });
  it.each([409, 403])(
    "preserves the draft on HTTP %s without success",
    async (status) => {
      upload.mockRejectedValue({ response: { status } });
      await open();
      await choose();
      await click(".avatar-editor__save");
      expect(
        host.querySelector('img[alt="Selected avatar preview"]'),
      ).not.toBeNull();
      expect(host.textContent).toContain(
        status === 409 ? en.me.avatar.conflict : en.me.avatar.forbidden,
      );
      expect(host.textContent).not.toContain(en.me.avatar.saved);
      expect(host.querySelector(".avatar-editor__save").disabled).toBe(true);
    },
  );
  it.each(["id", "role", "accountRevision"])(
    "aborts and rejects late results after %s changes",
    async (field) => {
      const pending = deferred();
      upload.mockReturnValue(pending.promise);
      await open();
      await choose();
      await click(".avatar-editor__save");
      const signal = upload.mock.calls[0][3].signal;
      if (field === "accountRevision") auth.accountRevision++;
      else auth.profile[field] = field === "id" ? 2 : "TEACHER";
      await flush();
      expect(signal.aborted).toBe(true);
      expect(revoke).toHaveBeenCalledWith("blob:owned-1");
      pending.resolve(response());
      await flush();
      expect(get).not.toHaveBeenCalled();
      expect(auth.mergeProfile).not.toHaveBeenCalled();
      expect(host.querySelector("[role=dialog]")).toBeNull();
    },
  );
  it("aborts on route component disposal and cannot merge a late confirmation", async () => {
    const pending = deferred();
    get.mockReturnValue(pending.promise);
    await open();
    await choose();
    await click(".avatar-editor__save");
    const signal = get.mock.calls[0][1].signal;
    app.unmount();
    app = null;
    expect(signal.aborted).toBe(true);
    pending.resolve(response());
    await flush();
    expect(auth.mergeProfile).not.toHaveBeenCalled();
  });
  it("rejects a different account returned by the confirmation endpoint", async () => {
    get.mockResolvedValue(response("/files/new.png", 2));
    await open();
    await choose();
    await click(".avatar-editor__save");
    expect(auth.mergeProfile).not.toHaveBeenCalled();
    expect(host.textContent).toContain(en.me.avatar.uncertain);
  });
  it("does not overwrite a nickname edited while avatar confirmation is in flight", async () => {
    const pending = deferred();
    get.mockReturnValue(pending.promise);
    await open();
    await choose();
    await click(".avatar-editor__save");
    auth.profile.nickname = "Concurrent nickname";
    pending.resolve({
      data: {
        code: 0,
        data: {
          id: 1,
          role: "STUDENT",
          nickname: "Old nickname",
          avatar: "/files/new.png",
        },
      },
    });
    await flush();
    expect(auth.profile.nickname).toBe("Concurrent nickname");
    expect(auth.profile.avatar).toBe("/files/new.png");
  });
});
