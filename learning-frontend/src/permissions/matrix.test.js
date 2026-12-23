import { describe, expect, it } from "vitest";
import { accessMeta } from "./matrix";

describe("permission access presets", () => {
  it("builds teacher access with authentication", () => {
    expect(accessMeta("teacher")).toEqual({
      requiresAuth: true,
      requiresTeacher: true,
    });
  });

  it("builds role-pending onboarding access", () => {
    expect(accessMeta("rolePendingOnly")).toEqual({
      requiresAuth: true,
      rolePendingOnly: true,
    });
  });

  it("merges podcast access onto authenticated routes without duplication concerns", () => {
    expect(accessMeta("authenticated", "podcast")).toEqual({
      requiresAuth: true,
      requiresPodcastAccess: true,
    });
  });
});
