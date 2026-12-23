import { CanceledError } from "axios";
import http from "../api/http";

const isProtectedFile = (value) => {
  try {
    const parsed = new URL(String(value || ""), window.location.origin);
    return (
      parsed.origin === window.location.origin &&
      (parsed.pathname.startsWith("/files/") ||
        parsed.pathname.startsWith("/api/rag/figures/"))
    );
  } catch {
    return false;
  }
};

const isSameOriginRequest = (value) => {
  try {
    const parsed = new URL(String(value || ""), window.location.origin);
    return (
      parsed.origin === window.location.origin &&
      (parsed.pathname.startsWith("/files/") ||
        parsed.pathname.startsWith("/api/"))
    );
  } catch {
    return false;
  }
};

const readBlobText = (blob) => {
  if (typeof blob.text === "function") return blob.text();
  // FileReader also supports browsers (and jsdom) without Blob.text().
  return new Promise((resolve, reject) => {
    const reader = new globalThis.FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () =>
      reject(reader.error || new Error("Cannot read resource"));
    reader.onabort = () => reject(new CanceledError());
    reader.readAsText(blob);
  });
};

const rejectBlobError = async (response, signal) => {
  const throwIfAborted = () => {
    if (signal?.aborted) throw new CanceledError();
  };
  throwIfAborted();
  const blob = response.data;
  const type = response.headers?.["content-type"] || blob?.type || "";
  if (!/^application\/(?:[\w.-]+\+)?json(?:\s*;|$)/i.test(type)) return;
  const text = await readBlobText(blob);
  throwIfAborted();
  let payload;
  try {
    payload = JSON.parse(text);
  } catch {
    return; // An arbitrary JSON file is still a valid download.
  }
  // Reserve only the server's error envelope; a JSON file with a code field
  // alone (or with actual data/additional fields) must remain downloadable.
  if (
    payload &&
    !Array.isArray(payload) &&
    Number.isInteger(payload.code) &&
    payload.code >= 400 &&
    payload.code <= 599 &&
    typeof payload.msg === "string" &&
    payload.data === null &&
    Object.keys(payload).every((key) => ["code", "msg", "data"].includes(key))
  ) {
    const error = new Error(payload.msg);
    error.response = { ...response, data: payload, status: payload.code };
    throw error;
  }
};

export async function loadAuthenticatedBlob(url, { signal, timeout } = {}) {
  if (!url || !isSameOriginRequest(url)) {
    throw new Error("Only same-origin authenticated resources are supported");
  }
  const parsed = new URL(url, window.location.origin);
  const response = await http.get(`${parsed.pathname}${parsed.search}`, {
    // http strips /api/ from legacy callers; keep that prefix in the base.
    baseURL: parsed.pathname.startsWith("/api/") ? "/api" : "",
    responseType: "blob",
    silentHttpError: true,
    signal,
    timeout,
  });
  await rejectBlobError(response, signal);
  return response;
}

export async function loadProtectedAsset(url, options = {}) {
  const parsed = new URL(url, window.location.origin);
  if (!url || !["http:", "https:"].includes(parsed.protocol)) {
    throw new Error("Unsupported asset URL");
  }
  if (!isProtectedFile(url)) return { url: parsed.href, revoke: () => {} };
  const response = await loadAuthenticatedBlob(url, options);
  const objectUrl = URL.createObjectURL(response.data);
  return { url: objectUrl, revoke: () => URL.revokeObjectURL(objectUrl) };
}

export async function downloadAuthenticatedAsset(url, filename) {
  const response = await loadAuthenticatedBlob(url);
  const objectUrl = URL.createObjectURL(response.data);
  try {
    const link = document.createElement("a");
    link.href = objectUrl;
    if (filename) link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
  } finally {
    window.setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000);
  }
}

export async function openProtectedAsset(url) {
  // Reserve the tab during the click; opening after await triggers popup blockers.
  const opened = window.open("about:blank", "_blank");
  if (!opened) throw new Error("Popup blocked");
  opened.opener = null;
  let asset;
  try {
    asset = await loadProtectedAsset(url);
    if (opened.closed) {
      asset.revoke();
      return null;
    }
    opened.location.replace(asset.url);
    window.setTimeout(asset.revoke, 60_000);
    return opened;
  } catch (error) {
    asset?.revoke();
    opened.close();
    throw error;
  }
}
