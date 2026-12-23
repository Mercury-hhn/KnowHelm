import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const source = readFileSync(
  resolve(process.cwd(), "src", "views", "admin", "pages", "AdminCmsPage.vue"),
  "utf8",
);

describe("AdminCmsPage layout contract", () => {
  it("keeps the refresh and publish notice buttons readable at 200% text", () => {
    expect(source).toMatch(
      /\.control-actions\s*\{[\s\S]*?flex-wrap:\s*wrap;/,
    );
    expect(source).toMatch(
      /\.control-actions > \.ghost-btn,[\s\S]*?\.control-actions > \.primary-btn\s*\{[\s\S]*?min-width:\s*144px;[\s\S]*?white-space:\s*nowrap;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.control-actions\s*\{[\s\S]*?width:\s*100%;[\s\S]*?\.control-actions > \.ghost-btn,[\s\S]*?\.control-actions > \.primary-btn\s*\{[\s\S]*?width:\s*100%;[\s\S]*?flex:\s*1 1 100%;[\s\S]*?white-space:\s*normal;/,
    );
  });
});
