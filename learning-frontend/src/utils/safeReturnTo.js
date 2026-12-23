// A return target stays inside this router, including after decoding by a browser.
export const resolveSafeReturnTo = (value) => {
  const target = Array.isArray(value) ? value[0] : value;
  if (typeof target !== "string" || target !== target.trim()) return "";
  let decoded = target;
  for (let i = 0; i < 4; i++) {
    if (
      !decoded.startsWith("/") ||
      decoded.startsWith("//") ||
      /[\\\s]/.test(decoded) ||
      [...decoded].some(
        (character) =>
          character.charCodeAt(0) < 32 || character.charCodeAt(0) === 127,
      ) ||
      /%2f|%5c/i.test(decoded)
    )
      return "";
    const path = new URL(decoded, "https://internal.invalid").pathname
      .replace(/\/+$/, "")
      .toLowerCase();
    if (["/login", "/forgot-password", "/onboarding"].includes(path)) return "";
    try {
      const next = decodeURIComponent(decoded);
      if (next === decoded) return target;
      decoded = next;
    } catch {
      return "";
    }
  }
  return "";
};
