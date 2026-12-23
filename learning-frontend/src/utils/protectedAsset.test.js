import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import http from "../api/http";
import {
  loadAuthenticatedBlob,
  loadProtectedAsset,
  openProtectedAsset,
  downloadAuthenticatedAsset,
} from "./protectedAsset";

vi.mock("../store/auth", () => ({
  useAuthStore: () => ({ token: "test-token" }),
}));
vi.mock("../utils/notify", () => ({ default: { error: vi.fn() } }));

describe("authenticated assets", () => {
  let requests;
  let originalAdapter;
  beforeEach(() => {
    requests = [];
    originalAdapter = http.defaults.adapter;
    http.defaults.adapter = async (config) => {
      requests.push(config);
      return { data: new Blob(["file"]), status: 200, headers: {}, config };
    };
    vi.stubGlobal(
      "URL",
      class extends URL {
        static createObjectURL = vi.fn(() => "blob:test");
        static revokeObjectURL = vi.fn();
      },
    );
  });
  afterEach(() => {
    http.defaults.adapter = originalAdapter;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });
  it("preserves file and API paths through the real HTTP interceptor with authorization", async () => {
    const controller = new globalThis.AbortController();
    await loadAuthenticatedBlob("/files/a.pdf");
    await loadAuthenticatedBlob("/api/assignments/7/submissions/export");
    const cover = await loadProtectedAsset("/files/cover.png", {
      signal: controller.signal,
      timeout: 15000,
    });
    expect(requests.map((config) => http.getUri(config))).toEqual([
      "/files/a.pdf",
      "/api/assignments/7/submissions/export",
      "/files/cover.png",
    ]);
    expect(
      requests.every(
        (config) => config.headers.Authorization === "Bearer test-token",
      ),
    ).toBe(true);
    expect(requests[2].signal).toBe(controller.signal);
    expect(requests[2].timeout).toBe(15000);
    cover.revoke();
  });
  it("rejects foreign authenticated requests and executable asset URLs", async () => {
    await expect(
      loadAuthenticatedBlob("https://foreign.example/files/a.pdf"),
    ).rejects.toThrow();
    await expect(loadProtectedAsset("javascript:alert(1)")).rejects.toThrow();
    expect(requests).toHaveLength(0);
  });
  it("reserves the popup synchronously and closes it on denied fetch without navigating", async () => {
    const popup = {
      opener: {},
      location: { replace: vi.fn() },
      close: vi.fn(),
    };
    const open = vi.spyOn(window, "open").mockReturnValue(popup);
    http.defaults.adapter = async () => {
      throw new Error("denied");
    };
    const pending = openProtectedAsset("/files/private.pdf");
    expect(open).toHaveBeenCalledWith("about:blank", "_blank");
    expect(popup.opener).toBeNull();
    await expect(pending).rejects.toThrow("denied");
    expect(popup.close).toHaveBeenCalledOnce();
    expect(popup.location.replace).not.toHaveBeenCalled();
  });
  it.each([404, 403, 500])(
    "rejects HTTP 200 JSON Blob business error %s without previewing or downloading",
    async (code) => {
      const payload = { code, msg: `resource error ${code}`, data: null };
      const blob = new Blob([JSON.stringify(payload)], {
        type: "application/json;charset=UTF-8",
      });
      Object.defineProperty(blob, "text", { value: undefined });
      http.defaults.adapter = async (config) => ({
        data: blob,
        status: 200,
        headers: { "content-type": blob.type },
        config,
      });
      const click = vi.spyOn(window.HTMLAnchorElement.prototype, "click");
      await expect(
        loadProtectedAsset("/files/missing.pdf"),
      ).rejects.toMatchObject({
        message: payload.msg,
        response: { status: code, data: payload },
      });
      await expect(
        downloadAuthenticatedAsset("/files/missing.pdf", "missing.pdf"),
      ).rejects.toMatchObject({ response: { status: code } });
      expect(URL.createObjectURL).not.toHaveBeenCalled();
      expect(click).not.toHaveBeenCalled();
    },
  );
  it.each([
    { code: 404, title: "legitimate download" },
    { code: 500, msg: "data", data: { rows: [1] } },
    { code: 403, msg: "data", data: null, description: "JSON file" },
    { code: 0, msg: "ok", data: null },
  ])("preserves arbitrary JSON bytes: %j", async (payload) => {
    const blob = new Blob([JSON.stringify(payload)], {
      type: "application/json",
    });
    http.defaults.adapter = async (config) => ({
      data: blob,
      status: 200,
      headers: {},
      config,
    });
    expect((await loadAuthenticatedBlob("/files/data.json")).data).toBe(blob);
    const asset = await loadProtectedAsset("/files/data.json");
    expect(URL.createObjectURL).toHaveBeenCalledWith(blob);
    asset.revoke();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:test");
  });
  it("uses Blob.text when available and preserves binary bytes", async () => {
    const blob = new Blob([new Uint8Array([0, 255, 10])], {
      type: "application/octet-stream",
    });
    const text = vi.fn();
    Object.defineProperty(blob, "text", { value: text });
    http.defaults.adapter = async (config) => ({
      data: blob,
      status: 200,
      headers: {},
      config,
    });
    expect((await loadAuthenticatedBlob("/files/file.bin")).data).toBe(blob);
    expect(text).not.toHaveBeenCalled();
    const errorBlob = new Blob([], { type: "application/problem+json" });
    Object.defineProperty(errorBlob, "text", {
      value: vi
        .fn()
        .mockResolvedValue(
          JSON.stringify({ code: 403, msg: "denied", data: null }),
        ),
    });
    http.defaults.adapter = async (config) => ({
      data: errorBlob,
      status: 200,
      headers: {},
      config,
    });
    await expect(
      loadAuthenticatedBlob("/files/file.bin"),
    ).rejects.toMatchObject({
      response: { status: 403 },
    });
    expect(errorBlob.text).toHaveBeenCalledOnce();
  });
  it("preserves malformed JSON and surfaces Blob read failures without object URLs", async () => {
    const blob = new Blob(["not JSON"], { type: "application/json" });
    http.defaults.adapter = async (config) => ({
      data: blob,
      status: 200,
      headers: {},
      config,
    });
    expect((await loadAuthenticatedBlob("/files/data.json")).data).toBe(blob);
    Object.defineProperty(blob, "text", {
      value: vi.fn().mockRejectedValue(new Error("read failed")),
    });
    await expect(loadProtectedAsset("/files/data.json")).rejects.toThrow(
      "read failed",
    );
    expect(URL.createObjectURL).not.toHaveBeenCalled();
  });
  it("does not allocate an object URL if cancelled during Blob parsing", async () => {
    const controller = new globalThis.AbortController();
    let finishRead;
    const blob = new Blob([], { type: "application/json" });
    const text = vi.fn(
      () =>
        new Promise((resolve) => {
          finishRead = resolve;
        }),
    );
    Object.defineProperty(blob, "text", { value: text });
    http.defaults.adapter = async (config) => ({
      data: blob,
      status: 200,
      headers: {},
      config,
    });
    const pending = loadProtectedAsset("/files/data.json", {
      signal: controller.signal,
    });
    await vi.waitFor(() => expect(text).toHaveBeenCalledOnce());
    controller.abort();
    finishRead('{"ordinary":"JSON"}');
    await expect(pending).rejects.toMatchObject({ code: "ERR_CANCELED" });
    expect(URL.createObjectURL).not.toHaveBeenCalled();
  });
  it("preserves request cancellation before fetching", async () => {
    const controller = new globalThis.AbortController();
    controller.abort();
    await expect(
      loadProtectedAsset("/files/private.pdf", { signal: controller.signal }),
    ).rejects.toMatchObject({ code: "ERR_CANCELED" });
    expect(requests).toHaveLength(0);
    expect(URL.createObjectURL).not.toHaveBeenCalled();
  });
  it("downloads the authenticated blob and releases it after the browser can consume it", async () => {
    vi.useFakeTimers();
    const click = vi
      .spyOn(window.HTMLAnchorElement.prototype, "click")
      .mockImplementation(function () {
        expect(this.download).toBe("grades.xlsx");
        expect(this.href).toBe("blob:test");
        expect(this.isConnected).toBe(true);
      });
    await downloadAuthenticatedAsset(
      "/api/assignments/7/submissions/export",
      "grades.xlsx",
    );
    expect(click).toHaveBeenCalledOnce();
    expect(URL.revokeObjectURL).not.toHaveBeenCalled();
    vi.runAllTimers();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:test");
  });
});
