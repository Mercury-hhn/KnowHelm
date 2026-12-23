// Reconstructed 2026-09-24 after accidental deletion; not a byte-identical recovery.
import { describe, expect, it } from "vitest";
import {
  buildPreviewCandidates,
  buildPreviewProbeHeaders,
  createPreviewRequestGate,
  isResolvablePreviewSourceUrl,
  isPreviewContentTypeCompatible,
  shouldAttachPreviewAuthorization,
} from "./ResourceStudyDetail.vue";

const browserOrigin = "http://localhost:5173";
const backendOrigin = "http://localhost:8080";

describe("resource preview recovery regression", () => {
  it("keeps the four legacy file candidates and no fabricated API endpoint", () => {
    expect(
      buildPreviewCandidates({
        sourceUrl: "",
        encodedPath: "courseware/intro.pdf",
        backendOrigin,
        browserOrigin,
      }),
    ).toEqual([
      "/files/courseware/intro.pdf",
      "/files/resources/courseware/intro.pdf",
      `${backendOrigin}/files/courseware/intro.pdf`,
      `${backendOrigin}/files/resources/courseware/intro.pdf`,
    ]);
  });

  it("prioritizes a same-origin source without growing the candidate list recursively", () => {
    const candidates = buildPreviewCandidates({
      sourceUrl: "/audit-assets/lesson.pdf",
      encodedPath: "lesson.pdf",
      backendOrigin,
      browserOrigin,
    });
    expect(candidates).toHaveLength(5);
    expect(candidates[0]).toBe("/audit-assets/lesson.pdf");
  });

  it("rejects external, protocol-relative and malformed source URLs", () => {
    for (const source of [
      "https://attacker.example/files/a.pdf",
      "//attacker.example/a.pdf",
      "http://[",
      "/files/%ZZ.pdf",
      "",
    ]) {
      expect(isResolvablePreviewSourceUrl(source, browserOrigin)).toBe(false);
    }
  });

  it("rejects numeric resource routes as file sources", () => {
    expect(isResolvablePreviewSourceUrl("/resources/42", browserOrigin)).toBe(
      false,
    );
    expect(isResolvablePreviewSourceUrl("/resources/42/", browserOrigin)).toBe(
      false,
    );
    expect(
      isResolvablePreviewSourceUrl("/files/lesson.pdf", browserOrigin),
    ).toBe(true);
  });

  it("does not forward a bearer token outside trusted file paths", () => {
    for (const candidate of [
      "https://attacker.example/files/a.pdf",
      "//attacker.example/files/a.pdf",
      `${backendOrigin}/api/resources/a.pdf`,
      "/resources/42",
    ]) {
      expect(
        shouldAttachPreviewAuthorization(
          candidate,
          backendOrigin,
          browserOrigin,
        ),
      ).toBe(false);
      expect(
        buildPreviewProbeHeaders(
          candidate,
          "test-token",
          backendOrigin,
          browserOrigin,
        ),
      ).toEqual({});
    }
  });

  it("attaches a token only to trusted file candidates and omits empty tokens", () => {
    for (const candidate of ["/files/a.pdf", `${backendOrigin}/files/a.pdf`]) {
      expect(
        buildPreviewProbeHeaders(
          candidate,
          "test-token",
          backendOrigin,
          browserOrigin,
        ),
      ).toEqual({ Authorization: "Bearer test-token" });
      expect(
        buildPreviewProbeHeaders(candidate, "", backendOrigin, browserOrigin),
      ).toEqual({});
    }
  });

  it("rejects HTML and JSON error bodies as successful previews", () => {
    for (const type of ["text/html; charset=utf-8", "application/json"]) {
      for (const kind of ["video", "pdf", "default"])
        expect(isPreviewContentTypeCompatible(type, kind)).toBe(false);
    }
    expect(isPreviewContentTypeCompatible("video/mp4", "video")).toBe(true);
    expect(isPreviewContentTypeCompatible("application/pdf", "pdf")).toBe(true);
    expect(isPreviewContentTypeCompatible("application/pdf", "video")).toBe(
      false,
    );
    expect(isPreviewContentTypeCompatible("video/mp4", "pdf")).toBe(false);
  });

  it("invalidates late results from an earlier resource and from unmount", () => {
    const gate = createPreviewRequestGate();
    const first = gate.begin();
    const second = gate.begin();
    expect(first.signal.aborted).toBe(true);
    expect(gate.isCurrent(first)).toBe(false);
    expect(gate.isCurrent(second)).toBe(true);
    gate.abort();
    expect(second.signal.aborted).toBe(true);
    expect(gate.isCurrent(second)).toBe(false);
    expect(gate.isCurrent(null)).toBe(false);
  });
});
