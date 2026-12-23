export function parsePreviewCandidateUrl(candidateUrl, browserOrigin) {
  if (!candidateUrl || !browserOrigin) {
    return null;
  }
  try {
    return new URL(candidateUrl, browserOrigin);
  } catch {
    return null;
  }
}

export function shouldAttachPreviewAuthorization(
  candidateUrl,
  backendOrigin,
  browserOrigin,
) {
  const parsed = parsePreviewCandidateUrl(candidateUrl, browserOrigin);
  if (!parsed || !parsed.pathname.startsWith("/files/")) {
    return false;
  }
  const trustedOrigins = new Set([browserOrigin]);
  const parsedBackend = parsePreviewCandidateUrl(backendOrigin, browserOrigin);
  if (parsedBackend) {
    trustedOrigins.add(parsedBackend.origin);
  }
  return trustedOrigins.has(parsed.origin);
}

export function buildPreviewProbeHeaders(
  candidateUrl,
  token,
  backendOrigin,
  browserOrigin,
) {
  const headers = {};
  if (
    token &&
    shouldAttachPreviewAuthorization(candidateUrl, backendOrigin, browserOrigin)
  ) {
    headers.Authorization = `Bearer ${token}`;
  }
  return headers;
}

export function isPreviewContentTypeCompatible(contentType, resourceKind) {
  const normalized = String(contentType || "").toLowerCase();
  if (!normalized) {
    return true;
  }
  if (
    normalized.includes("text/html") ||
    normalized.includes("application/json")
  ) {
    return false;
  }
  if (resourceKind === "video") {
    return normalized.startsWith("video/");
  }
  if (resourceKind === "pdf") {
    return normalized.includes("pdf");
  }
  return true;
}

export function isResolvablePreviewSourceUrl(sourceUrl, browserOrigin = "") {
  const raw = String(sourceUrl || "").trim();
  if (!raw || raw.startsWith("//")) {
    return false;
  }
  try {
    const origin =
      browserOrigin ||
      (typeof window !== "undefined" ? window.location?.origin : "") ||
      "http://localhost";
    const url = new URL(raw, origin);
    if (browserOrigin && url.origin !== origin.replace(/\/+$/, "")) {
      return false;
    }
    const pathname = decodeURIComponent(url.pathname || "");
    return Boolean(pathname) && !/^\/resources\/\d+\/?$/i.test(pathname);
  } catch {
    return false;
  }
}

export function buildPreviewCandidates({
  sourceUrl,
  encodedPath,
  backendOrigin,
  browserOrigin = "",
}) {
  const trustedSourceUrl = isResolvablePreviewSourceUrl(
    sourceUrl,
    browserOrigin,
  )
    ? sourceUrl
    : "";
  return [
    trustedSourceUrl,
    `/files/${encodedPath}`,
    `/files/resources/${encodedPath}`,
    `${backendOrigin}/files/${encodedPath}`,
    `${backendOrigin}/files/resources/${encodedPath}`,
  ].filter(Boolean);
}

export function createPreviewRequestGate() {
  let sequence = 0;
  let controller = null;

  return {
    begin() {
      sequence += 1;
      if (controller) {
        controller.abort();
      }
      const AbortControllerCtor = globalThis.AbortController;
      controller = AbortControllerCtor
        ? new AbortControllerCtor()
        : {
            signal: { aborted: false },
            abort() {
              this.signal.aborted = true;
            },
          };
      return {
        sequence,
        signal: controller.signal,
      };
    },
    isCurrent(request) {
      return (
        Boolean(request) &&
        request.sequence === sequence &&
        !request.signal?.aborted
      );
    },
    abort() {
      sequence += 1;
      if (controller) {
        controller.abort();
        controller = null;
      }
    },
  };
}
