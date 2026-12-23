import { describe, expect, it } from "vitest";
import { join } from "node:path";
import { readSfcBundle } from "../test/readSfcBundle";

const sourceRoot = join(process.cwd(), "src");
const readSource = (relativePath) =>
  readSfcBundle(join(sourceRoot, relativePath));

const readMediaBlock = (source, mediaQuery) => {
  const start = source.indexOf(`@media ${mediaQuery}`);
  expect(start).toBeGreaterThanOrEqual(0);

  const openingBrace = source.indexOf("{", start);
  let depth = 0;

  for (let index = openingBrace; index < source.length; index += 1) {
    const char = source[index];

    if (char === "{") {
      depth += 1;
    }

    if (char === "}") {
      depth -= 1;
    }

    if (depth === 0) {
      return source.slice(openingBrace + 1, index);
    }
  }

  throw new Error(`Unclosed media query: ${mediaQuery}`);
};

describe("motion and touch target contracts", () => {
  it("keeps voice recording and busy states static under reduced motion", () => {
    const voiceInput = readSource("components/VoiceInput.vue");

    expect(voiceInput).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*?\.voice-btn \{[\s\S]*?transition-property: background, border-color, color, box-shadow, opacity;[\s\S]*?\.voice-btn\.recording \{[\s\S]*?animation: none;[\s\S]*?box-shadow: 0 0 0 3px rgba\(239, 68, 68, 0\.22\);[\s\S]*?\.spin \{[\s\S]*?animation: none;/,
    );
    expect(voiceInput).not.toContain("transition: all");
    expect(voiceInput).toContain(
      "transition-duration: var(--motion-duration-quick);",
    );
  });

  it("keeps admin pagination and Element Plus switch wrappers at least 44px", () => {
    const adminShell = readSource("components/admin/AdminPageShell.vue");
    const elementOverrides = readSource("styles/element-overrides.css");

    expect(adminShell).toMatch(
      /:deep\(\.admin-table-shell \.el-pagination button\),[\s\S]*?width: 44px !important;[\s\S]*?min-width: 44px !important;[\s\S]*?height: 44px !important;[\s\S]*?min-height: 44px !important;/,
    );
    expect(adminShell).toContain(
      "transition-duration: var(--motion-duration-quick) !important;",
    );
    expect(elementOverrides).toMatch(
      /:where\(\.el-switch, \.ep-switch\) \{[\s\S]*?min-width: 44px !important;[\s\S]*?min-height: 44px !important;[\s\S]*?line-height: 44px !important;/,
    );
    expect(elementOverrides).toMatch(
      /\.el-switch__core\s*\{[^}]*height: 24px !important;/,
    );
    expect(elementOverrides).toMatch(
      /:where\(\.el-pagination, \.ep-pagination\)[\s\S]*:where\(\.el-icon, \.ep-icon\) \{[\s\S]*width: 16px !important;[\s\S]*height: 16px !important;/,
    );
    expect(elementOverrides).toMatch(
      /:where\(\.el-pagination, \.ep-pagination\)[\s\S]*:where\(\.el-icon svg, \.ep-icon svg\) \{[\s\S]*width: 16px !important;[\s\S]*height: 16px !important;/,
    );
    expect(elementOverrides).not.toContain("transition: all");
    expect(elementOverrides).not.toContain("0.01ms");
  });

  it("keeps global contrast and transparency preferences scoped to semantic surfaces", () => {
    const globalCss = readSource("styles/global.css");
    const contrastBlock = readMediaBlock(globalCss, "(prefers-contrast: more)");
    const transparencyBlock = readMediaBlock(
      globalCss,
      "(prefers-reduced-transparency: reduce)",
    );

    expect(contrastBlock).toContain(".glass-card");
    expect(contrastBlock).toContain(".system-card");
    expect(contrastBlock).toContain(".teach-widget");
    expect(contrastBlock).toContain(".el-input__wrapper");
    expect(contrastBlock).toContain(".el-select__placeholder");
    expect(contrastBlock).toContain("outline: 2px solid var(--color-accent)");
    expect(contrastBlock).toContain("color-mix(");
    expect(contrastBlock).not.toMatch(/^\s*\*/m);
    expect(contrastBlock).not.toContain('[data-theme="dark"]');
    expect(contrastBlock).not.toContain("forced-colors");

    expect(transparencyBlock).toContain("body::before");
    expect(transparencyBlock).toContain(".ep-message::after");
    expect(transparencyBlock).toContain("backdrop-filter: none");
    expect(transparencyBlock).toContain("background: var(--color-surface)");
    expect(transparencyBlock).toContain(".el-picker__popper");
    expect(transparencyBlock).toContain(".el-textarea__inner");
    expect(transparencyBlock).toContain(".chart-tooltip");
    expect(transparencyBlock).not.toMatch(/^\s*\*/m);
    expect(transparencyBlock).not.toContain('[data-theme="dark"]');
    expect(transparencyBlock).not.toContain("forced-colors");

    const courseHeroCss = readSource("styles/coursedetail-hero.css");
    const questionGenerator = readSource(
      "views/teach/components/TeachQuestionGenerator.vue",
    );
    const activityLog = readSource(
      "views/teach/pages/TeachActivityLogPage.vue",
    );
    const studyDetail = [
      readSource("views/ResourceStudyDetail.vue"),
      readSource("views/resourceStudy/ResourceStudyDetail.scoped.css"),
    ].join("\n");

    expect(courseHeroCss).toMatch(/background:\s*var\(--surface-1\);/);
    expect(courseHeroCss).not.toContain("backdrop-filter:");
    expect(questionGenerator).toMatch(
      /@media \(prefers-reduced-transparency: reduce\) \{[\s\S]*?\.metric-card,[\s\S]*?\.mode-panel,[\s\S]*?\.config-panel,[\s\S]*?\.evidence-panel,[\s\S]*?\.review-panel \{[\s\S]*?backdrop-filter: none;[\s\S]*?background: var\(--studio-panel\);/,
    );
    expect(activityLog).toMatch(
      /@media \(prefers-reduced-transparency: reduce\) \{[\s\S]*?\.header-highlight \{[\s\S]*?backdrop-filter: none;[\s\S]*?background: #174a68;/,
    );
    // Current study panels are opaque V2 surfaces, so transparency preference
    // needs no special override. Keep that guarantee rather than an old tint.
    expect(studyDetail).toMatch(
      /\.panel\s*\{[^}]*background: var\(--surface-1\);/,
    );
    expect(studyDetail).not.toContain("backdrop-filter:");
    const tokens = readSource("styles/tokens.css");
    expect(tokens).toContain("--surface-1: #ffffff;");
    expect(tokens).toContain("--surface-1: #11161d;");
  });

  it("keeps chart tooltips solid when reduced transparency is requested", () => {
    const dashboard = readSource(
      "views/teach/pages/TeachAnalyticsDashboard.vue",
    );
    const radar = readSource("components/KnowledgeRadar.vue");

    expect(dashboard).toContain(
      'const reducedTransparencyQuery = "(prefers-reduced-transparency: reduce)"',
    );
    expect(dashboard).toContain("const chartTooltipSurface = () =>");
    expect(dashboard).toMatch(/backdrop-filter:\s*none/);
    // Rich-text tooltips paint on an opaque theme surface in both modes.
    expect(dashboard).toContain('renderMode: "richText"');
    expect(dashboard).toContain(
      'styles.getPropertyValue("--surface-elevated").trim() || "#ffffff"',
    );
    const palette = readSource("styles/tokens.css");
    expect(palette).toContain("--surface-elevated: #ffffff;");
    expect(palette).toContain("--surface-elevated: #1a222d;");
    expect(dashboard).toContain("let transparencyMediaQuery = null");
    expect(dashboard).toContain("const getTransparencyMediaQuery = () =>");
    expect(dashboard).toContain("handleTransparencyPreferenceChange");
    expect(dashboard).toMatch(
      /const handleResize = \(\) => \{[\s\S]*?trendChart\?\.resize\(\);[\s\S]*?difficultyChart\?\.resize\(\);[\s\S]*?heatmapChart\?\.resize\(\);[\s\S]*?heatmapExChart\?\.resize\(\);[\s\S]*?timelineChart\?\.resize\(\);[\s\S]*?funnelChart\?\.resize\(\);[\s\S]*?\};/,
    );
    expect(dashboard).toMatch(
      /onUnmounted\(\(\) => \{[\s\S]*?transparencyMediaQuery\?\.removeEventListener\?\.[\s\S]*?transparencyMediaQuery = null;[\s\S]*?trendChart\?\.dispose\(\);[\s\S]*?difficultyChart\?\.dispose\(\);[\s\S]*?heatmapChart\?\.dispose\(\);[\s\S]*?heatmapExChart\?\.dispose\(\);[\s\S]*?timelineChart\?\.dispose\(\);[\s\S]*?funnelChart\?\.dispose\(\);[\s\S]*?trendChart = null;[\s\S]*?funnelChart = null;/,
    );

    expect(radar).toContain(
      'const reducedTransparencyQuery = "(prefers-reduced-transparency: reduce)"',
    );
    expect(radar).toContain("const tooltipSurface = () =>");
    expect(radar).toContain("let transparencyMediaQuery = null");
    expect(radar).toContain("const getTransparencyMediaQuery = () =>");
    expect(radar).not.toContain("extraCssText");
    expect(radar).not.toContain("textStyle");
    expect(radar).toContain('backgroundColor: "#ffffff"');
    expect(radar).toContain('backgroundColor: "rgba(255,255,255,0.96)"');
    expect(radar).toContain('titleColor: "#1e293b"');
    expect(radar).toContain("borderWidth: 1");
    expect(radar).toContain("handleTransparencyPreferenceChange");
    expect(radar).toMatch(
      /onBeforeUnmount\(\(\) => \{[\s\S]*?transparencyMediaQuery\?\.removeEventListener\?\.[\s\S]*?transparencyMediaQuery = null;[\s\S]*?chartInstance\.destroy\(\);[\s\S]*?chartInstance = null;/,
    );
  });

  it("does not introduce global transition-all overrides", () => {
    const globalCss = readSource("styles/global.css");

    expect(globalCss).not.toContain("transition: all");
    expect(globalCss).not.toContain("will-change: all");
  });
});
