// Imported by generated sw.js. Purge the old shared runtime caches on upgrade.
// Do not remove Workbox precaches, fonts, or other applications' caches.
globalThis.addEventListener("activate", (event) => {
  event.waitUntil(
    Promise.all(
      [
        "api-courses-cache",
        "uploaded-files-cache",
        "image-cache",
        "media-cache",
      ].map((name) => globalThis.caches.delete(name)),
    ),
  );
});
