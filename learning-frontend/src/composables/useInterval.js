import { onBeforeUnmount, ref } from 'vue';

/**
 * 可自动清理的定时器Hook
 * @param {Function} callback - 定时执行的回调函数
 * @param {Number} delay - 延迟时间（毫秒）
 * @returns {Object} { start, stop, isActive }
 */
export function useInterval(callback, delay) {
  const timerId = ref(null);
  const isActive = ref(false);

  const start = () => {
    if (!timerId.value) {
      timerId.value = setInterval(callback, delay);
      isActive.value = true;
    }
  };

  const stop = () => {
    if (timerId.value) {
      clearInterval(timerId.value);
      timerId.value = null;
      isActive.value = false;
    }
  };

  // 组件卸载时自动清理
  onBeforeUnmount(stop);

  return { start, stop, isActive };
}

/**
 * 可自动清理的延时器Hook
 * @param {Function} callback - 延时执行的回调函数
 * @param {Number} delay - 延迟时间（毫秒）
 * @returns {Object} { start, cancel }
 */
export function useTimeout(callback, delay) {
  const timerId = ref(null);

  const start = () => {
    cancel(); // 取消之前的定时器
    timerId.value = setTimeout(() => {
      callback();
      timerId.value = null;
    }, delay);
  };

  const cancel = () => {
    if (timerId.value) {
      clearTimeout(timerId.value);
      timerId.value = null;
    }
  };

  // 组件卸载时自动清理
  onBeforeUnmount(cancel);

  return { start, cancel };
}
