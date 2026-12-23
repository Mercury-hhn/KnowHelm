import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const source = readFileSync(
  resolve(dirname(fileURLToPath(import.meta.url)), "AdminProfilePage.vue"),
  "utf8",
);

const harmonyFontLiteral = "HarmonyOS " + "Sans SC";
const largeRadiusLiteral = "border-radius: " + "20px;";
const decorativeGradientLiteral = "linear-" + "gradient(";

describe("AdminProfilePage visual density contract", () => {
  it("keeps profile workbench headings on the restrained product title scale", () => {
    expect(source).toMatch(
      /\.section-head h2,\s*\.lookup-head h2\s*\{[\s\S]*font-size:\s*1\.12rem;[\s\S]*font-weight:\s*600;[\s\S]*line-height:\s*1\.3;/,
    );
    expect(source).toMatch(
      /\.result-head h3\s*\{[\s\S]*font-size:\s*1rem;[\s\S]*font-weight:\s*600;[\s\S]*line-height:\s*1\.35;/,
    );
  });

  it("keeps labels sentence-case with MiSans inherited from the global stack", () => {
    expect(source).toContain(
      ".summary-label,\n.field-label,\n.section-kicker {\n  display: inline-flex;\n  font-family: var(--font-body);\n  font-size: 0.75rem;\n  font-weight: 600;\n  line-height: 1.4;\n  letter-spacing: 0;\n  text-transform: none;",
    );
    expect(source).not.toContain(`font-family: ${harmonyFontLiteral}`);
    expect(source).not.toMatch(/text-transform:\s*uppercase/);
    expect(source).not.toMatch(
      /letter-spacing:\s*0\.(?:0[4-9]|1|2|3|4|5|6|7|8|9)\w*em/,
    );
  });

  it("keeps admin profile surfaces within the design-system radius and elevation", () => {
    expect(source).toContain("border-radius: var(--radius-md);");
    expect(source).toContain("box-shadow: var(--shadow-xs);");
    expect(source).not.toContain(largeRadiusLiteral);
    expect(source).not.toContain(decorativeGradientLiteral);
  });

  it("keeps the refresh queue buttons readable at mobile and 200% text", () => {
    expect(source).toMatch(/\.queue-actions\s*\{[\s\S]*?flex-wrap:\s*wrap;/);
    expect(source).toMatch(
      /\.queue-actions :deep\(\.el-button\)\s*\{[\s\S]*?min-width:\s*min\(100%,\s*176px\);[\s\S]*?min-height:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(source).toMatch(
      /\.queue-actions :deep\(\.el-button > span\)\s*\{[\s\S]*?display:\s*inline-flex;[\s\S]*?gap:\s*6px;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toMatch(
      /\.queue-actions :deep\(\.el-button \+ \.el-button\)\s*\{[\s\S]*?margin-left:\s*0;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.queue-actions :deep\(\.el-button\)\s*\{[\s\S]*?width:\s*100%;[\s\S]*?flex:\s*1 1 100%;[\s\S]*?white-space:\s*normal;/,
    );
  });
});
