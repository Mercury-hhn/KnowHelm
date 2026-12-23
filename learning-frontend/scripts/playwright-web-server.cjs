const fs = require("node:fs");
const path = require("node:path");

const readArgument = (name) => {
  const index = process.argv.indexOf(name);
  return index >= 0 ? process.argv[index + 1] : "";
};

const root = path.resolve(__dirname, "..");
const outDir = readArgument("--out-dir");
const port = Number(readArgument("--port"));
const pidFile = readArgument("--pid-file");
const runId = readArgument("--run-id");

if (!outDir || !pidFile || !runId || !Number.isInteger(port) || port <= 0) {
  throw new Error(
    "playwright web server requires --out-dir, --port, --pid-file, and --run-id",
  );
}

let previewServer = null;
let stopping = false;

const removePidFile = () => {
  try {
    fs.rmSync(pidFile, { force: true });
  } catch {
    // The exact temporary pid file is best-effort cleanup only.
  }
};

const stop = (exitCode = 0) => {
  if (stopping) return;
  stopping = true;
  const httpServer = previewServer?.httpServer;
  if (!httpServer?.listening) {
    removePidFile();
    process.exit(exitCode);
    return;
  }
  const forceExit = setTimeout(() => process.exit(exitCode), 2000);
  httpServer.close(() => {
    clearTimeout(forceExit);
    removePidFile();
    process.exit(exitCode);
  });
  httpServer.closeAllConnections?.();
};

for (const signal of ["SIGINT", "SIGTERM", "SIGHUP"]) {
  process.on(signal, () => stop(0));
}
process.on("disconnect", () => stop(0));
process.on("exit", removePidFile);

const start = async () => {
  const { build, preview } = await import("vite");
  await build({
    root,
    build: { outDir, emptyOutDir: true },
  });
  fs.mkdirSync(path.dirname(pidFile), { recursive: true });
  fs.writeFileSync(
    pidFile,
    JSON.stringify({
      pid: process.pid,
      runId,
      outDir: path.resolve(outDir),
      startedAt: Date.now(),
    }),
    "utf8",
  );
  previewServer = await preview({
    root,
    build: { outDir },
    preview: {
      host: "127.0.0.1",
      port,
      strictPort: true,
    },
  });
  previewServer.httpServer.once("close", () => {
    removePidFile();
    process.exit(0);
  });
};

start().catch((error) => {
  console.error(error);
  stop(1);
});
