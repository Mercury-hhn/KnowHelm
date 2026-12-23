import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, ref } from "vue";
import ProtectedAudio from "./ProtectedAudio.vue";
import { loadProtectedAsset } from "../utils/protectedAsset";

vi.mock("../utils/protectedAsset", () => ({ loadProtectedAsset: vi.fn() }));
const flush = async () => {
  await Promise.resolve();
  await nextTick();
};
let app;
let host;
afterEach(() => {
  app?.unmount();
  app = null;
  host?.remove();
  vi.resetAllMocks();
});

describe("audio request lifecycle", () => {
  it("reports authentication failures and retries only when explicitly requested", async () => {
    const failure = { response: { status: 403 } };
    const onLoadError = vi.fn();
    const revoke = vi.fn();
    loadProtectedAsset
      .mockRejectedValueOnce(failure)
      .mockResolvedValueOnce({ url: "blob:retry", revoke });
    host = document.createElement("div");
    app = createApp(ProtectedAudio, { src: "/files/owned.mp3", onLoadError });
    const vm = app.mount(host);
    await flush();
    expect(onLoadError).toHaveBeenCalledWith(failure);
    expect(host.querySelector("audio")).toBeNull();
    expect(loadProtectedAsset).toHaveBeenCalledTimes(1);
    vm.retry();
    await flush();
    expect(loadProtectedAsset).toHaveBeenCalledTimes(2);
    expect(host.querySelector("audio").getAttribute("src")).toBe("blob:retry");
    expect(host.querySelector("audio").hasAttribute("autoplay")).toBe(false);
  });

  it("discards late responses after source changes and revokes the current asset on unmount", async () => {
    let resolveA;
    const revokeA = vi.fn();
    const revokeB = vi.fn();
    loadProtectedAsset
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveA = resolve;
          }),
      )
      .mockResolvedValueOnce({ url: "blob:B", revoke: revokeB });
    const src = ref("/files/a.mp3");
    host = document.createElement("div");
    app = createApp({ render: () => h(ProtectedAudio, { src: src.value }) });
    app.mount(host);
    src.value = "/files/b.mp3";
    await nextTick();
    await flush();
    expect(host.querySelector("audio").getAttribute("src")).toBe("blob:B");
    resolveA({ url: "blob:A", revoke: revokeA });
    await flush();
    expect(host.querySelector("audio").getAttribute("src")).toBe("blob:B");
    expect(revokeA).toHaveBeenCalledOnce();
    app.unmount();
    app = null;
    expect(revokeB).toHaveBeenCalledOnce();
  });
  it("revokes a response that arrives after unmount", async () => {
    let resolve;
    const revoke = vi.fn();
    loadProtectedAsset.mockImplementation(
      () =>
        new Promise((done) => {
          resolve = done;
        }),
    );
    host = document.createElement("div");
    app = createApp(ProtectedAudio, { src: "/files/a.mp3" });
    app.mount(host);
    app.unmount();
    app = null;
    resolve({ url: "blob:A", revoke });
    await flush();
    expect(revoke).toHaveBeenCalledOnce();
    expect(host.querySelector("audio")).toBeNull();
  });
});
