import { describe, expect, it } from "vitest";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { readSfcBundle } from "../../../test/readSfcBundle";

const source = readSfcBundle(
  resolve(
    dirname(fileURLToPath(import.meta.url)),
    "TeachAnalyticsDashboard.vue",
  ),
);

const cssBlock = (selector) => {
  const start = source.indexOf(`${selector} {`);
  if (start < 0) return "";
  const open = source.indexOf("{", start);
  let depth = 0;
  for (let index = open; index < source.length; index += 1) {
    const char = source[index];
    if (char === "{") depth += 1;
    if (char === "}") {
      depth -= 1;
      if (depth === 0) {
        return source.slice(open + 1, index);
      }
    }
  }
  return "";
};

describe("TeachAnalyticsDashboard layout contract", () => {
  it("keeps priority panels ahead of the full-width copilot section", () => {
    expect(source).toContain('<div class="priority-grid">');
    expect(source).toContain('class="panel-card panel-card--risk"');
    expect(source).toContain('class="panel-card panel-card--sections"');
    expect(source).toContain('class="panel-card panel-card--copilot"');
    expect(source.indexOf('class="panel-card panel-card--risk"')).toBeLessThan(
      source.indexOf('class="panel-card panel-card--sections"'),
    );
    expect(
      source.indexOf('class="panel-card panel-card--sections"'),
    ).toBeLessThan(source.indexOf('class="panel-card panel-card--copilot"'));
  });

  it("prevents the tall copilot section from creating an imbalanced desktop pair", () => {
    const rosterGrid = cssBlock(".roster-grid");
    const priorityGrid = cssBlock(".priority-grid");

    expect(rosterGrid).toContain("grid-template-columns: minmax(0, 1fr);");
    expect(rosterGrid).toContain("align-items: start;");
    expect(rosterGrid).not.toContain("grid-template-columns: repeat(2,");
    expect(priorityGrid).toContain("display: grid;");
    expect(priorityGrid).toContain(
      "grid-template-columns: repeat(auto-fit, minmax(min(360px, 100%), 1fr));",
    );
    expect(priorityGrid).toContain("gap: 16px;");
    expect(source).toMatch(
      /@media\s*\(max-width:\s*900px\)\s*\{[\s\S]*\.priority-grid\s*\{[\s\S]*grid-template-columns:\s*1fr;/,
    );
  });

  it("keeps the heatmap legend meaningful without overlapping the date axis", () => {
    expect(source).toMatch(
      /grid:\s*\{[\s\S]*bottom:\s*30[\s\S]*height:\s*"68%"[\s\S]*\}/,
    );
    expect(source).toMatch(
      /visualMap:\s*\{[\s\S]*show:\s*false,[\s\S]*calculable:\s*false,/,
    );
    expect(source).not.toContain("calculable: true");
    expect(source).toMatch(/heatmapChart\.setOption\([\s\S]*\},\s*true,\s*\);/);
    expect(source).toMatch(
      /visualMap:\s*\{[\s\S]*itemWidth:\s*120,[\s\S]*itemHeight:\s*10,[\s\S]*text:\s*\[String\(maxValue\),\s*"0"\]/,
    );
    expect(cssBlock(".priority-grid")).toContain("align-items: stretch;");
    expect(source).toContain('class="heatmap-legend"');
    expect(source).toContain("heatmapLegendMax");
    expect(source).toMatch(
      /\.section-list\s*\{[\s\S]*grid-template-columns:\s*repeat\(2,\s*minmax\(0,\s*1fr\)\);/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*900px\)\s*\{[\s\S]*\.section-list\s*\{[\s\S]*grid-template-columns:\s*1fr;/,
    );
  });

  it("keeps the trend legend separated from the plot and date axis", () => {
    expect(source).toMatch(
      /trendChart\.setOption\([\s\S]*legend:\s*\{[\s\S]*top:\s*6,[\s\S]*left:\s*"center",[\s\S]*itemGap:\s*18,[\s\S]*icon:\s*"roundRect",/,
    );
    expect(source).toMatch(
      /trendChart\.setOption\([\s\S]*grid:\s*\{[\s\S]*top:\s*62,[\s\S]*bottom:\s*48,[\s\S]*containLabel:\s*true,/,
    );
    expect(source).toMatch(
      /trendChart\.setOption\([\s\S]*xAxis:\s*\{[\s\S]*axisLabel:\s*\{\s*margin:\s*14\s*\}/,
    );
    expect(source).toContain(".chart-container--trend");
    expect(cssBlock(".chart-container--trend")).toContain("height: 280px;");
  });

  it("keeps the period controls and export actions at 44px", () => {
    expect(source).toMatch(
      /\.page-title\s*\{[\s\S]*?text-wrap:\s*balance;[\s\S]*?overflow-wrap:\s*anywhere;/,
    );
    expect(source).toMatch(/\.period-pill\s*\{[\s\S]*?min-height:\s*44px;/);
    expect(source).toMatch(/\.export-button\s*\{[\s\S]*?min-height:\s*44px;/);
    expect(source).toMatch(/\.table-shell\s*\{[\s\S]*?overflow-x:\s*auto;/);
    expect(source).toMatch(
      /\.panel-card--table :deep\(\.el-table\)\s*\{[\s\S]*?min-width:\s*720px;/,
    );
    expect(source).toMatch(
      /@media\s*\(max-width:\s*900px\)\s*\{[\s\S]*?\.header-content,[\s\S]*?\.header-toolbar,[\s\S]*?\.panel-head\s*\{[\s\S]*?min-width:\s*0;[\s\S]*?max-width:\s*100%;/,
    );
    expect(source).toMatch(
      /@media\s*\(prefers-reduced-motion:\s*reduce\)\s*\{[\s\S]*?\.period-pill,[\s\S]*?\.export-button,[\s\S]*?\.summary-card,[\s\S]*?\.panel-card\s*\{[\s\S]*?transition:\s*none;/,
    );
  });
});
