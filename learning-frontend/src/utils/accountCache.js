// Legacy runtime caches can contain account-specific API responses and uploads.
// Keep static precaches and unrelated applications' caches intact.
export const SENSITIVE_CACHE_NAMES = [
  "api-courses-cache",
  "uploaded-files-cache",
  "image-cache",
  "media-cache",
];

export const clearSensitiveCaches = async () => {
  if (typeof globalThis.caches === "undefined") return;
  const results = await Promise.allSettled(
    SENSITIVE_CACHE_NAMES.map((name) => globalThis.caches.delete(name)),
  );
  if (results.some((result) => result.status === "rejected")) {
    throw new Error("Account cache cleanup was incomplete");
  }
};
