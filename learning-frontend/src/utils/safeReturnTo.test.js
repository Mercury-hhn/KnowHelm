import { describe, it, expect } from "vitest";
import { resolveSafeReturnTo } from "./safeReturnTo";
describe("safe auth return target", () => {
  it.each([
    "https://host/path",
    "//host",
    "/\\host",
    "/%2fhost",
    "/%252fhost",
    "/login?returnTo=/courses",
    "/LOGIN/",
    "/forgot-password",
    "/onboarding",
    "/x/../login",
    "/%6cogin",
    "/bad%",
    " /courses",
    "/\n/courses",
  ])("rejects %s", (value) => expect(resolveSafeReturnTo(value)).toBe(""));
  it.each(["/courses", "/course/12?tab=resources#item", "/teach/overview"])(
    "preserves %s for normal permission checks",
    (value) => expect(resolveSafeReturnTo(value)).toBe(value),
  );
});
