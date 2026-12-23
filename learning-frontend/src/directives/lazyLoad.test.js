import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const importDirective = async () => {
  vi.resetModules();
  return import("./lazyLoad.js");
};

const source = readFileSync(resolve(__dirname, "lazyLoad.js"), "utf8");

class MockIntersectionObserver {
  static instances = [];

  constructor(callback, options) {
    this.callback = callback;
    this.options = options;
    this.observed = new Set();
    this.unobserved = new Set();
    MockIntersectionObserver.instances.push(this);
  }

  observe(el) {
    this.observed.add(el);
  }

  unobserve(el) {
    this.unobserved.add(el);
    this.observed.delete(el);
  }

  trigger(entries) {
    this.callback(entries, this);
  }
}

class MockImage {
  static instances = [];

  constructor() {
    MockImage.instances.push(this);
  }

  set src(value) {
    this._src = value;
  }

  get src() {
    return this._src;
  }

  completeLoad() {
    this.onload?.();
  }

  failLoad() {
    this.onerror?.();
  }
}

describe("lazyLoad directive", () => {
  beforeEach(() => {
    MockIntersectionObserver.instances = [];
    MockImage.instances = [];
    vi.stubGlobal("IntersectionObserver", MockIntersectionObserver);
    vi.stubGlobal("Image", MockImage);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it("keeps image and background targets independent when they share one observer", async () => {
    const { lazyLoad } = await importDirective();
    const img = document.createElement("img");
    const panel = document.createElement("div");

    lazyLoad.mounted(img, { value: "/covers/course.png" });
    lazyLoad.mounted(panel, { value: "/covers/panel.png", arg: "bg" });

    const observer = MockIntersectionObserver.instances[0];
    observer.trigger([
      { isIntersecting: true, target: img },
      { isIntersecting: true, target: panel },
    ]);

    MockImage.instances.forEach((image) => image.completeLoad());

    expect(img.src).toContain("/covers/course.png");
    expect(panel.style.backgroundImage).toContain("/covers/panel.png");
    expect(panel.src).toBeUndefined();
    expect(observer.unobserved.has(img)).toBe(true);
    expect(observer.unobserved.has(panel)).toBe(true);
  });

  it("uses the direct-load fallback and preserves failure evidence without IntersectionObserver", async () => {
    vi.stubGlobal("IntersectionObserver", undefined);
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    const { lazyLoad } = await importDirective();
    const img = document.createElement("img");

    lazyLoad.mounted(img, { value: "/missing/course.png" });
    MockImage.instances[0].failLoad();

    expect(img.classList.contains("v-lazy-loading")).toBe(false);
    expect(img.classList.contains("v-lazy-error")).toBe(true);
    expect(warn).toHaveBeenCalledWith(
      "[v-lazy] Failed to load image:",
      "/missing/course.png",
    );
  });

  it("keeps lazy load styles tokenized and reduced-motion safe", () => {
    expect(source).toContain(
      "transition: opacity var(--motion-duration-standard) var(--ease-out-quart);",
    );
    expect(source).toContain(
      "animation: fadeIn var(--motion-duration-standard) var(--ease-out-quart);",
    );
    expect(source).toContain("@media (prefers-reduced-motion: reduce)");
    expect(source).toContain(
      "transition-duration: var(--motion-duration-quick);",
    );
    expect(source).toContain("animation: none;");
  });
});
