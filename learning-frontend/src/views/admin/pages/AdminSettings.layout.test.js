import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const adminSettings = readFileSync(
  resolve(
    process.cwd(),
    "src",
    "views",
    "admin",
    "pages",
    "AdminSettings.vue",
  ),
  "utf8",
);

describe("AdminSettings layout contract", () => {
  it("keeps the settings form and textarea stretched to the card width", () => {
    expect(adminSettings).toContain(
      '<el-form class="settings-form" label-position="top">',
    );
    expect(adminSettings).toMatch(/\.settings-form\s*\{\s*width:\s*100%;\s*\}/);
    expect(adminSettings).toMatch(
      /\.setting-card :deep\(\.el-form-item__content\)\s*\{\s*width:\s*100%;\s*\}/,
    );
    expect(adminSettings).toMatch(
      /\.setting-card :deep\(\.el-textarea__inner\)\s*\{\s*width:\s*100%;[\s\S]*?min-height:\s*120px;/,
    );
  });
});
