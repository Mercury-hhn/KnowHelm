import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { readSfcBundle } from "../test/readSfcBundle";

const source = readFileSync(
  resolve(dirname(fileURLToPath(import.meta.url)), "useAssistantMotion.js"),
  "utf8",
);
const assistantViewSource = readSfcBundle(
  resolve(dirname(fileURLToPath(import.meta.url)), "../views/Assistant.vue"),
);

describe("assistant motion contract", () => {
  it("uses anime.js for a bounded, origin-aware message transition", () => {
    expect(source).toContain('from "animejs"');
    expect(source).toContain("duration: 220");
    expect(source).toContain("roleOffsets");
    expect(source).toContain(
      "translateX: [roleOffsets[role] ?? roleOffsets.assistant, 0]",
    );
    expect(source).toContain("translateY: [4, 0]");
    expect(source).not.toMatch(/loop\s*:/);
    expect(source).not.toContain("requestAnimationFrame");
    expect(source).not.toContain("three");
  });

  it("honors reduced motion and cancels instances on teardown", () => {
    expect(source).toContain("prefers-reduced-motion: reduce");
    expect(source).toContain("onBeforeUnmount");
    expect(source).toContain("cancel(targetAnimations.get(target))");
    expect(source).toContain("activeAnimations.forEach(cancel)");
    expect(source).toContain("animation.cancel()");
  });

  it("uses anime.js only for bounded save state feedback", () => {
    expect(source).toContain("const saveFeedback = (target) =>");
    expect(source).toContain("scale: [1, 0.96, 1]");
    expect(source).toContain("duration: 180");
    expect(source).toContain("saveFeedback,");
  });

  it("keeps assistant interaction transitions specific and reduced-motion safe", () => {
    expect(assistantViewSource).toContain('name="dropdown-fade"');
    expect(assistantViewSource).toContain(".dropdown-fade-enter-active");
    expect(assistantViewSource).toContain("opacity 180ms");
    expect(assistantViewSource).toContain("transform 180ms");
    expect(assistantViewSource).toContain("transform-origin: top right");
    expect(assistantViewSource).toContain("'has-draft': inputText.trim()");
    expect(assistantViewSource).toContain("'is-sending': isTyping");
    expect(assistantViewSource).toContain("scale(0.97)");
    expect(assistantViewSource).toMatch(
      /transition-property:\s*background,\s*border-color,\s*box-shadow,\s*color,\s*opacity !important/,
    );
    expect(assistantViewSource).toContain(
      "transition-duration: var(--motion-duration-quick) !important;",
    );
    expect(assistantViewSource).not.toMatch(/transition\s*:\s*all/);
  });
});
