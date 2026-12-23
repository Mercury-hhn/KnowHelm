import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const readView = (fileName) =>
  readFileSync(resolve(process.cwd(), `src/views/${fileName}`), "utf8");

describe("public auth responsive contracts", () => {
  it("keeps auth methods wrapping and the actual form visible on narrow screens", () => {
    const source = readView("Login.vue");
    expect(source).toMatch(
      /\.login-switcher\s*\{[\s\S]*?display:\s*flex;[\s\S]*?flex-wrap:\s*wrap;/,
    );
    expect(source).toMatch(
      /\.switcher-item\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toMatch(
      /\.switcher-label\s*\{[\s\S]*?white-space:\s*normal;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*767px\)\s*\{[\s\S]*?\.intro-panel\s*\{[\s\S]*?display:\s*none;/,
    );
    expect(source).toContain('for="login-account"');
    expect(source).not.toContain('<label class="sr-only"');
  });

  it("keeps forgot-password controls stacked and wrapping at mobile and 200 percent text", () => {
    const source = readView("ForgotPassword.vue");

    expect(source).toMatch(
      /@media\s*\(max-width:\s*640px\)\s*\{[\s\S]*?\.input-field--code\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*640px\)\s*\{[\s\S]*?\.forgot-header\s*\{[\s\S]*?text-align:\s*left;/,
    );
    expect(source).toMatch(
      /\.channel-btn\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toContain(":aria-pressed=\"channel === 'email'\"");
    expect(source).toContain(":aria-pressed=\"channel === 'sms'\"");
    expect(source).toMatch(
      /\.step\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
  });

  it("keeps onboarding role choices and CTA readable on very narrow screens", () => {
    const source = readView("Onboarding.vue");

    expect(source).toMatch(
      /@media\s*\(max-width:\s*520px\)\s*\{[\s\S]*?\.role-card\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(source).toMatch(
      /\.role-card\s*\{[\s\S]*?text-align:\s*left;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toMatch(
      /\.selection-submit\s*\{[\s\S]*?min-height:\s*56px;[\s\S]*?height:\s*auto;[\s\S]*?padding:\s*12px 18px;[\s\S]*?line-height:\s*1\.35;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*520px\)\s*\{[\s\S]*?\.role-card__meta\s*\{[\s\S]*?height:\s*auto;/,
    );
    expect(source).toContain(':aria-pressed="selectedRole === role.value"');
  });
});
