import http from "./http";

export function searchWorkspace(query, config = {}) {
  return http.get("/api/search", {
    ...config,
    params: { q: query, limit: 5 },
    timeout: 15000,
    silentHttpError: true,
  });
}
