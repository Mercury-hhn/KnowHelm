import { describe, expect, it } from "vitest";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { readSfcBundle } from "../../../test/readSfcBundle";

const source = readSfcBundle(
  resolve(dirname(fileURLToPath(import.meta.url)), "TeachClassesPage.vue"),
);

describe("TeachClassesPage layout contract", () => {
  it("keeps class actions and member controls at 44px", () => {
    expect(source).toMatch(/\.page-title\s*\{[\s\S]*?text-wrap:\s*balance;/);
    expect(source).toMatch(/\.more-btn\s*\{[\s\S]*?width:\s*44px;/);
    expect(source).toMatch(/\.more-btn\s*\{[\s\S]*?height:\s*44px;/);
    expect(source).toMatch(
      /\.member-link\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.member-link\s*\{[\s\S]*?min-width:\s*44px;/,
    );
  });
});
