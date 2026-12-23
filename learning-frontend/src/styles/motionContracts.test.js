import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { readSfcBundle as readSfcBundleFile } from "../test/readSfcBundle";

const styleRoot = resolve(__dirname);
const styleFiles = ["tokens.css", "global.css", "animations.css"];

const readSfcBundle = (relativePath) =>
  readSfcBundleFile(resolve(styleRoot, relativePath));

const offlinePage = readFileSync(
  resolve(styleRoot, "../../public/offline.html"),
  "utf8",
);
const learningPathView = readSfcBundle("../views/LearningPath.vue");
const courseDetailView = readSfcBundle("../views/CourseDetail.vue");
const appLayoutView = readFileSync(
  resolve(styleRoot, "../components/AppLayout.vue"),
  "utf8",
);
const roleShellView = readFileSync(
  resolve(styleRoot, "../components/shell/RoleShell.vue"),
  "utf8",
);
const roleShellStyle = readFileSync(
  resolve(styleRoot, "../components/shell/shell.css"),
  "utf8",
);
const tokensCss = readFileSync(resolve(styleRoot, "tokens.css"), "utf8");
const pwaInstallPromptView = readFileSync(
  resolve(styleRoot, "../components/PwaInstallPrompt.vue"),
  "utf8",
);
const resourceStudyDetailView = readSfcBundle("../views/ResourceStudyDetail.vue");
const peerReviewTasksView = readFileSync(
  resolve(styleRoot, "../views/student/PeerReviewTasksPage.vue"),
  "utf8",
);
const peerReviewSubmitView = readFileSync(
  resolve(styleRoot, "../views/student/PeerReviewSubmitPage.vue"),
  "utf8",
);
const analyticsView = readSfcBundle("../views/Analytics.vue");
const teachProfileView = readFileSync(
  resolve(styleRoot, "../views/teach/pages/TeachProfilePage.vue"),
  "utf8",
);

const readStyle = (fileName) =>
  readFileSync(resolve(styleRoot, fileName), "utf8");

const readAllStyles = () => styleFiles.map(readStyle).join("\n");

describe("global visual and motion contracts", () => {
  it("prefers MiSans for Chinese UI while preserving fallbacks", () => {
    const tokens = readStyle("tokens.css");

    expect(tokens).toContain(
      '"MiSans", "HarmonyOS Sans SC", "Source Han Sans SC"',
    );
    expect(tokens).toContain("--font-body: var(--font-sans);");
    expect(tokens).toContain("--font-display: var(--font-serif);");
    expect(offlinePage).toContain(
      "font-family: 'MiSans', 'HarmonyOS Sans SC', 'Source Han Sans SC'",
    );
    expect(readStyle("global.css")).toContain("font-family: var(--font-body);");
    expect(appLayoutView).toContain("<RoleShell");
    expect(resourceStudyDetailView).not.toContain("font-family:");
    expect(roleShellStyle).not.toContain("font-family:");
    for (const localSurface of [peerReviewTasksView, peerReviewSubmitView]) {
      expect(localSurface).toMatch(
        /--font-body,[\s\S]*?"MiSans",[\s\S]*?"HarmonyOS Sans SC"/,
      );
    }
  });

  it("keeps shared motion in the 150-250ms Evidence Workbench band", () => {
    const tokens = readStyle("tokens.css");
    const global = readStyle("global.css");
    const animations = readStyle("animations.css");

    expect(tokens).toContain("--transition-fast: 150ms");
    expect(tokens).toContain("--transition-base: 200ms");
    expect(tokens).toContain("--transition-slow: 250ms");
    expect(tokens).toContain("--motion-duration-quick: 150ms;");
    expect(tokens).toContain("--motion-duration-standard: 200ms;");
    expect(tokens).toContain("--motion-duration-emphasis: 240ms;");
    expect(tokens).toContain("--motion-duration-entrance: 250ms;");
    expect(global).toContain(
      "animation: fadeInUp var(--motion-duration-entrance) var(--ease-out-quint) both;",
    );
    expect(animations).toContain(
      "transform var(--motion-duration-standard) var(--ease-out-quart)",
    );
  });

  it("keeps role banner and PWA prompt motion tokenized and opacity-aware", () => {
    expect(appLayoutView).toContain("<RoleShell");
    expect(roleShellView).toContain('class="role-shell__identity"');
    expect(roleShellStyle).not.toContain("transition: all");
    expect(roleShellStyle).toContain("@media (prefers-reduced-motion: reduce)");

    expect(pwaInstallPromptView).toContain(
      "opacity var(--transition-slow) var(--ease-out-quint),",
    );
    expect(pwaInstallPromptView).toContain(
      "transform var(--transition-slow) var(--ease-out-quint);",
    );
    expect(pwaInstallPromptView).toContain(
      "opacity var(--transition-fast) var(--ease-out-quart),",
    );
    expect(pwaInstallPromptView).toContain(
      "transform var(--transition-fast) var(--ease-out-quart);",
    );
    expect(pwaInstallPromptView).toContain(
      "transition: transform var(--motion-duration-quick) var(--ease-out-quart);",
    );
    expect(pwaInstallPromptView).toContain(
      "@media (prefers-reduced-motion: reduce)",
    );
  });

  it("keeps mobile drawer close faster than open with tokenized quiet exits", () => {
    expect(roleShellView).toContain("<el-drawer");
    const fast = Number(tokensCss.match(/--transition-fast:\s*([\d.]+)ms/)[1]);
    const slow = Number(tokensCss.match(/--transition-slow:\s*([\d.]+)ms/)[1]);
    expect(fast).toBeGreaterThanOrEqual(150);
    expect(slow).toBeLessThanOrEqual(250);
    expect(fast).toBeLessThan(slow);
    expect(roleShellStyle).toContain("animation-duration: 0s !important;");
    expect(roleShellStyle).toContain("transition-duration: 0s !important;");
    expect(roleShellStyle).not.toContain("transition: all");
    expect(roleShellView).toContain("trapDrawerFocus");
    expect(roleShellView).toContain("releaseScroll");
  });

  it("removes decorative motion names and broad transitions from global styles", () => {
    const styles = readAllStyles();

    expect(styles).not.toMatch(/transition:\s*all\b/i);
    expect(styles).not.toMatch(/\b(bounce|ping|float)\b/i);
    expect(styles).toContain("animation: spin 1s linear infinite;");
    expect(styles).toContain("animation: loading-rotate 2s linear infinite;");
    expect(styles).toContain("@media (prefers-reduced-motion: reduce)");
    expect(styles).toContain("animation: none !important;");
    expect(styles).not.toContain("transition-duration: 0.01ms !important;");
    expect(styles).not.toMatch(
      /\*\s*,\s*\*::before\s*,\s*\*::after\s*{[^}]*transition-duration/s,
    );
  });

  it("stops skeleton and shimmer loops when reduced motion is requested", () => {
    const global = readStyle("global.css");

    expect(global).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*\.el-skeleton__item[\s\S]*\[class\*="skeleton"\][\s\S]*\[class\*="shimmer"\][\s\S]*animation: none !important;/,
    );
    expect(global).toMatch(
      /\[class\*="shimmer"\] \{[\s\S]*transition-property:\s*background, border-color, box-shadow, color, opacity !important;/,
    );
  });

  it("keeps reduced-motion scrolling, route transition, and loading indicators static", () => {
    const global = readStyle("global.css");

    expect(global).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*html \{[\s\S]*scroll-behavior: auto !important;/,
    );
    expect(global).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*\.ep-loading-spinner svg[\s\S]*animation: none !important;[\s\S]*transform: none !important;/,
    );
    expect(global).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*\.scale-blur-fade-enter-active,[\s\S]*\.scale-blur-fade-leave-active \{[\s\S]*transition: none;/,
    );
    expect(global).toMatch(
      /\.scale-blur-fade-enter-active,[\s\S]*transition:[\s\S]*opacity 0\.24s[\s\S]*transform 0\.24s/,
    );
  });

  it("keeps page-level reduced-motion fallbacks for course and analytics surfaces", () => {
    expect(courseDetailView).toContain(
      'window.matchMedia("(prefers-reduced-motion: reduce)").matches',
    );
    expect(courseDetailView).toContain('? "auto"');
    expect(courseDetailView).toContain(': "smooth"');
    expect(courseDetailView).toContain(
      'el.scrollIntoView({ behavior, block: "start" });',
    );
    expect(analyticsView).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*\.analytics-placeholder-card \{[\s\S]*animation: none;[\s\S]*background-position: 0 0;[\s\S]*background-size: 100% 100%;/,
    );
    // The migrated profile uses a static loading state and disables motion for every local element.
    expect(teachProfileView).not.toContain("@keyframes");
    expect(teachProfileView).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{\s*\* \{\s*transition: none;\s*animation: none;/,
    );
  });

  it("keeps standalone and resource status motion reduced-motion safe", () => {
    expect(offlinePage).not.toMatch(/transition:\s*all\b/i);
    expect(offlinePage).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*?\.offline-icon svg \{[\s\S]*?animation: none;/,
    );
    expect(resourceStudyDetailView).not.toContain(
      "@keyframes resource-study-status-pulse",
    );
    expect(resourceStudyDetailView).toMatch(
      /@media \(prefers-reduced-motion: reduce\)[\s\S]*animation: none !important;[\s\S]*transition: none !important;/,
    );
    expect(resourceStudyDetailView).toMatch(
      /\.notes-input\s*\{[^}]*width: 100%;/,
    );
    expect(readStyle("global.css")).toContain("box-sizing: border-box;");
  });

  it("defines semantic focus, forced-colors, and restrained shared radii", () => {
    const tokens = readStyle("tokens.css");
    const global = readStyle("global.css");

    expect(tokens).toContain("--radius-lg: 14px;");
    expect(tokens).toContain("--radius-xl: 16px;");
    expect(tokens).toContain("--focus-ring: 0 0 0 3px");
    expect(tokens).toContain("--gradient-mesh: none;");
    expect(global).toContain("outline: 2px solid transparent;");
    expect(global).toContain("@media (forced-colors: active)");
    expect(global).toContain("outline: 2px solid Highlight !important;");
    expect(global).not.toMatch(/border-radius:\s*(?:1[8-9]|[2-9]\d)px/);
  });

  it("keeps learning path nodes on native button semantics", () => {
    expect(learningPathView).toContain(
      '<button type="button" class="node-content" @click="goToNode(node)">',
    );
    expect(learningPathView).not.toContain(
      'role="button"\n            tabindex="0"',
    );
    expect(learningPathView).not.toContain('@keyup.enter="goToNode(node)"');
    expect(learningPathView).toContain(
      "transition-property: background, border-color, box-shadow, color, opacity;",
    );
    expect(learningPathView).toContain('class="path-summary__progress-bar"');
    expect(learningPathView).toContain(".path-summary__progress-bar.is-zero");
    expect(learningPathView).toContain("@media (max-width: 430px)");
    expect(learningPathView).toContain("overflow-wrap: anywhere;");
    expect(learningPathView).not.toContain("outline-offset: 4px;");
  });

  it("starts course detail content after the hero without overlap", () => {
    expect(courseDetailView).toMatch(
      /\.content-wrapper\s*\{[^}]*display: grid;[^}]*margin-top: 24px;/,
    );
    expect(courseDetailView).toContain(
      "grid-template-columns: minmax(0, 1fr);",
    );
    expect(courseDetailView).toContain("overflow-wrap: anywhere;");
    expect(courseDetailView).not.toMatch(/margin-top:\s*(?:clamp\()?-/);
    expect(roleShellStyle).toContain("env(safe-area-inset-bottom)");
  });

  it("keeps the course hero grid layout without decorative kicker labels", () => {
    expect(courseDetailView).toMatch(/\.course-header\s*\{[^}]*display: grid;/);
    expect(courseDetailView).not.toContain('class="course-kicker"');
  });

  it("keeps course detail expand reveal composited and reduced-motion aware", () => {
    expect(courseDetailView).toContain(
      ':aria-expanded="expandedSections.includes(section.id)"',
    );
    expect(courseDetailView).toContain(
      ':aria-controls="`section-content-${section.id}`"',
    );
    expect(courseDetailView).toContain("transition: transform 0.15s;");
    expect(courseDetailView).toMatch(
      /@media \(prefers-reduced-motion: reduce\)[\s\S]*animation: none !important;[\s\S]*transition: none !important;/,
    );
    expect(courseDetailView).not.toMatch(
      /\.expand-enter-active,[\s\S]*?\{[^}]*max-height/,
    );
  });
});
