import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { readSfcBundle } from "../test/readSfcBundle";

const readView = (name) =>
  readSfcBundle(join(process.cwd(), "src", "views", name)).replace(
    /\r\n/g,
    "\n",
  );

const readComponent = (name) =>
  readSfcBundle(join(process.cwd(), "src", "components", name)).replace(
    /\r\n/g,
    "\n",
  );

describe("student page visual contracts", () => {
  it("renders leaderboard note rail items with visible labels and values", () => {
    const source = readView("Leaderboard.vue");

    expect(source).toContain("const summarizeNoteValue = (note) => {");
    expect(source).toContain(
      "value: isTextNote ? summarizeNoteValue(item) : item.value",
    );
    expect(source).toContain(
      ".leaderboard-page__intro span {\n  color: var(--text-secondary);\n  font-size: 0.75rem;\n  font-weight: 800;\n  letter-spacing: 0;\n  text-transform: none;",
    );
    expect(source).not.toContain("`0${index + 1}`");
  });

  it("keeps leaderboard avatars local-first with accessible initials fallback", () => {
    const viewSource = readView("Leaderboard.vue");
    const componentSource = readFileSync(
      join(process.cwd(), "src", "components", "Leaderboard.vue"),
      "utf8",
    );

    expect(viewSource).toContain(
      'import Leaderboard from "@/components/Leaderboard.vue";',
    );
    expect(componentSource).toContain("const isSameOriginAvatar = (url) => {");
    expect(componentSource).toContain(
      'return isSameOriginAvatar(avatar) ? avatar : "";',
    );
    expect(componentSource).toContain(
      "!failedAvatarKeys.value.has(getAvatarKey(item))",
    );
    expect(componentSource).toContain('@error="markAvatarFailed(item)"');
    expect(componentSource).toContain(':aria-label="getAvatarLabel(item)"');
    expect(componentSource).toContain("{{ getAvatarInitials(item) }}");
    expect(componentSource).not.toContain('v-if="item.avatar"');
    expect(componentSource).not.toMatch(/dicebear/i);
  });

  it("keeps the podcasts current-course card from squeezing copy into a narrow column", () => {
    const source = readView("PodcastsPage.vue");

    expect(source).toContain("grid-template-columns: minmax(0, 1fr);");
    expect(source).toMatch(
      /\.focus-card\s*\{[\s\S]*?display:\s*grid;[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1fr\)\s*auto;/,
    );
    expect(source).toContain("overflow-wrap: break-word;");
    expect(source).toContain(
      "grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr));",
    );
  });

  it("uses the shell viewport inset for calendar and podcasts without redundant page padding", () => {
    const calendarSource = readView("LearningCalendar.vue");
    const podcastsSource = readView("PodcastsPage.vue");
    const appLayoutSource = readComponent("AppLayout.vue");

    expect(appLayoutSource).toContain('<RoleShell v-if="showChrome"');
    const shellStyle = readComponent("shell/shell.css");
    expect(shellStyle).toContain("--mobile-bottom-nav-viewport-inset: 0px;");
    expect(shellStyle).toContain(
      "padding: 20px 16px calc(28px + env(safe-area-inset-bottom));",
    );
    expect(calendarSource).not.toContain(
      "var(--mobile-bottom-nav-viewport-inset, 128px) + 16px",
    );
    expect(podcastsSource).not.toContain(
      "var(--mobile-bottom-nav-viewport-inset, 128px) + 16px",
    );
    expect(calendarSource).toMatch(
      /\.weekday-header\s*\{[\s\S]*?grid-template-columns:\s*repeat\(7,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(calendarSource).toMatch(
      /\.days-grid\s*\{[\s\S]*?grid-template-columns:\s*repeat\(7,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(calendarSource).toMatch(/\.day-cell\s*\{[\s\S]*?min-width:\s*0;/);
  });

  it("keeps podcasts labels sentence-case and reduced-motion feedback non-spatial", () => {
    const source = readView("PodcastsPage.vue");

    expect(source).not.toContain(".page-kicker {");
    expect(source).toMatch(
      /\.focus-card__label\s*\{[\s\S]*?font-size:\s*0\.75rem;[\s\S]*?font-weight:\s*700;[\s\S]*?letter-spacing:\s*0;[\s\S]*?text-transform:\s*none;/,
    );
    expect(source).toMatch(
      /\.podcasts-generate-lead__eyebrow\s*\{[\s\S]*?font-size:\s*0\.75rem;[\s\S]*?font-weight:\s*700;[\s\S]*?letter-spacing:\s*0;[\s\S]*?text-transform:\s*none;/,
    );
    expect(source).toContain("@media (prefers-reduced-motion: reduce)");
    expect(source).toContain("transform: none;");
    expect(source).toContain("background-color 160ms ease-out");
    expect(source).not.toContain("transition: none;");
  });

  it("keeps analytics time bars from forcing horizontal overflow on mobile", () => {
    const source = readView("Analytics.vue");

    expect(source).toContain(
      "grid-template-columns: repeat(auto-fit, minmax(min(100%, 9rem), 1fr));",
    );
    expect(source).toContain(
      ".time-bar__value {\n  font-size: 1rem;\n  font-weight: 700;\n  color: var(--text-primary);\n  text-align: center;\n  min-width: 0;\n  overflow-wrap: anywhere;\n  word-break: break-word;",
    );
    expect(source).toContain(
      ".time-bar__label {\n  margin-top: 4px;\n  font-size: 0.78rem;\n  color: var(--text-secondary);\n  text-align: center;\n  overflow-wrap: anywhere;\n  min-width: 0;",
    );
    expect(source).not.toContain("overflow-x: hidden;");
    expect(source).toContain("text-align: center;");
  });

  it("lets course filter chips wrap instead of scrolling off the viewport", () => {
    const source = readView("Courses.vue");

    expect(source).toMatch(
      /\.course-filter\s*\{[^}]*display:\s*flex;[^}]*flex-wrap:\s*wrap;/,
    );
    expect(source).toMatch(
      /\.course-filter :deep\(\.el-button\)\s*\{[^}]*min-height:\s*44px;[^}]*height:\s*auto;[^}]*white-space:\s*normal;/,
    );
  });

  it("keeps long course descriptions readable inside the current card shell", () => {
    const source = readComponent("CourseCard.vue");
    expect(source).toMatch(/\.course-card__body\s*\{[^}]*min-width:\s*0;/);
    expect(source).toMatch(
      /\.course-card p\s*\{[^}]*overflow-wrap:\s*anywhere;/,
    );
    expect(source).toContain("course.description");
  });

  it("stacks notice actions and tabs so the clear control stays inside the viewport", () => {
    const source = readView("Notices.vue");

    expect(source).toContain(
      ".notices-tabs {\n    width: 100%;\n    display: grid !important;",
    );
    expect(source).toMatch(
      /\.toolbar-actions \{\s+display: grid !important;\s+grid-auto-flow: row;\s+grid-auto-columns: initial;\s+grid-template-columns: 1fr;/,
    );
    expect(source).toMatch(
      /\.action-link \{\s+width: 100%;\s+justify-content: center;/,
    );
  });

  it("lets the wrong-question metric rail use the full side column", () => {
    const source = readView("WrongQuestions.vue");

    expect(source).toContain(
      ".workspace-side {\n  min-width: 0;\n  align-self: start;",
    );
    expect(source).not.toContain(
      ".workspace-side {\n  display: grid;\n  grid-template-columns: repeat(2, minmax(0, 1fr));",
    );
  });

  it("keeps the shared course context flat with symmetric padding and safe wrapping", () => {
    const source = readComponent("student/StudentCourseContext.vue");

    expect(source).not.toContain(".student-course-context::before {");
    expect(source).toContain("padding: 18px 20px;");
    expect(source).toContain("padding: 16px;");
    expect(source).toContain("box-shadow: none;");
    expect(source).toContain(
      ".student-course-context__copy {\n  display: grid;\n  gap: 8px;\n  min-width: 0;",
    );
    expect(source).toContain("overflow-wrap: anywhere;");
    expect(source).not.toContain("width: 4px;");
  });
});
