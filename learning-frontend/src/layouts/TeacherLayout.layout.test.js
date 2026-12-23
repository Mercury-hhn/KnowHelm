import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { teacherSections } from "@/components/shell/shellNavigation";
const source = readFileSync(
  resolve(process.cwd(), "src/layouts/TeacherLayout.vue"),
  "utf8",
);
const styles = readFileSync(
  resolve(process.cwd(), "src/components/shell/shell.css"),
  "utf8",
);
const zh = JSON.parse(
  readFileSync(resolve(process.cwd(), "src/locales/zh-CN.json"), "utf8"),
);
const en = JSON.parse(
  readFileSync(resolve(process.cwd(), "src/locales/en-US.json"), "utf8"),
);
const lookup = (messages, key) =>
  key.split(".").reduce((value, part) => value?.[part], messages);
describe("TeacherLayout shared shell contract", () => {
  it("renders the nested route without a second header, sidebar or main", () => {
    expect(source).toContain("<router-view />");
    expect(source).not.toMatch(/<(header|aside|main)\b/);
  });
  it("preserves all localized workspace destinations", () => {
    const keys = [];
    const groups = teacherSections((key) => {
      keys.push(key);
      return key;
    });
    expect(groups.flatMap(({ items }) => items)).toHaveLength(12);
    for (const key of keys) {
      expect(lookup(zh, key)).toBeTypeOf("string");
      expect(lookup(en, key)).toBeTypeOf("string");
    }
  });
  it("keeps a scrollable desktop nav and allows text to wrap at zoom", () => {
    expect(styles).toMatch(
      /\.role-shell__sidebar nav\s*\{[\s\S]*?min-height:\s*0;[\s\S]*?overflow-y:\s*auto;/,
    );
    expect(styles).toMatch(
      /\.role-shell__header\s*\{[\s\S]*?flex-wrap:\s*wrap;/,
    );
    expect(styles).toMatch(
      /\.role-shell__title\s*\{[\s\S]*?font-size:\s*1\.125rem;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(styles).toContain("min-height: 44px;");
    expect(styles).toContain("@media (prefers-reduced-motion: reduce)");
    expect(styles).toContain("@media (forced-colors: active)");
  });
});
