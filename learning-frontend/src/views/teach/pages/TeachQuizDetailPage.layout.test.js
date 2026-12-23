import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(process.cwd(), "src/views/teach/pages/TeachQuizDetailPage.vue"),
  "utf8",
);

describe("TeachQuizDetailPage layout contract", () => {
  it("keeps the quiz results table inside a local horizontal scroll shell", () => {
    expect(source).toContain('<div v-else class="table-shell">');
    expect(source).toMatch(/\.table-shell\s*\{[\s\S]*?overflow-x:\s*auto;/);
    expect(source).toMatch(/\.results-table\s*\{[\s\S]*?min-width:\s*520px;/);
    expect(source).toMatch(
      /\.hero-panel,\s*[\s\S]*\.results-section,\s*[\s\S]*\.questions-section\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?max-width:\s*100%;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.hero-actions\s*\{[\s\S]*?flex-direction:\s*column;[\s\S]*?\.hero-actions \.ghost-btn,[\s\S]*?\.hero-actions \.primary-btn\s*\{[\s\S]*?width:\s*100%;/,
    );
  });
});
