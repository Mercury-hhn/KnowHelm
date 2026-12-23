import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(
    process.cwd(),
    "src",
    "views",
    "teach",
    "pages",
    "TeachCourseAiProfilePage.vue",
  ),
  "utf8",
);

describe("TeachCourseAiProfilePage visual contract", () => {
  it("keeps long AI guidance fields readable without fixed-row clipping", () => {
    expect(source).toContain(':autosize="{ minRows: 4, maxRows: 10 }"');
    expect(source).toContain(':autosize="{ minRows: 4, maxRows: 8 }"');
    expect(source).not.toMatch(
      /v-model="aiForm\.(knowledgeOutline|responseGuidelines|sampleQuestions)"[\s\S]{0,120}:rows=/,
    );
    expect(source).toMatch(
      /\.ai-form-grid :deep\(\.el-textarea__inner\),[\s\S]*?\.ai-form-grid :deep\(\.ep-textarea__inner\)\s*\{[\s\S]*?width:\s*100%;[\s\S]*?box-sizing:\s*border-box;[\s\S]*?overflow-wrap: anywhere;[\s\S]*?word-break: break-word;/,
    );
    expect(source).toMatch(
      /\.ai-form-grid :deep\(\.el-textarea\),[\s\S]*?\.ai-form-grid :deep\(\.ep-textarea\)\s*\{[\s\S]*?width:\s*100%;/,
    );
    expect(source).toMatch(
      /\.ai-form-grid :deep\(\.el-input\),[\s\S]*?\.ai-form-grid :deep\(\.ep-textarea\)\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?max-width:\s*100%;/,
    );
  });

  it("keeps the AI guidance text areas full-width on desktop and single-column below tablet", () => {
    expect(source).toMatch(
      /\.workspace-grid\s*\{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1fr\)\s*minmax\(240px,\s*clamp\(260px,\s*24vw,\s*320px\)\);/,
    );
    expect(source).toMatch(
      /\.workspace-grid,[\s\S]*?\.ai-form-stack,[\s\S]*?\.ai-form-group\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?max-width:\s*100%;/,
    );
    expect(source).toMatch(
      /\.ai-form-grid--guidance\s*\{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1fr\);/,
    );
    expect(source).toMatch(
      /\.ai-form-grid--guidance\s*:deep\(\.el-form-item\),[\s\S]*?\.ai-form-grid--guidance\s*:deep\(\.ep-form-item\)\s*\{[\s\S]*?grid-column:\s*1\s*\/\s*-1;/,
    );
    expect(source).toMatch(
      /\.ai-form-grid :deep\(\.el-form-item__content\),[\s\S]*?\.ai-form-grid :deep\(\.ep-form-item__content\)\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?width:\s*100%;/,
    );
    expect(source).toMatch(
      /\.ai-form-grid :deep\(\.el-form-item__label\),[\s\S]*?\.ai-form-grid :deep\(\.ep-form-item__label\)\s*\{[\s\S]*?overflow-wrap:\s*anywhere;[\s\S]*?text-wrap:\s*balance;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.workspace-grid\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*900px\)[\s\S]*?\.ai-form-grid :deep\(\.span-2\)\s*\{[\s\S]*?grid-column:\s*1\s*\/\s*-1;/,
    );
    expect(source).toMatch(
      /@media \(max-width:\s*700px\)[\s\S]*?\.side-card__actions--split\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
  });
});
