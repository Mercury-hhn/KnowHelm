import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(
    process.cwd(),
    "src/views/teach/pages/TeachQuestionGeneratorPage.vue",
  ),
  "utf8",
);

describe("TeachQuestionGenerator layout contract", () => {
  it("keeps the mobile page shell from squeezing the generate controls vertical", () => {
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.panel-header\),[\s\S]*?\.teach-question-generator-page\s*:deep\(\.results-header\)\s*\{[\s\S]*?flex-direction:\s*column;[\s\S]*?align-items:\s*flex-start;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.panel-header h3\),[\s\S]*?\.teach-question-generator-page\s*:deep\(\.results-header h3\)\s*\{[\s\S]*?text-wrap:\s*balance;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.scope-card strong\)\s*\{[\s\S]*?overflow-wrap:\s*anywhere;[\s\S]*?word-break:\s*keep-all;[\s\S]*?text-wrap:\s*pretty;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.choice-group\),[\s\S]*?\.teach-question-generator-page\s*:deep\(\.segmented-control\)\s*\{[\s\S]*?display:\s*grid;[\s\S]*?grid-template-columns:\s*repeat\(2,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.choice-group :is\(\.el-checkbox-button__inner, \.ep-checkbox-button__inner\)\),[\s\S]*?\.teach-question-generator-page\s*:deep\(\.segmented-control :is\(\.el-radio-button__inner, \.ep-radio-button__inner\)\)\s*\{[\s\S]*?white-space:\s*normal;[\s\S]*?line-height:\s*1\.2;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.form-footer\)\s*\{[\s\S]*?flex-direction:\s*column;[\s\S]*?align-items:\s*stretch;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.teach-question-generator-page\s*:deep\(\.section-select\),[\s\S]*?\.teach-question-generator-page\s*:deep\(\.primary-action\)\s*\{[\s\S]*?width:\s*100%;[\s\S]*?max-width:\s*100%;[\s\S]*?min-width:\s*0;/,
    );
  });
});
