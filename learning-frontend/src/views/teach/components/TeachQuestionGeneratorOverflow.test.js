import { describe, expect, it } from "vitest";
import { resolve } from "node:path";
import { readSfcBundle } from "../../../test/readSfcBundle";

const source = readSfcBundle(
  resolve(process.cwd(), "src/views/teach/components/TeachQuestionGenerator.vue"),
);

describe("TeachQuestionGenerator select overflow contract", () => {
  it("shrinks Element Plus select internals at large text sizes", () => {
    expect(source).toMatch(
      /\.section-select :deep\(\.ep-select__selection\)[\s\S]*?min-width:\s*0\s*!important;[\s\S]*?max-width:\s*100%;[\s\S]*?overflow:\s*hidden;/,
    );
    expect(source).toMatch(
      /\.section-select :deep\(\.ep-select__input-wrapper\)[\s\S]*?min-width:\s*0\s*!important;[\s\S]*?max-width:\s*100%;[\s\S]*?width:\s*100%;/,
    );
    expect(source).toMatch(
      /\.section-select :deep\(\.ep-select__selected-item\)[\s\S]*?flex:\s*1 1 0\s*!important;/,
    );
  });
});
