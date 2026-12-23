import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(
    process.cwd(),
    "src",
    "views",
    "admin",
    "pages",
    "AdminClassesPage.vue",
  ),
  "utf8",
);

describe("AdminClassesPage layout contract", () => {
  it("keeps the filter row and row action targets readable at 200% text", () => {
    expect(source).toMatch(/\.page-actions\s*\{[\s\S]*?flex-wrap:\s*wrap;/);
    expect(source).toMatch(/\.search-box\s*\{[\s\S]*?min-width:\s*0;/);
    expect(source).toMatch(/\.refresh-btn\s*\{[\s\S]*?min-height:\s*44px;/);
    expect(source).toMatch(/\.row-action\s*\{[\s\S]*?min-height:\s*44px;/);
    expect(source).toMatch(/\.row-action\s*\{[\s\S]*?white-space:\s*normal;/);
  });
});
