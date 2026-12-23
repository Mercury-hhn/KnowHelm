import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const css = readFileSync(
  resolve(__dirname, "tokens.css"),
  "utf8",
).replace(/\/\*[\s\S]*?\*\//g, "");

// Rule blocks in this file are flat (no nesting), so a simple matcher is enough.
const blocks = [...css.matchAll(/([^{}]+)\{([^{}]*)\}/g)].map((match) => ({
  selector: match[1].trim(),
  body: match[2],
}));

const declaredProps = (body) =>
  new Set([...body.matchAll(/(--[\w-]+)\s*:/g)].map((match) => match[1]));

const lightBlock = blocks.find((block) =>
  block.selector.includes('[data-theme="light"]'),
);
const darkBlock = blocks.find((block) =>
  block.selector.includes('[data-theme="dark"]'),
);
const allProps = declaredProps(blocks.map((block) => block.body).join("\n"));

describe("unified editorial design tokens contract", () => {
  it("declares the exact same color tokens in the light and dark blocks", () => {
    expect(lightBlock).toBeDefined();
    expect(darkBlock).toBeDefined();

    const light = declaredProps(lightBlock.body);
    const dark = declaredProps(darkBlock.body);

    expect(light.size).toBeGreaterThan(0);
    expect([...light].filter((name) => !dark.has(name))).toEqual([]);
    expect([...dark].filter((name) => !light.has(name))).toEqual([]);
  });

  it("declares the dark block after the light block so it wins at equal specificity", () => {
    expect(blocks.indexOf(darkBlock)).toBeGreaterThan(
      blocks.indexOf(lightBlock),
    );
  });

  it("only declares tokens and leaves reset and body styles to global.css", () => {
    const selectors = blocks.flatMap((block) =>
      block.selector.split(",").map((s) => s.trim()),
    );

    expect(selectors).not.toContain("*");
    expect(selectors).not.toContain("body");
  });

  it("exposes unified editorial and Element Plus bridge tokens", () => {
    const required = [
      "--primary",
      "--primary-hover",
      "--primary-active",
      "--primary-light",
      "--color-seal",
      "--color-primary-soft",
      "--surface-base",
      "--surface-1",
      "--surface-2",
      "--surface-3",
      "--surface-elevated",
      "--border-focus",
      "--shadow-focus",
      "--focus-ring",
      "--radius-card",
      "--radius-modal",
      "--selected-bg",
      "--shadow-card",
      "--shadow-modal",
      "--shadow-dropdown",
      "--shadow-tooltip",
      "--transition-base",
      "--transition-fast",
      "--el-color-primary",
      "--el-bg-color",
    ];

    expect(required.filter((name) => !allProps.has(name))).toEqual([]);
  });
});
