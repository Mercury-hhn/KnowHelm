import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import en from "@/locales/en-US.json";
import AccountAvatar from "./AccountAvatar.vue";
let auth, app, host;
const load = vi.fn(),
  createUrl = vi.fn(),
  revoke = vi.fn();
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("@/utils/protectedAsset", () => ({
  loadAuthenticatedBlob: (...args) => load(...args),
}));
const flush = async () => {
  for (let i = 0; i < 8; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(AccountAvatar);
  app.use(
    createI18n({ legacy: false, locale: "en-US", messages: { "en-US": en } }),
  );
  app.mount(host);
  await flush();
};
beforeEach(() => {
  auth = reactive({
    token: "synthetic",
    profile: {
      id: 1,
      role: "STUDENT",
      nickname: "First",
      avatar: "/files/owned.png",
    },
    accountRevision: 0,
  });
  load
    .mockReset()
    .mockResolvedValue({ data: new Blob(["png"], { type: "image/png" }) });
  createUrl.mockReset().mockReturnValue("blob:private");
  revoke.mockReset();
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
describe("authenticated account avatar", () => {
  it("uses only the principal endpoint and releases the blob on replacement and disposal", async () => {
    await mount();
    expect(load).toHaveBeenCalledWith(
      "/api/auth/profile/avatar",
      expect.objectContaining({ signal: expect.any(window.AbortSignal) }),
    );
    expect(host.querySelector("img").getAttribute("src")).toBe("blob:private");
    auth.profile.avatar = "/files/replaced.png";
    await flush();
    expect(revoke).toHaveBeenCalledWith("blob:private");
    app.unmount();
    app = null;
    expect(revoke).toHaveBeenCalledTimes(2);
  });
  it.each([null, "https://third-party.invalid/avatar.png"])(
    "does not request a missing or external reference %s",
    async (avatar) => {
      auth.profile.avatar = avatar;
      await mount();
      expect(load).not.toHaveBeenCalled();
      expect(host.textContent).toBe("F");
    },
  );
  it("keeps initials on 404 without issuing a public image request", async () => {
    load.mockRejectedValue({ response: { status: 404 } });
    await mount();
    expect(host.querySelector("img")).toBeNull();
    expect(host.textContent).toBe("F");
  });
  it("aborts and drops late blob data after an identity change", async () => {
    let resolve;
    load.mockReturnValueOnce(new Promise((r) => (resolve = r)));
    await mount();
    const signal = load.mock.calls[0][1].signal;
    auth.profile = { id: 2, role: "STUDENT", nickname: "Second", avatar: null };
    await flush();
    expect(signal.aborted).toBe(true);
    resolve({ data: new Blob(["private"], { type: "image/png" }) });
    await flush();
    expect(createUrl).not.toHaveBeenCalled();
    expect(host.textContent).toBe("S");
  });
  it("rejects unexpected content types from the image endpoint", async () => {
    load.mockResolvedValue({ data: new Blob(["html"], { type: "text/html" }) });
    await mount();
    expect(host.querySelector("img")).toBeNull();
    expect(createUrl).not.toHaveBeenCalled();
  });
});
