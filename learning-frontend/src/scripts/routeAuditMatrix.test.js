import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import matrixModule from "../../scripts/route-audit-matrix.cjs";

const {
  ROUTE_AUDIT_MATRIX,
  ROUTE_AUDIT_EXCLUSIONS,
  getAuditPages,
  getAuditPagesByRole,
  toSafeAuditArtifactName,
  validateRouteAuditMatrix,
} = matrixModule;

const scriptPath = (fileName) =>
  path.resolve(process.cwd(), "scripts", fileName);

describe("route audit matrix contract", () => {
  it("covers every router page route and excludes only documented aliases/not-found", () => {
    const result = validateRouteAuditMatrix();

    expect(result).toMatchObject({
      ok: true,
      totalAudited: 58,
      totalRouterComparable: 58,
      exclusions: 4,
      duplicateAuditIds: [],
      missingFromAudit: [],
      staleAuditEntries: [],
      sampledDynamicWithoutReason: [],
      notFoundExcluded: true,
    });
  });

  it("keeps peer review pages in all shared audit suites", () => {
    for (const suite of ["system", "responsive", "capture"]) {
      const routes = getAuditPages(suite).map((entry) => entry.routePath);

      expect(routes).toContain("/peer-reviews");
      expect(routes).toContain("/peer-reviews/:id/submit");
    }
  });

  it("samples peer review submit with the required submission query while preserving the router path contract", () => {
    const submitPage = ROUTE_AUDIT_MATRIX.find(
      (entry) => entry.routePath === "/peer-reviews/:id/submit",
    );

    expect(submitPage).toMatchObject({
      routePath: "/peer-reviews/:id/submit",
      route: "/peer-reviews/1/submit?submissionId=6",
      component: "../views/student/PeerReviewSubmitPage.vue",
    });
    expect(submitPage.sampleReason).toContain("task id 1 and submission id 6");
  });

  it("samples resource study with a local deterministic placeholder instead of demo media", () => {
    const resourcePage = ROUTE_AUDIT_MATRIX.find(
      (entry) => entry.routePath === "/resources/:pathMatch(.*)*",
    );

    expect(resourcePage).toMatchObject({
      routePath: "/resources/:pathMatch(.*)*",
      route:
        "/resources/audit/resource-study-placeholder.pdf?sourceUrl=/audit-assets/resource-study-placeholder.pdf",
      component: "../views/ResourceStudyDetail.vue",
    });
    expect(resourcePage.sampleReason).toContain(
      "local deterministic PDF placeholder",
    );
    expect(resourcePage.route).not.toMatch(/demo|mp4|https?:\/\//);
  });

  it("documents redirect aliases and intentional NotFound outside the success-state matrix", () => {
    expect(ROUTE_AUDIT_EXCLUSIONS).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          routePath: "/teach",
          type: "redirect-alias",
          target: "/teach/overview",
        }),
        expect.objectContaining({
          routePath: "/admin",
          type: "redirect-alias",
          target: "/admin/dashboard",
        }),
        expect.objectContaining({
          routePath: "/admin/route-bridge",
          type: "redirect-alias",
          target: "/admin/integration",
        }),
        expect.objectContaining({
          routePath: "/:pathMatch(.*)*",
          type: "intentional-not-found",
        }),
      ]),
    );
  });

  it("shares one matrix instead of local hard-coded route arrays in audit scripts", () => {
    const auditScript = fs.readFileSync(
      scriptPath("audit-system-pages.mjs"),
      "utf8",
    );
    const responsiveScript = fs.readFileSync(
      scriptPath("responsive-audit.cjs"),
      "utf8",
    );
    const captureScript = fs.readFileSync(
      scriptPath("capture-fullpage-all-pages.cjs"),
      "utf8",
    );
    const playwrightConfig = fs.readFileSync(
      path.resolve(process.cwd(), "playwright.config.js"),
      "utf8",
    );

    expect(auditScript).toContain("require('./route-audit-matrix.cjs')");
    expect(auditScript).toContain("resource-study-placeholder\\.pdf");
    expect(responsiveScript).toContain('require("./route-audit-matrix.cjs")');
    expect(responsiveScript).toContain(
      'role.name !== "public" && metrics.finalUrl.includes("/login")',
    );
    expect(responsiveScript).toContain('process.env.AUDIT_CAPTURE_ALL === "1"');
    expect(responsiveScript).toContain("leftOverflowOffenders");
    expect(responsiveScript).toContain("brokenImages");
    expect(responsiveScript).toContain("networkErrors");
    expect(responsiveScript).toContain("requestGenerations");
    expect(responsiveScript).toContain("activeRouteGeneration += 1");
    expect(responsiveScript).toContain(
      "requestGenerations.get(request) !== activeRouteGeneration",
    );
    expect(responsiveScript).toContain("verifiedPdfViewerHandoffs.clear()");
    expect(responsiveScript).toContain("assertAuditRuntime");
    expect(responsiveScript).toContain("AbortSignal.timeout(5000)");
    expect(responsiveScript).toContain("frontend API proxy data probe failed");
    expect(responsiveScript).toContain('errorText === "net::ERR_ABORTED"');
    expect(responsiveScript).toContain("clippedTextOffenders");
    expect(responsiveScript).toContain("fixedDescendantOffenders");
    expect(responsiveScript).toContain("occludedInteractiveOffenders");
    expect(responsiveScript).toContain("controlTextOverflowOffenders");
    expect(responsiveScript).toContain("document.elementsFromPoint");
    expect(responsiveScript).toContain(`'[tabindex]:not([tabindex="-1"])'`);
    expect(responsiveScript).toContain("occludedTerminalInteractiveOffenders");
    expect(responsiveScript).toContain("window.scrollTo(0, target)");
    expect(responsiveScript).toContain("if (maxScroll > 0)");
    expect(responsiveScript).not.toContain("if (maxScroll > 220)");
    expect(responsiveScript).toContain(
      "scrolled-terminal-interactive-occlusion",
    );
    expect(responsiveScript).toContain('.locator("#nprogress")');
    expect(responsiveScript).toContain(
      '.waitFor({ state: "detached", timeout: 2000 })',
    );
    expect(captureScript).toContain("require('./route-audit-matrix.cjs')");
    expect(auditScript).not.toMatch(/const\s+pagesByRole\s*=\s*\{/);
    expect(responsiveScript).not.toMatch(
      /routes:\s*\[[\s\S]*?\/teach\/questions/,
    );
    expect(captureScript).not.toMatch(/const\s+PAGES\s*=\s*\[/);
    expect(playwrightConfig).toContain("crypto.randomBytes(4)");
    expect(playwrightConfig).toContain("Date.now()");
    expect(playwrightConfig).toContain(
      "path.join(os.tmpdir(), `xuexitong-playwright-${previewRunNumber}`)",
    );
    expect(playwrightConfig).toContain(
      "node scripts/playwright-web-server.cjs --out-dir",
    );
    expect(playwrightConfig).toContain("--run-id ${quotedPreviewRunId}");
    expect(playwrightConfig).toContain(
      'globalTeardown: "./tests/e2e/global-teardown.cjs"',
    );
    expect(playwrightConfig).toContain("reuseExistingServer: false");
  });

  it("keeps role buckets explicit for audit login/session setup", () => {
    const pagesByRole = getAuditPagesByRole("system");

    expect(
      Object.fromEntries(
        Object.entries(pagesByRole).map(([role, pages]) => [
          role,
          pages.length,
        ]),
      ),
    ).toEqual({
      public: 2,
      pending: 1,
      student: 20,
      teacher: 16,
      admin: 19,
    });
    expect(
      ROUTE_AUDIT_MATRIX.every(
        (entry) => entry.route && entry.routePath && entry.component,
      ),
    ).toBe(true);
    expect(matrixModule.ROLE_ACCOUNTS.pending).toMatchObject({
      synthetic: true,
      profile: expect.objectContaining({ role: "PENDING" }),
    });
  });

  it("sanitizes dynamic routes and query strings for Windows audit artifacts", () => {
    expect(
      toSafeAuditArtifactName(
        "/resources/audit/resource-study-placeholder.pdf?sourceUrl=/audit-assets/resource-study-placeholder.pdf",
      ),
    ).toBe(
      "resources-audit-resource-study-placeholder.pdf-sourceUrl-audit-assets-resource-study-placeholder.pdf",
    );
  });
});
