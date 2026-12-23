const RESOURCE_ID_ONLY_PATH = /^\/?resources\/\d+\/?$/i;

const toPositiveValue = (value) => {
  const numeric = Number(value);
  return Number.isFinite(numeric) && numeric > 0 ? value : null;
};

const normalizeBrowserOrigin = (browserOrigin) => {
  if (browserOrigin) {
    return String(browserOrigin).replace(/\/+$/, "");
  }
  if (typeof window !== "undefined" && window.location?.origin) {
    return window.location.origin;
  }
  return "";
};

export function resolveEvidenceSourcePath(sourceUrl, browserOrigin) {
  const raw = String(sourceUrl || "").trim();
  if (!raw || raw.startsWith("//")) {
    return "";
  }

  const origin = normalizeBrowserOrigin(browserOrigin);
  try {
    const url = new URL(raw, origin || "http://localhost");
    if (origin && url.origin !== origin) {
      return "";
    }
    if (!raw.startsWith("/") && !/^[a-z][a-z\d+.-]*:/i.test(raw)) {
      return "";
    }
    const pathname = decodeURIComponent(url.pathname || "").replace(/^\/+/, "");
    if (!pathname || RESOURCE_ID_ONLY_PATH.test(pathname)) {
      return "";
    }
    return pathname;
  } catch {
    return "";
  }
}

export function buildEvidenceNavigationTarget(
  item,
  fallbackCourseId,
  options = {},
) {
  const sourceUrl = String(item?.sourceUrl || item?.url || "").trim();
  const sourcePath = resolveEvidenceSourcePath(
    sourceUrl,
    options.browserOrigin,
  );
  const courseId =
    toPositiveValue(item?.courseId) || toPositiveValue(fallbackCourseId);
  const sectionId = toPositiveValue(item?.sectionId);
  const resourceId = toPositiveValue(item?.resourceId);

  if (sourcePath) {
    return {
      path: `/resources/${sourcePath}`,
      query: {
        sourceUrl,
        ...(courseId ? { courseId } : {}),
        ...(sectionId ? { section: sectionId } : {}),
        ...(resourceId ? { resourceId } : {}),
      },
    };
  }

  if (courseId) {
    return {
      path: `/course/${courseId}`,
      query: {
        ...(sectionId ? { section: sectionId } : {}),
        ...(resourceId ? { resourceId } : {}),
      },
    };
  }

  return null;
}
