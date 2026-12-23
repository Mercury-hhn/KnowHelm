import { onBeforeUnmount, onMounted, ref, unref, watch, computed } from "vue";
import http from "../api/http";
import { translate as t } from "../i18n";
import notify from "../utils/notify";

const DEFAULT_INTERVAL = 60_000;
const DEFAULT_IDLE_TIMEOUT = 5 * 60_000;
const MIN_HEARTBEAT_GAP = 20_000;
const TERMINAL_STATUSES = new Set(["TIMEOUT", "COMPLETED", "CANCELLED"]);

/**
 * 学习会话上报 Hook：在进入课程/资源页面时自动采集学习时长，并定时心跳。
 *
 * @param {Object} options
 * @param {number|Ref<number|null>} [options.courseId]
 * @param {number|Ref<number|null>} [options.sectionId]
 * @param {number|Ref<number|null>} [options.resourceId]
 * @param {string|Ref<string>} [options.source] - 会话来源标识
 * @param {number|Ref<number>} [options.heartbeatInterval] - 心跳间隔（毫秒）
 * @param {boolean|Ref<boolean>} [options.enabled] - 是否启用采集
 */
export function useStudySession(options = {}) {
  const durationSeconds = ref(null);
  const sessionId = ref(null);
  const status = ref(null);
  const activeContext = ref(null);
  const heartbeatTimer = ref(null);
  const paused = ref(false);
  const idleTimer = ref(null);
  const lastHeartbeatAt = ref(0);
  const lastInteractionAt = ref(Date.now());
  let disposed = false;
  let contextVersion = 0;
  let operationQueue = Promise.resolve();
  let heartbeatQueued = false;
  let desiredPaused = false;

  // Keep pause/resume/finish ordered even when visibility and enabled change together.
  const enqueue = (operation) => {
    const pending = operationQueue.then(operation);
    operationQueue = pending.catch((error) => {
      console.warn("[StudySession] Operation failed", error);
    });
    return pending;
  };

  const enabled = computed(() => {
    const value = options.enabled;
    if (value === undefined) return true;
    return Boolean(unref(value));
  });

  const heartbeatInterval = computed(() => {
    const value = options.heartbeatInterval;
    const resolved = value == null ? DEFAULT_INTERVAL : Number(unref(value));
    return Number.isFinite(resolved) && resolved > 5_000
      ? Math.min(resolved, DEFAULT_INTERVAL)
      : DEFAULT_INTERVAL;
  });

  const idleTimeout = computed(() => {
    const value = options.idleTimeout;
    const resolved =
      value == null ? DEFAULT_IDLE_TIMEOUT : Number(unref(value));
    return Number.isFinite(resolved) && resolved >= 60_000
      ? resolved
      : DEFAULT_IDLE_TIMEOUT;
  });

  const pauseOnDisable = computed(() => {
    const value = options.pauseOnDisable;
    if (value === undefined) return false;
    return Boolean(unref(value));
  });

  const autoPauseOnBlur = computed(() => {
    const value = options.autoPauseOnBlur;
    if (value === undefined) return false;
    return Boolean(unref(value));
  });

  const resolvedContext = computed(() => ({
    courseId: normalizeId(options.courseId),
    sectionId: normalizeId(options.sectionId),
    resourceId: normalizeId(options.resourceId),
    source: normalizeSource(options.source),
    accountScope: unref(options.accountScope) ?? null,
  }));

  const canCollect = () =>
    !disposed &&
    enabled.value &&
    !desiredPaused &&
    !(autoPauseOnBlur.value && document.visibilityState === "hidden") &&
    sessionId.value &&
    !paused.value;

  const stopCollection = () => {
    desiredPaused = true;
    clearHeartbeat();
    clearIdleTimer();
    removeActivityListeners();
  };

  const clearSession = (nextStatus = null) => {
    status.value = nextStatus;
    sessionId.value = null;
    activeContext.value = null;
    paused.value = false;
    clearHeartbeat();
    clearIdleTimer();
    removeActivityListeners();
    lastHeartbeatAt.value = 0;
  };

  const monitorSession = () => {
    if (!canCollect()) return;
    registerActivityListeners();
    resetIdleTimer();
    startHeartbeat();
  };

  const applyStatus = (response) => {
    if (Number.isFinite(response.durationSeconds))
      durationSeconds.value = Math.max(0, response.durationSeconds);
    if (TERMINAL_STATUSES.has(response.status)) {
      clearSession(response.status);
      return;
    }
    if (!["ACTIVE", "PAUSED"].includes(response.status)) {
      throw new Error("Study session response is missing a valid status");
    }
    paused.value = response.status === "PAUSED";
    status.value = response.status;
    if (paused.value) {
      clearHeartbeat();
      clearIdleTimer();
    }
  };

  const startInternal = async (context, version) => {
    clearHeartbeat();
    status.value = "STARTING";
    try {
      const payload = {
        courseId: context.courseId,
        sectionId: context.sectionId,
        resourceId: context.resourceId,
        source: context.source,
      };
      const { data } = await http.post("/api/study-sessions", payload);
      const response = data?.data || {};
      const startedId = response.sessionId ?? response.id ?? null;
      if (disposed || version !== contextVersion) {
        // A request cannot be recalled after the server created its session.
        // Close the abandoned session before starting the next context.
        if (
          startedId &&
          context.accountScope === resolvedContext.value.accountScope &&
          !TERMINAL_STATUSES.has(response.status)
        ) {
          await http.put(`/api/study-sessions/${startedId}/finish`, {
            status: "CANCELLED",
          });
        }
        return;
      }
      sessionId.value = startedId;
      activeContext.value = context;
      applyStatus(response);
      if (sessionId.value) {
        lastHeartbeatAt.value = Date.now();
        lastInteractionAt.value = Date.now();
        monitorSession();
      }
    } catch (error) {
      console.error("[StudySession] Failed to start session", error);
      if (disposed || version !== contextVersion) return;
      notify.warning(t("studySession.collectionUnavailable"));
      clearSession("ERROR");
    }
  };

  const sameAccount = (scope) => scope === resolvedContext.value.accountScope;

  const heartbeatInternal = () => {
    if (heartbeatQueued || !canCollect()) return;
    heartbeatQueued = true;
    return enqueue(async () => {
      if (!canCollect()) return;
      const operationScope = resolvedContext.value.accountScope;
      try {
        const { data } = await http.put(
          `/api/study-sessions/${sessionId.value}/heartbeat`,
          {},
        );
        if (!sameAccount(operationScope)) return;
        applyStatus(data?.data || {});
        if (sessionId.value) lastHeartbeatAt.value = Date.now();
      } catch (error) {
        console.warn("[StudySession] Heartbeat failed", error);
      }
    }).finally(() => {
      heartbeatQueued = false;
    });
  };

  const pauseCurrent = async () => {
    stopCollection();
    if (
      disposed ||
      !sessionId.value ||
      paused.value ||
      status.value === "FINISH_FAILED"
    ) {
      return;
    }
    clearHeartbeat();
    clearIdleTimer();
    const operationScope = resolvedContext.value.accountScope;
    try {
      const { data } = await http.put(
        `/api/study-sessions/${sessionId.value}/pause`,
        {},
      );
      if (!sameAccount(operationScope)) return;
      applyStatus(data?.data || {});
      if (status.value === "ACTIVE") status.value = "PAUSE_FAILED";
    } catch (error) {
      if (!sameAccount(operationScope)) return;
      console.warn("[StudySession] Failed to pause session", error);
      status.value = "PAUSE_FAILED";
    }
  };

  const resumeCurrent = async () => {
    if (
      disposed ||
      !enabled.value ||
      !sessionId.value ||
      (autoPauseOnBlur.value && document.visibilityState === "hidden")
    ) {
      return;
    }
    desiredPaused = false;
    status.value = "RESUMING";
    const operationScope = resolvedContext.value.accountScope;
    try {
      const { data } = await http.put(
        `/api/study-sessions/${sessionId.value}/resume`,
        {},
      );
      if (!sameAccount(operationScope)) return;
      applyStatus(data?.data || {});
      lastHeartbeatAt.value = Date.now();
      lastInteractionAt.value = Date.now();
      monitorSession();
    } catch (error) {
      if (!sameAccount(operationScope)) return;
      console.warn("[StudySession] Failed to resume session", error);
      stopCollection();
      status.value = "PAUSE_FAILED";
    }
  };

  const finishCurrent = async (requestedStatus, detach = false) => {
    if (!sessionId.value) {
      return;
    }
    clearHeartbeat();
    clearIdleTimer();
    status.value = "FINISHING";
    const operationScope = resolvedContext.value.accountScope;
    try {
      const { data } = await http.put(
        `/api/study-sessions/${sessionId.value}/finish`,
        { status: requestedStatus },
      );
      if (!sameAccount(operationScope)) return;
      applyStatus(data?.data || {});
      if (!TERMINAL_STATUSES.has(status.value)) status.value = "FINISH_FAILED";
    } catch (error) {
      if (!sameAccount(operationScope)) return;
      console.warn("[StudySession] Failed to finish session", error);
      status.value = "FINISH_FAILED";
    } finally {
      if (sameAccount(operationScope)) {
        if (detach || disposed) clearSession(status.value);
        else monitorSession();
      }
    }
  };

  const pauseInternal = () => {
    stopCollection();
    return enqueue(pauseCurrent);
  };
  const resumeInternal = () =>
    enqueue(async () => {
      if (disposed || !enabled.value) return;
      desiredPaused = false;
      if (!sessionId.value && isValidContext(resolvedContext.value)) {
        await startInternal(resolvedContext.value, contextVersion);
      } else {
        await resumeCurrent();
      }
    });
  const finishInternal = (status = "COMPLETED") => {
    contextVersion += 1;
    stopCollection();
    return enqueue(() => finishCurrent(status));
  };

  const startHeartbeat = () => {
    if (!canCollect()) return;
    clearHeartbeat();
    heartbeatTimer.value = window.setInterval(
      heartbeatInternal,
      heartbeatInterval.value,
    );
  };

  const clearHeartbeat = () => {
    if (heartbeatTimer.value) {
      window.clearInterval(heartbeatTimer.value);
      heartbeatTimer.value = null;
    }
  };

  const resetIdleTimer = () => {
    clearIdleTimer();
    if (!canCollect()) return;
    idleTimer.value = window.setTimeout(() => {
      finishInternal("TIMEOUT");
    }, idleTimeout.value);
  };

  const clearIdleTimer = () => {
    if (idleTimer.value) {
      window.clearTimeout(idleTimer.value);
      idleTimer.value = null;
    }
  };

  const handleActivity = () => {
    if (!canCollect()) {
      return;
    }
    lastInteractionAt.value = Date.now();
    resetIdleTimer();
    const sinceHeartbeat = Date.now() - lastHeartbeatAt.value;
    if (
      sinceHeartbeat >= Math.max(MIN_HEARTBEAT_GAP, heartbeatInterval.value / 2)
    ) {
      heartbeatInternal();
    }
  };

  const registerActivityListeners = () => {
    const targets = [document, window];
    const events = ["mousemove", "keydown", "click", "touchstart", "scroll"];
    events.forEach((event) => {
      targets.forEach((target) =>
        target?.addEventListener?.(event, handleActivity, { passive: true }),
      );
    });
  };

  const removeActivityListeners = () => {
    const targets = [document, window];
    const events = ["mousemove", "keydown", "click", "touchstart", "scroll"];
    events.forEach((event) => {
      targets.forEach((target) =>
        target?.removeEventListener?.(event, handleActivity),
      );
    });
  };

  const handleVisibilityChange = async () => {
    if (autoPauseOnBlur.value) {
      if (document.visibilityState === "hidden") {
        await pauseInternal();
      } else if (enabled.value) {
        await enqueue(resumeCurrent);
      }
      return;
    }
    if (document.visibilityState === "hidden") {
      clearIdleTimer();
      await heartbeatInternal();
    } else {
      lastInteractionAt.value = Date.now();
      resetIdleTimer();
      if (!heartbeatTimer.value) {
        startHeartbeat();
      }
    }
  };

  const handleWindowBlur = async () => {
    if (autoPauseOnBlur.value) {
      await pauseInternal();
      return;
    }
    if (!sessionId.value) {
      return;
    }
    const now = Date.now();
    const inactiveFor = now - lastInteractionAt.value;
    if (inactiveFor >= idleTimeout.value) {
      await finishInternal("TIMEOUT");
    } else {
      await heartbeatInternal();
    }
  };

  const handleWindowFocus = async () => {
    if (!autoPauseOnBlur.value || !enabled.value) {
      return;
    }
    await enqueue(resumeCurrent);
  };

  const handleBeforeUnload = async () => {
    await finishInternal("TIMEOUT");
  };

  const contextChanged = (next, prev) => {
    if (!prev) return true;
    return ["courseId", "sectionId", "resourceId", "source"].some(
      (key) => next[key] !== prev[key],
    );
  };

  watch(
    [resolvedContext, enabled],
    ([context, isEnabled]) => {
      if (
        activeContext.value &&
        context.accountScope !== activeContext.value.accountScope
      ) {
        stopCollection();
        clearSession("CANCELLED");
        durationSeconds.value = null;
      }
      const version = ++contextVersion;
      if (!isEnabled || !isValidContext(context)) stopCollection();
      enqueue(async () => {
        if (disposed || version !== contextVersion) return;
        if (sessionId.value && contextChanged(context, activeContext.value)) {
          await finishCurrent("COMPLETED", true);
          durationSeconds.value = null;
        }
        if (disposed || version !== contextVersion) return;
        if (!isValidContext(context) || !isEnabled) {
          if (isValidContext(context) && pauseOnDisable.value) {
            await pauseCurrent();
          } else {
            await finishCurrent("COMPLETED", true);
          }
          return;
        }
        if (!sessionId.value) {
          desiredPaused = false;
          await startInternal(context, version);
        } else if (paused.value || desiredPaused) {
          await resumeCurrent();
        } else {
          monitorSession();
        }
      });
    },
    { immediate: true, flush: "sync" },
  );

  onMounted(() => {
    document.addEventListener("visibilitychange", handleVisibilityChange);
    window.addEventListener("blur", handleWindowBlur);
    window.addEventListener("focus", handleWindowFocus);
    window.addEventListener("beforeunload", handleBeforeUnload);
  });

  onBeforeUnmount(async () => {
    disposed = true;
    contextVersion += 1;
    clearHeartbeat();
    clearIdleTimer();
    removeActivityListeners();
    document.removeEventListener("visibilitychange", handleVisibilityChange);
    window.removeEventListener("blur", handleWindowBlur);
    window.removeEventListener("focus", handleWindowFocus);
    window.removeEventListener("beforeunload", handleBeforeUnload);
    await finishInternal("COMPLETED");
  });

  return {
    durationSeconds,
    sessionId,
    status,
    paused,
    pauseSession: pauseInternal,
    resumeSession: resumeInternal,
    finishSession: finishInternal,
  };
}

function normalizeId(value) {
  const resolved = value == null ? null : Number(unref(value));
  return Number.isFinite(resolved) && resolved > 0 ? resolved : null;
}

function normalizeSource(source) {
  const resolved = source == null ? null : String(unref(source)).trim();
  return (resolved || "course").slice(0, 50);
}

function isValidContext(context) {
  return Boolean(context.courseId || context.sectionId || context.resourceId);
}
