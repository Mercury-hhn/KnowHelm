import { describe, expect, it } from "vitest";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { readSfcBundle } from "../../../test/readSfcBundle";

const source = readSfcBundle(
  resolve(dirname(fileURLToPath(import.meta.url)), "TeachResourcesPage.vue"),
);

describe("TeachResourcesPage layout contract", () => {
  it("keeps the resource header and actions responsive at 200% text", () => {
    expect(source).toMatch(/\.header-content\s*\{[\s\S]*?min-width:\s*0;/);
    expect(source).toMatch(/\.page-title\s*\{[\s\S]*?text-wrap:\s*balance;/);
    expect(source).toMatch(/\.course-select\s*\{[\s\S]*?min-width:\s*0;/);
    expect(source).toMatch(/\.upload-btn\s*\{[\s\S]*?min-height:\s*44px;/);
    expect(source).toMatch(/\.more-btn\s*\{[\s\S]*?width:\s*44px;/);
    expect(source).toMatch(
      /\.empty-upload-btn\s*\{[\s\S]*?min-height:\s*44px;/,
    );
    expect(source).toMatch(
      /\.header-actions :deep\(\.el-select__wrapper\)\s*\{[\s\S]*?min-height:\s*44px;/,
    );
  });

  it("does not report unconditional success when upload indexing fails", () => {
    expect(source).toContain("const notifyUploadOutcome = (uploadResponses)");
    expect(source).toContain("getUploadIndexingStatus");
    expect(source).toContain('status === "FAILED"');
    expect(source).toContain("notify.warning");
    expect(source).toContain(
      "teach.resourceManager.messages.uploadedIndexingFailed",
    );
    expect(source).toContain(
      "teach.resourceManager.messages.uploadedIndexingDisabled",
    );
    expect(source).toContain(
      "teach.resourceManager.messages.uploadedIndexingSkipped",
    );
    expect(source).not.toMatch(
      /await http\.post\("\/api\/resources\/upload", formData\);\s*}\s*notify\.success\(t\("teach\.resourceManager\.messages\.uploaded"\)\);/,
    );
  });
});
