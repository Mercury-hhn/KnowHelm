import { afterEach, describe, expect, it, vi } from "vitest";
import { effectScope, nextTick } from "vue";
import { useTheme } from "./useTheme";

let scope;
let secondScope;
let media;

afterEach(() => {
  scope?.stop();
  secondScope?.stop();
  localStorage.removeItem("app-theme");
  document.documentElement.removeAttribute("data-theme");
  document.documentElement.classList.remove("dark");
  vi.unstubAllGlobals();
});

const initialize = (systemDark) => {
  media = {
    matches: systemDark,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  };
  vi.stubGlobal("matchMedia", () => media);
  scope = effectScope();
  return scope.run(() => useTheme());
};

describe("theme initialization", () => {
  it.each([
    ["dark", false],
    ["light", true],
  ])("preserves saved %s over system preference", (saved, systemDark) => {
    localStorage.setItem("app-theme", saved);
    initialize(systemDark);
    expect(document.documentElement.dataset.theme).toBe(saved);
    expect(document.documentElement.classList.contains("dark")).toBe(
      saved === "dark",
    );
    expect(localStorage.getItem("app-theme")).toBe(saved);
  });

  it("initializes from the system and persists an explicit toggle", async () => {
    const theme = initialize(true);
    expect(theme.isDark.value).toBe(true);
    expect(localStorage.getItem("app-theme")).toBeNull();
    theme.toggleTheme();
    await nextTick();
    expect(document.documentElement.dataset.theme).toBe("light");
    expect(localStorage.getItem("app-theme")).toBe("light");
  });

  it("follows system changes until the user explicitly toggles", async () => {
    const theme = initialize(false);
    const listener = media.addEventListener.mock.calls[0][1];
    listener({ matches: true });
    await nextTick();
    expect(document.documentElement.dataset.theme).toBe("dark");
    expect(localStorage.getItem("app-theme")).toBeNull();
    theme.toggleTheme();
    await nextTick();
    listener({ matches: true });
    await nextTick();
    expect(document.documentElement.dataset.theme).toBe("light");
    expect(localStorage.getItem("app-theme")).toBe("light");
  });

  it("removes the system listener when its scope ends", () => {
    initialize(false);
    const listener = media.addEventListener.mock.calls[0][1];
    scope.stop();
    expect(media.removeEventListener).toHaveBeenCalledWith("change", listener);
  });

  it("shares state and one listener across root and role shells", async () => {
    const first = initialize(false);
    secondScope = effectScope();
    const second = secondScope.run(() => useTheme());
    expect(second.isDark).toBe(first.isDark);
    expect(media.addEventListener).toHaveBeenCalledTimes(1);
    second.toggleTheme();
    await nextTick();
    expect(first.isDark.value).toBe(true);
    expect(document.documentElement.dataset.theme).toBe("dark");
    scope.stop();
    expect(media.removeEventListener).not.toHaveBeenCalled();
    second.toggleTheme();
    await nextTick();
    expect(document.documentElement.dataset.theme).toBe("light");
    secondScope.stop();
    expect(media.removeEventListener).toHaveBeenCalledTimes(1);
  });

  it("adopts another tab's preference without stale writes", async () => {
    const theme = initialize(false);
    localStorage.setItem("app-theme", "dark");
    window.dispatchEvent(
      new window.StorageEvent("storage", {
        key: "app-theme",
        newValue: "dark",
      }),
    );
    await nextTick();
    expect(theme.isDark.value).toBe(true);
    expect(localStorage.getItem("app-theme")).toBe("dark");
    localStorage.removeItem("app-theme");
    window.dispatchEvent(
      new window.StorageEvent("storage", { key: "app-theme", newValue: null }),
    );
    await nextTick();
    expect(theme.isDark.value).toBe(false);
    expect(localStorage.getItem("app-theme")).toBeNull();
  });
});
