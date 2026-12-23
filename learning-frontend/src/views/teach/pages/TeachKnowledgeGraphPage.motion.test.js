import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { readSfcBundle } from "../../../test/readSfcBundle";

const readSource = (relativePath) =>
  readSfcBundle(
    resolve(process.cwd(), "src", "views", "teach", "pages", relativePath),
  );

describe("teacher knowledge graph motion contracts", () => {
  const source = readSource("TeachKnowledgeGraphPage.vue");

  it("cancels stale focus timeouts and D3 transitions before starting new focus work", () => {
    expect(source).toContain("let focusResetTimeoutId = null;");
    expect(source).toContain("let focusMotionRunId = 0;");
    expect(source).toMatch(
      /const clearFocusResetTimeout = \(\) => \{[\s\S]*?window\.clearTimeout\(focusResetTimeoutId\);[\s\S]*?focusResetTimeoutId = null;[\s\S]*?\};/,
    );
    expect(source).toMatch(
      /const interruptGraphMotion = \(\) => \{[\s\S]*?svgSelection\.interrupt\(\);[\s\S]*?svgSelection\.selectAll\("\*"\)\.interrupt\(\);[\s\S]*?\};/,
    );
    expect(source).toMatch(
      /const cancelFocusMotion = \(\{ reset = false \} = \{\}\) => \{[\s\S]*?focusMotionRunId \+= 1;[\s\S]*?clearFocusResetTimeout\(\);[\s\S]*?interruptGraphMotion\(\);/,
    );
    expect(source).toMatch(
      /const focusNode = \(nodeId\) => \{[\s\S]*?cancelFocusMotion\(\);[\s\S]*?const runId = focusMotionRunId;[\s\S]*?focusResetTimeoutId = window\.setTimeout/,
    );
    expect(source).toContain("if (runId !== focusMotionRunId) return;");
  });

  it("cleans focus motion when data is cleared, graph is rerendered, or the page unmounts", () => {
    expect(source).toMatch(
      /const cleanupGraphMotion = \(\) => \{[\s\S]*?cancelFocusMotion\(\);[\s\S]*?simulation\?\.stop\(\);[\s\S]*?simulation = null;[\s\S]*?svgSelection = null;[\s\S]*?zoomBehavior = null;[\s\S]*?\};/,
    );
    expect(source).toMatch(
      /const renderGraph = async \(\) => \{[\s\S]*?cleanupGraphMotion\(\);[\s\S]*?d3\.select\(graphSvg\.value\)\.selectAll\("\*"\)\.remove\(\);/,
    );
    expect(source).toMatch(
      /if \(!selectedCourseId\.value\) \{[\s\S]*?cancelFocusMotion\(\);[\s\S]*?graphData\.value = \{ nodes: \[\], links: \[\] \};[\s\S]*?selectedNode\.value = null;/,
    );
    expect(source).toMatch(
      /watch\(\s*selectedCourseId,\s*\(\) => \{[\s\S]*?cancelFocusMotion\(\);[\s\S]*?selectedNode\.value = null;/,
    );
    expect(source).toMatch(
      /onUnmounted\(\(\) => \{[\s\S]*?cleanupGraphMotion\(\);[\s\S]*?\}\);/,
    );
  });

  it("keeps reduced-motion graph feedback immediate and non-spatial", () => {
    expect(source).toContain(
      'const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)";',
    );
    expect(source).toContain("window.matchMedia?.(REDUCED_MOTION_QUERY)");
    expect(source).toMatch(
      /if \(immediate \|\| prefersReducedMotion\(\)\) \{[\s\S]*?graphNodes[\s\S]*?\.attr\("opacity", \(d\) => \(d\.id === node\.id \? 1 : 0\.3\)\)[\s\S]*?\.attr\("r", \(d\) => \(d\.id === node\.id \? 28 : 18\)\);[\s\S]*?return;/,
    );
    expect(source).toMatch(
      /if \(immediate\) \{[\s\S]*?svgSelection\.call\(zoomBehavior\.transform, transform\);[\s\S]*?return;/,
    );
    expect(source).toMatch(
      /if \(prefersReducedMotion\(\)\) \{[\s\S]*?activeNode[\s\S]*?\.attr\("r", 26\)[\s\S]*?return;/,
    );
    expect(source).toMatch(
      /@media \(prefers-reduced-motion: reduce\) \{[\s\S]*?\.graph-svg :deep\(\.graph-node\),[\s\S]*?transition: none;/,
    );
  });
});
