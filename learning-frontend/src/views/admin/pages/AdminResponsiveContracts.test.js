import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { readSfcBundle } from "../../../test/readSfcBundle";

const readSource = (relativePath) =>
  readSfcBundle(
    resolve(process.cwd(), "src", "views", "admin", "pages", relativePath),
  );
const readRepoSource = (...segments) =>
  readFileSync(resolve(process.cwd(), ...segments), "utf8");

const logs = readSource("AdminLogsPage.vue");
const audit = readSource("AdminAudit.vue");
const graph = readSource("AdminKnowledgeGraphPage.vue");
const resources = readSource("AdminResourcesPage.vue");
const notices = readSource("AdminNoticesPage.vue");
const users = readSource("AdminUsersPage.vue");
const assignments = readSource("AdminAssignmentsPage.vue");
const classes = readSource("AdminClassesPage.vue");
const courses = readSource("AdminCoursesPage.vue");
const responsiveAudit = readRepoSource("scripts", "responsive-audit.cjs");

describe("admin responsive layout contracts", () => {
  it("keeps responsive audit abort handling precise", () => {
    expect(responsiveAudit).toContain("globalThis.AbortSignal.timeout(5000)");
    expect(responsiveAudit).toContain(
      "const verifiedPdfViewerHandoffs = new Set()",
    );
    expect(responsiveAudit).toMatch(
      /response\.status\(\)\s*===\s*200[\s\S]*?isSameOriginUrl\(response\.url\(\), APP_BASE\)[\s\S]*?contentType\.includes\("application\/pdf"\)[\s\S]*?verifiedPdfViewerHandoffs\.add\(response\.url\(\)\)/,
    );
    expect(responsiveAudit).toMatch(
      /errorText\s*===\s*"net::ERR_ABORTED"\s*&&[\s\S]*?verifiedPdfViewerHandoffs\.has\(request\.url\(\)\)/,
    );
    expect(responsiveAudit).not.toMatch(
      /if\s*\(\s*errorText\s*===\s*"net::ERR_ABORTED"\s*\)\s*\{\s*return;\s*\}/,
    );
  });

  it("keeps admin logs readable on mobile with split dates and log cards", () => {
    expect(logs).toContain(
      'class="filter-field filter-field--wide filter-field--desktop-range"',
    );
    expect(logs).not.toContain(
      '<label class="filter-field filter-field--wide filter-field--desktop-range"',
    );
    expect(logs).toContain(
      'class="filter-field filter-field--wide mobile-date-range"',
    );
    expect(logs).toContain(
      'class="admin-log-date-single admin-filter-control"',
    );
    expect(logs).toContain('class="mobile-log-list"');
    expect(logs).toContain('class="mobile-log-card"');
    expect(logs).toContain('class="mobile-log-type"');
    expect(logs).toContain('class="mobile-log-title"');
    expect(logs).toContain('class="mobile-log-summary"');
    expect(logs).toContain('class="mobile-log-meta"');
    expect(logs).toContain('class="mobile-log-field mobile-log-scope"');
    expect(logs).toContain('class="mobile-log-field mobile-log-actor"');
    expect(logs).toContain('class="mobile-log-field mobile-log-time"');
    expect(logs).toMatch(
      /\.filter-field\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?width:\s*100%;/,
    );
    expect(logs).toMatch(/\.mobile-date-range\s*\{[\s\S]*?display:\s*none;/);
    expect(logs).toMatch(
      /\.mobile-log-list,[\s\S]*?\.mobile-log-empty\s*\{[\s\S]*?display:\s*none;/,
    );
    expect(logs).toMatch(
      /\.filter-field :deep\(\.el-date-editor \.el-range-input\)\s*\{[\s\S]*?min-width:\s*8ch;[\s\S]*?white-space:\s*nowrap;/,
    );
    expect(logs).toMatch(/\.table-card\s*\{[\s\S]*?overflow-x:\s*auto;/);
    expect(logs).toMatch(
      /\.admin-logs-table\s*\{[\s\S]*?min-width:\s*980px;[\s\S]*?width:\s*100%;/,
    );
    expect(logs).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.filter-field--desktop-range\s*\{[\s\S]*?display:\s*none;[\s\S]*?\.mobile-date-range\s*\{[\s\S]*?display:\s*grid;[\s\S]*?\.table-card\s*\{[\s\S]*?overflow-x:\s*visible;[\s\S]*?\.admin-logs-table\s*\{[\s\S]*?display:\s*none;[\s\S]*?\.mobile-log-list\s*\{[\s\S]*?display:\s*grid;/,
    );
    expect(logs).toMatch(
      /\.mobile-log-card\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?overflow-wrap:\s*anywhere;|\.mobile-log-title\s*\{[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(logs).toMatch(
      /\.mobile-log-meta\s*\{[\s\S]*?grid-template-columns:\s*repeat\(3,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(logs).toMatch(
      /@media\s*\(max-width:\s*560px\)\s*\{[\s\S]*?\.mobile-log-meta\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
  });

  it("keeps the admin audit date picker, filter chips, and table rows readable at 200% text", () => {
    expect(audit).toMatch(
      /\.page-actions :deep\(\.el-select\),[\s\S]*?min-width:\s*0;/,
    );
    expect(audit).toMatch(
      /\.audit-date-range\.el-date-editor,[\s\S]*?width:\s*100%;/,
    );
    expect(audit).toMatch(
      /\.row-action\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(audit).toMatch(
      /\.audit-table :deep\(\.cell\)\s*\{[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
  });

  it("keeps the knowledge graph toolbar and list actions bounded on narrow screens", () => {
    expect(graph).toMatch(
      /\.toolbar\s*\{[\s\S]*?grid-template-columns:\s*minmax\(180px,\s*240px\)\s+minmax\(0,\s*1fr\)\s+auto\s+auto\s+auto;/,
    );
    expect(graph).toMatch(
      /\.search-box\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?width:\s*100%;/,
    );
    expect(graph).toMatch(
      /\.ghost-btn,\s*[\s\S]*?\.ghost-btn--sm\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?min-width:\s*44px;/,
    );
    expect(graph).toMatch(
      /\.row-action\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?min-width:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
  });

  it("keeps knowledge graph custom buttons accessible under reduced motion and forced colors", () => {
    expect(graph).toMatch(
      /\.primary-btn:focus-visible,[\s\S]*?\.row-action:focus-visible\s*\{[\s\S]*?outline:\s*3px\s+solid/,
    );
    expect(graph).toMatch(
      /@media\s*\(prefers-reduced-motion:\s*reduce\)\s*\{[\s\S]*?\.primary-btn,[\s\S]*?\.row-action\s*\{[\s\S]*?transition:\s*none;[\s\S]*?animation:\s*none;[\s\S]*?\.row-action:hover\s*\{[\s\S]*?transform:\s*none;/,
    );
    expect(graph).toMatch(
      /@media\s*\(forced-colors:\s*active\)\s*\{[\s\S]*?\.primary-btn,[\s\S]*?\.row-action\s*\{[\s\S]*?forced-color-adjust:\s*auto;[\s\S]*?border:\s*2px\s+solid\s+ButtonText;[\s\S]*?background:\s*ButtonFace;[\s\S]*?color:\s*ButtonText;/,
    );
    expect(graph).toMatch(
      /@media\s*\(forced-colors:\s*active\)\s*\{[\s\S]*?\.primary-btn:hover:not\(:disabled\),[\s\S]*?\.row-action:hover\s*\{[\s\S]*?border-color:\s*Highlight;[\s\S]*?background:\s*Canvas;[\s\S]*?color:\s*CanvasText;/,
    );
  });

  it("keeps the resource toolbar and switches to a real mobile card fallback", () => {
    expect(resources).toMatch(
      /\.toolbar\s*\{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1\.6fr\)\s+repeat\(3,\s*minmax\(0,\s*1fr\)\)\s+minmax\(\s*44px,\s*auto\s*\);/,
    );
    expect(resources).toMatch(
      /\.search-box\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?width:\s*100%;/,
    );
    expect(resources).toMatch(
      /\.toolbar-select :deep\(\.el-select__selection\),[\s\S]*?\.toolbar-select :deep\(\.el-select__selected-item\)\s*\{[\s\S]*?max-width:\s*100%;[\s\S]*?overflow:\s*hidden;/,
    );
    expect(resources).toMatch(
      /\.toolbar-select :deep\(\.el-select__selected-item span\)\s*\{[\s\S]*?text-overflow:\s*ellipsis;[\s\S]*?white-space:\s*nowrap;/,
    );
    expect(resources).toMatch(
      /\.toolbar-select :deep\(\.el-select__wrapper\),[\s\S]*?\.toolbar-select :deep\(\.ep-select__wrapper\)\s*\{[\s\S]*?min-height:\s*44px;/,
    );
    expect(resources).toMatch(/\.table-card\s*\{[\s\S]*?overflow-x:\s*auto;/);
    expect(resources).toMatch(/:fixed="resourceActionFixed"/);
    expect(resources).toMatch(
      /const resourceActionFixed = computed\(\(\) => \(isCompact\.value \? false : "right"\)\);/,
    );
    expect(resources).toMatch(
      /\.admin-resources-table\s*\{[\s\S]*?min-width:\s*860px;[\s\S]*?width:\s*100%;/,
    );
    expect(resources).toMatch(/const normalizeResourceList = \(payload\) =>/);
    expect(resources).toMatch(
      /resources\.value = normalizeResourceList\(data\?\.data\)\.map/,
    );
    expect(resources).toMatch(/class="mobile-resource-list"/);
    expect(resources).toMatch(/class="mobile-resource-card"/);
    expect(resources).toMatch(/class="mobile-resource-actions row-actions"/);
    expect(resources).toMatch(
      /\.admin-resources-table :deep\(\.cell\)\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?white-space:\s*normal;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(resources).toMatch(
      /\.entity-cell\s*\{[\s\S]*?width:\s*100%;[\s\S]*?min-width:\s*0;/,
    );
    expect(resources).toMatch(
      /\.type-pill\s*\{[\s\S]*?min-width:\s*44px;[\s\S]*?white-space:\s*normal;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(resources).toMatch(
      /\.mobile-resource-list\s*\{[\s\S]*?display:\s*none;/,
    );
    expect(resources).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.toolbar\s*\{[\s\S]*?grid-auto-flow:\s*row\s*!important;[\s\S]*?grid-template-columns:\s*1fr\s*!important;[\s\S]*?overflow-x:\s*visible;[\s\S]*?\.admin-resources-table\s*\{[\s\S]*?display:\s*none;[\s\S]*?\.mobile-resource-list\s*\{[\s\S]*?display:\s*grid;/,
    );
    expect(resources).toMatch(
      /\.mobile-resource-title\s*\{[\s\S]*?overflow-wrap:\s*anywhere;[\s\S]*?text-wrap:\s*pretty;/,
    );
    expect(resources).toMatch(
      /\.mobile-resource-actions\s*\{[\s\S]*?grid-template-columns:\s*repeat\(3,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(resources).toMatch(
      /@media\s*\(max-width:\s*560px\)\s*\{[\s\S]*?\.mobile-resource-meta,[\s\S]*?\.mobile-resource-actions\s*\{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(resources).toMatch(
      /\.hero-action,\s*[\s\S]*?\.ghost-btn\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?min-width:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(resources).toMatch(
      /\.row-action\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
  });

  it("keeps the notices create button and priority segment usable on mobile", () => {
    expect(notices).toMatch(
      /\.create-btn\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?min-width:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(notices).toMatch(/\.table-card\s*\{[\s\S]*?overflow-x:\s*auto;/);
    expect(notices).toMatch(
      /\.row-action\s*\{[\s\S]*?min-height:\s*44px;[\s\S]*?min-width:\s*44px;[\s\S]*?white-space:\s*normal;/,
    );
    expect(notices).toMatch(
      /\.priority-segment\s*\{[\s\S]*?flex-wrap:\s*wrap;/,
    );
  });

  it("uses mobile cards for admin list pages instead of hiding right-side table columns behind scroll", () => {
    for (const source of [users, assignments, classes, courses, notices]) {
      expect(source).toContain('class="mobile-record-stack"');
      expect(source).toMatch(
        /\.mobile-record-stack\s*\{[\s\S]*?display:\s*none;[\s\S]*?flex-direction:\s*column;/,
      );
      expect(source).toMatch(
        /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.mobile-record-stack\s*\{[\s\S]*?display:\s*flex;/,
      );
      expect(source).toMatch(
        /\.mobile-record__meta dd\s*\{[\s\S]*?overflow-wrap:\s*anywhere;/,
      );
      expect(source).toMatch(
        /\.mobile-record__actions \.row-action\s*\{[\s\S]*?min-height:\s*44px;/,
      );
    }
  });

  it("keeps mobile cards connected to bulk selection and all row actions", () => {
    expect(users).toContain("isUserSelected(row)");
    expect(users).toContain("toggleUserSelection(row)");
    expect(users).toContain('@click="updateUserStatus(row, !row.enabled)"');
    expect(users).toContain('@click="removeUser(row)"');

    expect(courses).toContain("isCourseSelected(row)");
    expect(courses).toContain("toggleCourseSelection(row)");
    expect(courses).toContain('@click="deleteCourse(row.id)"');

    expect(assignments).toContain(':to="`/admin/assignments/${row.id}`"');
    expect(assignments).toContain('@click="openEditDialog(row)"');
    expect(assignments).toContain('@click="deleteAssignment(row)"');
    expect(classes).toContain('@click="deleteClass(row.id)"');
    expect(notices).toContain('@click="editNotice(row)"');
    expect(notices).toContain('@click="deleteNotice(row.id)"');
  });

  it("stacks admin assignment filters and keeps mobile identity text readable", () => {
    expect(assignments).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.toolbar\s*\{[\s\S]*?align-items:\s*stretch;[\s\S]*?grid-template-columns:\s*1fr;[\s\S]*?grid-auto-flow:\s*row;[\s\S]*?grid-auto-columns:\s*auto;/,
    );
    expect(assignments).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.search-box,[\s\S]*?\.toolbar-select,[\s\S]*?\.tab-group\s*\{[\s\S]*?width:\s*100%;/,
    );
    expect(assignments).toMatch(
      /\.toolbar-select :deep\(\.el-select__placeholder\),[\s\S]*?\.toolbar-select :deep\(\.el-select__selected-item\)\s*\{[\s\S]*?white-space:\s*normal;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(assignments).toMatch(/\.entity-copy\s*\{[\s\S]*?min-width:\s*0;/);
    expect(assignments).toMatch(
      /\.entity-title\s*\{[\s\S]*?overflow-wrap:\s*anywhere;[\s\S]*?text-wrap:\s*pretty;/,
    );
  });

  it("keeps admin course mobile card titles fully readable without ellipsis", () => {
    expect(courses).toMatch(
      /\.mobile-record \.entity-title,[\s\S]*?\.mobile-record \.entity-subtitle\s*\{[\s\S]*?overflow:\s*visible;[\s\S]*?text-overflow:\s*clip;[\s\S]*?white-space:\s*normal;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(courses).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*\{[\s\S]*?\.search-box\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?width:\s*100%;/,
    );
    expect(courses).toMatch(
      /\.mobile-record__identity\s*\{[\s\S]*?max-width:\s*none;[\s\S]*?min-width:\s*0;/,
    );
  });
});
