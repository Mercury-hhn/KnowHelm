const EVENT_QUEUE_KEY = "__learningAnalytics__";

const ensureQueue = () => {
  if (typeof window === "undefined") {
    return [];
  }
  if (!Array.isArray(window[EVENT_QUEUE_KEY])) {
    window[EVENT_QUEUE_KEY] = [];
  }
  return window[EVENT_QUEUE_KEY];
};

/**
 * 轻量埋点工具：在浏览器内维护一个事件队列，便于后续统一上报。
 * 通过在 `window.__learningAnalytics__` 上挂载数组，既避免了多次导入时的重复
 * 初始化，也能在调试时读取已记录的事件。
 */
export const trackEvent = (event, payload = {}) => {
  if (!event) {
    return;
  }
  try {
    const queue = ensureQueue();
    const entry = {
      event,
      payload,
      timestamp: new Date().toISOString(),
    };
    queue.push(entry);
    if (
      typeof process !== "undefined" &&
      process.env &&
      process.env.NODE_ENV !== "production"
    ) {
      // eslint-disable-next-line no-console
      console.info("[analytics]", event, payload);
    }
  } catch (error) {
    // eslint-disable-next-line no-console
    console.warn("[analytics] trackEvent failed", error);
  }
};

export const getTrackedEvents = () => {
  try {
    const queue = ensureQueue();
    return Array.isArray(queue) ? [...queue] : [];
  } catch (error) {
    return [];
  }
};

export default {
  trackEvent,
  getTrackedEvents,
};
