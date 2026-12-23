import { beforeEach, describe, expect, it, vi } from "vitest";
const client = vi.hoisted(() => ({ post: vi.fn() }));
vi.mock("axios", () => ({ default: { create: () => client } }));
vi.mock("../utils/csrf", () => ({ getCsrfToken: () => "csrf-test" }));
vi.mock("../i18n", () => ({ translate: (key) => key }));
import { refreshToken, requestAuth, uploadProfileAvatar } from "./authApi";
beforeEach(() => vi.clearAllMocks());
describe("public auth request boundary", () => {
  it("uploads only the selected file and expected reference using the captured account token", async () => {
    client.post.mockResolvedValue({
      data: { code: 0, data: { id: 1, avatar: "/files/avatar.png" } },
    });
    const file = new File(["png"], "avatar.png", { type: "image/png" });
    const signal = new window.AbortController().signal;
    await uploadProfileAvatar(file, null, "captured-token", { signal });
    const [url, form, config] = client.post.mock.calls[0];
    expect(url).toBe("/auth/profile/avatar");
    expect([...form.keys()]).toEqual(["file", "expectedAvatar"]);
    expect(form.get("file")).toBe(file);
    expect(form.get("expectedAvatar")).toBe("");
    expect(config).toEqual({
      signal,
      headers: {
        "X-CSRF-TOKEN": "csrf-test",
        Authorization: "Bearer captured-token",
      },
    });
    expect(config.headers["Content-Type"]).toBeUndefined();
  });
  it("preserves payload and abort signal while adding the existing CSRF header", async () => {
    const signal = new window.AbortController().signal;
    const payload = { account: "alice", password: "secret" };
    client.post.mockResolvedValue({
      data: { code: 0, data: { role: "PENDING" } },
    });
    await requestAuth("/api/auth/password/login", payload, { signal });
    expect(client.post).toHaveBeenCalledWith("/auth/password/login", payload, {
      signal,
      headers: { "X-CSRF-TOKEN": "csrf-test" },
    });
  });
  it("rejects a business error with server semantics for the form", async () => {
    const response = { data: { code: 429, msg: "Try later" } };
    client.post.mockResolvedValue(response);
    await expect(requestAuth("/auth/otp/send", {})).rejects.toMatchObject({
      message: "Try later",
      response,
    });
  });
  it("leaves a credential HTTP 401 to the form instead of refreshing or redirecting", async () => {
    const error = { response: { status: 401, data: { msg: "Wrong code" } } };
    client.post.mockRejectedValue(error);
    await expect(requestAuth("/auth/password/reset", {})).rejects.toBe(error);
    expect(client.post).toHaveBeenCalledTimes(1);
  });
  it("rejects refreshToken when backend responds with HTTP 200 and business code 401", async () => {
    client.post.mockResolvedValue({
      status: 200,
      data: { code: 401, msg: "Refresh token expired", data: null },
    });
    await expect(refreshToken("expired-rt")).rejects.toMatchObject({
      message: "Refresh token expired",
      response: { status: 401 },
    });
  });
});
