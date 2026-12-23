import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(process.cwd(), "src/views/teach/pages/TeachKnowledgeAssetsPage.vue"),
  "utf8",
);

describe("TeachKnowledgeAssetsPage layout contract", () => {
  it("lets the header stack before the filters force overflow", () => {
    expect(source).toMatch(
      /\.page-header\s*\{[\s\S]*?align-items:\s*flex-start;/,
    );
    expect(source).toMatch(/\.header-copy\s*\{[\s\S]*?min-width:\s*0;/);
    expect(source).toMatch(
      /\.header-actions\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?flex:\s*1 1 320px;[\s\S]*?justify-content:\s*flex-end;/,
    );
    expect(source).toMatch(
      /\.filter-select\s*\{[\s\S]*?width:\s*min\(220px,\s*100%\);[\s\S]*?min-width:\s*0;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*900px\)\s*\{[\s\S]*?\.header-actions\s*\{[\s\S]*?display:\s*grid;[\s\S]*?grid-auto-flow:\s*row !important;[\s\S]*?grid-auto-columns:\s*initial !important;[\s\S]*?grid-template-columns:\s*1fr;[\s\S]*?align-items:\s*stretch;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*900px\)\s*\{[\s\S]*?\.header-actions > \.filter-select\s*\{[\s\S]*?width:\s*100% !important;[\s\S]*?flex:\s*none;[\s\S]*?justify-self:\s*stretch;/,
    );
    expect(source).toMatch(
      /\.filter-select\s*\{[\s\S]*?max-width:\s*100%;/,
    );
    expect(source).toMatch(
      /\.filter-select,\s*\.filter-select :deep\(\.el-select__wrapper\),\s*\.filter-select :deep\(\.ep-select__wrapper\)\s*\{[\s\S]*?min-width:\s*0;/,
    );
    expect(source).toMatch(
      /\.filter-select :deep\(\.el-select__selection\),[\s\S]*?\.filter-select :deep\(\.ep-select__input-wrapper\)\s*\{[\s\S]*?min-width:\s*0 !important;[\s\S]*?max-width:\s*100%;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*640px\)\s*\{[\s\S]*?\.header-actions\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*640px\)\s*\{[\s\S]*?\.filter-select\s*\{[\s\S]*?width:\s*100%;[\s\S]*?justify-self:\s*stretch;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*640px\)\s*\{[\s\S]*?\.filter-select :deep\(\.el-select__wrapper\),\s*\.filter-select :deep\(\.ep-select__wrapper\)\s*\{[\s\S]*?width:\s*100%;/,
    );
  });
});
