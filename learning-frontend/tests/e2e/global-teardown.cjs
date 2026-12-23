const fs = require("node:fs");
const path = require("node:path");
const { setTimeout: wait } = require("node:timers/promises");

const processExists = (pid) => {
  try {
    process.kill(pid, 0);
    return true;
  } catch (error) {
    if (error?.code === "ESRCH") return false;
    throw error;
  }
};

module.exports = async () => {
  const pidFile = process.env.PLAYWRIGHT_SERVER_PID_FILE;
  const expectedRunId = process.env.PLAYWRIGHT_RUN_ID;
  const expectedOutDir = process.env.PLAYWRIGHT_RESOLVED_OUT_DIR;
  if (!pidFile || !fs.existsSync(pidFile)) return;
  let metadata;
  try {
    metadata = JSON.parse(fs.readFileSync(pidFile, "utf8"));
  } catch {
    console.warn(
      "Playwright server pid metadata is unreadable; refusing to kill",
    );
    return;
  }
  const belongsToCurrentRun =
    metadata.runId === expectedRunId &&
    expectedOutDir &&
    metadata.outDir === path.resolve(expectedOutDir) &&
    Number.isFinite(metadata.startedAt) &&
    metadata.startedAt <= Date.now() + 60_000 &&
    metadata.startedAt >= Date.now() - 6 * 60 * 60 * 1000;
  if (!belongsToCurrentRun) {
    console.warn(
      "Playwright server pid metadata does not belong to this run; refusing to kill",
    );
    return;
  }
  const pid = Number(metadata.pid);
  if (!Number.isInteger(pid) || pid <= 0) {
    fs.rmSync(pidFile, { force: true });
    return;
  }

  try {
    process.kill(pid, "SIGTERM");
  } catch (error) {
    if (error?.code !== "ESRCH") throw error;
  }

  for (let attempt = 0; attempt < 20 && processExists(pid); attempt += 1) {
    await wait(100);
  }
  if (processExists(pid)) process.kill(pid, "SIGKILL");
  fs.rmSync(pidFile, { force: true });
};
