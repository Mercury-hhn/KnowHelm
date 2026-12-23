import { describe, expect, it } from "vitest";
import { resolve } from "node:path";
import { readSfcBundle } from "../test/readSfcBundle";
const read = (path) => readSfcBundle(resolve(process.cwd(), "src", path));
describe("frontend accessibility contracts", () => {
  it("provides a single protected shell and lets auth and immersive routes own their chrome", () => {
    const source = read("components/AppLayout.vue");
    expect(source).toContain("auth.isAuthenticated");
    expect(source).toContain("!auth.rolePending");
    expect(source).toContain("meta.immersive || meta.rolePendingOnly");
    expect(source).toContain("<RoleShell");
  });
  it("uses an actual Element Plus drawer and native router links with focus and scroll lifecycle", () => {
    const shell = read("components/shell/RoleShell.vue");
    const nav = read("components/shell/ShellNavigation.vue");
    expect(shell).toContain("<el-drawer");
    expect(shell).toContain(':close-on-press-escape="true"');
    expect(shell).toContain('@opened="afterDrawerChange(true)"');
    expect(shell).toContain('document.body.style.overflow = "hidden"');
    expect(shell).toContain("releaseScroll()");
    expect(nav).toContain("<RouterLink");
    expect(nav).toContain(":aria-current=");
  });
  it("retains corrected 44px touch targets across shell and existing controls", () => {
    const styles = read("components/shell/shell.css");
    expect(styles).toContain("min-height: 44px;");
    expect(styles).toContain("min-width: 44px;");
    expect(read("components/VoiceInput.vue")).toMatch(
      /\.voice-btn\s*\{[\s\S]*width:\s*44px;[\s\S]*height:\s*44px;/,
    );
    expect(read("views/Assistant.vue")).toMatch(
      /\.prompt-btn\s*\{[\s\S]*min-height:\s*44px;/,
    );
    expect(read("views/Login.vue")).toMatch(
      /\.forgot-link\s*\{[\s\S]*min-height:\s*44px;/,
    );
  });
});
