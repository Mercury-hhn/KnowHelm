import { describe, expect, it, vi } from "vitest";

const auth = vi.hoisted(() => ({
  logout: vi.fn(),
  refreshSession: vi.fn(),
  refreshToken: "",
}));
vi.mock("../store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("../utils/notify", () => ({ default: { error: vi.fn() } }));
import http from "./http";

describe("cancelled account requests", () => {
  it("does not log out after cancellation, including while token refresh is pending", async () => {
    const reject = http.interceptors.response.handlers[0].rejected;
    const controller = new globalThis.AbortController();
    const error = {
      config: { signal: controller.signal },
      response: { status: 401 },
    };
    controller.abort();
    await expect(reject(error)).rejects.toBe(error);
    expect(auth.logout).not.toHaveBeenCalled();
    expect(auth.refreshSession).not.toHaveBeenCalled();

    const refreshing = new globalThis.AbortController();
    let failRefresh;
    auth.refreshToken = "test-refresh-token";
    auth.refreshSession.mockReturnValueOnce(
      new Promise((_, rejectRefresh) => {
        failRefresh = rejectRefresh;
      }),
    );
    const result = reject({
      config: { signal: refreshing.signal },
      response: { status: 401 },
    });
    refreshing.abort();
    const failure = new Error("session changed during refresh");
    failRefresh(failure);
    await expect(result).rejects.toBe(failure);
    expect(auth.logout).not.toHaveBeenCalled();
  });
});
