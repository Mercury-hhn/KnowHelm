import { onBeforeUnmount, onMounted } from 'vue';

/**
 * 可自动清理的事件监听器Hook
 * @param {EventTarget} target - 事件目标（window, document, element等）
 * @param {String} event - 事件名称
 * @param {Function} handler - 事件处理函数
 * @param {Object} options - 事件选项
 */
export function useEventListener(target, event, handler, options = {}) {
  let cleanup = null;

  onMounted(() => {
    const element = typeof target === 'function' ? target() : target;
    if (element) {
      element.addEventListener(event, handler, options);
      cleanup = () => element.removeEventListener(event, handler, options);
    }
  });

  onBeforeUnmount(() => {
    if (cleanup) {
      cleanup();
      cleanup = null;
    }
  });
}

/**
 * 多个事件监听器的批量管理
 * @param {Array} listeners - 监听器配置数组 [{target, event, handler, options}]
 */
export function useEventListeners(listeners) {
  const cleanups = [];

  onMounted(() => {
    listeners.forEach(({ target, event, handler, options = {} }) => {
      const element = typeof target === 'function' ? target() : target;
      if (element) {
        element.addEventListener(event, handler, options);
        cleanups.push(() => element.removeEventListener(event, handler, options));
      }
    });
  });

  onBeforeUnmount(() => {
    cleanups.forEach(cleanup => cleanup());
    cleanups.length = 0;
  });
}
