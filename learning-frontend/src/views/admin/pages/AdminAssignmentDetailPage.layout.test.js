import { describe, expect, it } from "vitest";
import { resolve } from "node:path";
import { readSfcBundle } from "../../../test/readSfcBundle";

const adminSource = readSfcBundle(
  resolve(
    process.cwd(),
    "src",
    "views",
    "admin",
    "pages",
    "AdminAssignmentDetailPage.vue",
  ),
);
const teacherSource = readSfcBundle(
  resolve(
    process.cwd(),
    "src",
    "views",
    "teach",
    "pages",
    "TeachAssignmentDetailPage.vue",
  ),
);

describe("AdminAssignmentDetailPage layout contract", () => {
  it("keeps the desktop table and adds a mobile card fallback before the shell squeezes the records", () => {
    expect(adminSource).toMatch(
      /\.content-grid\s*{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1fr\)\s*minmax\(360px,\s*420px\);/,
    );
    expect(adminSource).toMatch(
      /\.content-grid\s*{[\s\S]*?overflow:\s*visible;/,
    );
    expect(adminSource).toMatch(
      /\.panel-card\s*{[\s\S]*?min-width:\s*0;[\s\S]*?overflow:\s*visible;/,
    );
    expect(adminSource).toMatch(
      /\.submission-table-shell\s*{[\s\S]*?overflow-x:\s*auto;[\s\S]*?scrollbar-gutter:\s*stable both-edges;/,
    );
    expect(adminSource).toMatch(
      /\.assignment-table\s*{[\s\S]*?min-width:\s*980px;/,
    );
    expect(adminSource).toMatch(
      /\.submission-card-stack\s*{[\s\S]*?display:\s*none;[\s\S]*?flex-direction:\s*column;/,
    );
    expect(adminSource).toMatch(
      /\.submission-card__actions\s*{[\s\S]*?grid-template-columns:\s*repeat\(2,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(adminSource).toMatch(
      /\.row-action\s*{[\s\S]*?min-height:\s*44px;/,
    );
    expect(adminSource).toMatch(
      /@media\s*\(max-width:\s*1500px\)\s*{[\s\S]*?\.content-grid\s*{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(adminSource).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*{[\s\S]*?\.submission-table-shell\s*{[\s\S]*?display:\s*none;/,
    );
    expect(adminSource).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*{[\s\S]*?\.submission-card-stack\s*{[\s\S]*?display:\s*flex;/,
    );
    expect(adminSource).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*{[\s\S]*?\.submission-card__actions\s*{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
    expect(adminSource).toMatch(
      /@media\s*\(max-width:\s*768px\)\s*{[\s\S]*?\.submission-detail-head\s*{[\s\S]*?flex-direction:\s*column;/,
    );

    expect(teacherSource).toMatch(
      /\.content-grid\s*{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*2\.2fr\)\s*minmax\(280px,\s*0\.8fr\);/,
    );
    expect(teacherSource).toMatch(/\.panel\s*{[\s\S]*?min-width:\s*0;/);
    expect(teacherSource).toMatch(
      /\.submission-table-shell\s*{[\s\S]*?overflow-x:\s*auto;[\s\S]*?scrollbar-gutter:\s*stable both-edges;/,
    );
    expect(teacherSource).toMatch(
      /\.submission-table\s*{[\s\S]*?min-width:\s*920px;[\s\S]*?overflow:\s*visible;/,
    );
    expect(teacherSource).toMatch(/fixed="right"/);
    expect(teacherSource).toMatch(
      /@media\s*\(max-width:\s*1500px\)\s*{[\s\S]*?\.content-grid\s*{[\s\S]*?grid-template-columns:\s*1fr;/,
    );
  });

  it("prevents the audit filter label from collapsing into vertical characters", () => {
    expect(adminSource).toMatch(
      /\.audit-filter\s*{[\s\S]*?grid-template-columns:\s*minmax\(0,\s*1fr\)\s*auto;/,
    );
    expect(adminSource).toMatch(
      /\.audit-filter label\s*{[\s\S]*?grid-column:\s*1 \/ -1;[\s\S]*?white-space:\s*normal;/,
    );
    expect(adminSource).toMatch(
      /\.audit-filter :deep\(\.el-input__wrapper\)\s*{[\s\S]*?min-height:\s*44px;/,
    );
  });
});
