import { existsSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";

/**
 * Reads a Vue SFC together with its co-located modular assets:
 * - external `<style src="./...">` sheets
 * - child SFCs imported via `from "./<dir>/<Child>.vue"`
 * - co-located composables/helpers imported via `from "./<dir>/<module>"`
 */
export function readSfcBundle(fullPath, visited = new Set()) {
  const absPath = resolve(fullPath);
  if (visited.has(absPath) || !existsSync(absPath)) {
    return "";
  }
  visited.add(absPath);

  const content = readFileSync(absPath, "utf8");
  const baseDir = dirname(absPath);
  const parts = [content];

  for (const match of content.matchAll(
    /<style[^>]*\ssrc=["']([^"']+)["'][^>]*>/g,
  )) {
    const depPath = resolve(baseDir, match[1]);
    if (existsSync(depPath) && !visited.has(depPath)) {
      visited.add(depPath);
      parts.push(readFileSync(depPath, "utf8"));
    }
  }

  for (const match of content.matchAll(
    /(?:import|export)\s+[\s\S]*?\s+from\s+["'](\.\/[^"']+)["']/g,
  )) {
    const rawRel = match[1];
    const candidates = rawRel.endsWith(".vue") || rawRel.endsWith(".js")
      ? [resolve(baseDir, rawRel)]
      : [resolve(baseDir, `${rawRel}.js`), resolve(baseDir, `${rawRel}.vue`)];
    for (const candidate of candidates) {
      if (existsSync(candidate) && !visited.has(candidate)) {
        parts.push(readSfcBundle(candidate, visited));
        break;
      }
    }
  }

  return parts.join("\n");
}
