/**
 * 触摸手势 Hook。
 *
 * - 先以移动端常见手势为主：滑动（四向）、捏合缩放（pinch）
 * - 兼容原有能力：长按、双击
 * - 支持 elementRef 变更时自动重新绑定
 */

import { ref, onMounted, onUnmounted, watch } from "vue";

const DEFAULT_OPTIONS = {
  swipeThreshold: 50, // px
  swipeTimeout: 300, // ms
  longPressDelay: 500, // ms
  doubleTapDelay: 300, // ms
  preventScroll: false, // 是否阻止滚动（需要 passive: false）
};

const getDistance = (touch1, touch2) => {
  const dx = touch1.clientX - touch2.clientX;
  const dy = touch1.clientY - touch2.clientY;
  return Math.sqrt(dx * dx + dy * dy);
};

export function useGestures(elementRef, callbacks = {}, options = {}) {
  const config = { ...DEFAULT_OPTIONS, ...(options || {}) };

  const isTouching = ref(false);
  const isPinching = ref(false);

  const startX = ref(0);
  const startY = ref(0);
  const startTime = ref(0);
  const initialPinchDistance = ref(0);

  let longPressTimer = null;
  let lastTapTime = 0;

  const clearLongPress = () => {
    if (longPressTimer) {
      clearTimeout(longPressTimer);
      longPressTimer = null;
    }
  };

  const handleTouchStart = (e) => {
    const touches = e?.touches;
    if (!touches || !touches.length) {
      return;
    }

    isTouching.value = true;
    startTime.value = Date.now();

    // 始终记录第一根手指，便于后续滑动/双击判断
    startX.value = touches[0].clientX;
    startY.value = touches[0].clientY;

    // 捏合缩放：两指起手
    if (touches.length >= 2 && typeof callbacks?.onPinch === "function") {
      isPinching.value = true;
      initialPinchDistance.value = getDistance(touches[0], touches[1]);
      clearLongPress();
      return;
    }

    isPinching.value = false;
    initialPinchDistance.value = 0;

    // 长按
    clearLongPress();
    if (typeof callbacks?.onLongPress === "function") {
      longPressTimer = setTimeout(() => {
        if (isTouching.value && !isPinching.value) {
          callbacks.onLongPress(e);
        }
      }, config.longPressDelay);
    }
  };

  const handleTouchMove = (e) => {
    if (!isTouching.value) {
      return;
    }

    const touches = e?.touches;
    if (!touches || !touches.length) {
      return;
    }

    // 捏合缩放
    if (
      touches.length >= 2 &&
      isPinching.value &&
      initialPinchDistance.value > 0 &&
      typeof callbacks?.onPinch === "function"
    ) {
      const currentDistance = getDistance(touches[0], touches[1]);
      const scale = currentDistance / initialPinchDistance.value;
      callbacks.onPinch(e, scale);
      if (config.preventScroll) {
        e.preventDefault();
      }
      return;
    }

    // 单指移动：若明显移动则取消长按
    const touch = touches[0];
    const deltaX = touch.clientX - startX.value;
    const deltaY = touch.clientY - startY.value;
    if (Math.abs(deltaX) > 10 || Math.abs(deltaY) > 10) {
      clearLongPress();
    }

    if (config.preventScroll) {
      e.preventDefault();
    }
  };

  const handleTouchEnd = (e) => {
    if (!isTouching.value) {
      return;
    }

    clearLongPress();
    isTouching.value = false;

    // 如果正在捏合，结束时只做状态复位
    if (isPinching.value) {
      isPinching.value = false;
      initialPinchDistance.value = 0;
      return;
    }

    const touch = e?.changedTouches?.[0];
    if (!touch) {
      return;
    }

    const deltaX = touch.clientX - startX.value;
    const deltaY = touch.clientY - startY.value;
    const deltaTime = Date.now() - startTime.value;

    // 滑动
    if (deltaTime < config.swipeTimeout) {
      if (Math.abs(deltaX) > config.swipeThreshold) {
        if (deltaX > 0 && typeof callbacks?.onSwipeRight === "function") {
          callbacks.onSwipeRight(e, deltaX);
        } else if (deltaX < 0 && typeof callbacks?.onSwipeLeft === "function") {
          callbacks.onSwipeLeft(e, Math.abs(deltaX));
        }
      }

      if (Math.abs(deltaY) > config.swipeThreshold) {
        if (deltaY > 0 && typeof callbacks?.onSwipeDown === "function") {
          callbacks.onSwipeDown(e, deltaY);
        } else if (deltaY < 0 && typeof callbacks?.onSwipeUp === "function") {
          callbacks.onSwipeUp(e, Math.abs(deltaY));
        }
      }
    }

    // 双击
    if (typeof callbacks?.onDoubleTap === "function") {
      const now = Date.now();
      if (now - lastTapTime < config.doubleTapDelay) {
        callbacks.onDoubleTap(e);
        lastTapTime = 0;
      } else {
        lastTapTime = now;
      }
    }
  };

  const handleTouchCancel = () => {
    clearLongPress();
    isTouching.value = false;
    isPinching.value = false;
    initialPinchDistance.value = 0;
  };

  const attach = (el) => {
    if (!el) {
      return;
    }
    const passiveMove = !config.preventScroll;
    el.addEventListener("touchstart", handleTouchStart, {
      passive: passiveMove,
    });
    el.addEventListener("touchmove", handleTouchMove, { passive: passiveMove });
    el.addEventListener("touchend", handleTouchEnd, { passive: true });
    el.addEventListener("touchcancel", handleTouchCancel, { passive: true });
  };

  const detach = (el) => {
    if (!el) {
      return;
    }
    el.removeEventListener("touchstart", handleTouchStart);
    el.removeEventListener("touchmove", handleTouchMove);
    el.removeEventListener("touchend", handleTouchEnd);
    el.removeEventListener("touchcancel", handleTouchCancel);
    clearLongPress();
  };

  onMounted(() => {
    if (elementRef?.value) {
      attach(elementRef.value);
    }
  });

  onUnmounted(() => {
    if (elementRef?.value) {
      detach(elementRef.value);
    }
  });

  watch(
    () => elementRef?.value,
    (newEl, oldEl) => {
      if (oldEl) {
        detach(oldEl);
      }
      if (newEl) {
        attach(newEl);
      }
    },
  );

  return {
    isTouching,
    isPinching,
    attach,
    detach,
  };
}

/**
 * 下拉刷新 Hook。
 */
export function usePullToRefresh(options = {}) {
  const { onRefresh = async () => {}, threshold = 80, maxPull = 150 } = options;

  const isPulling = ref(false);
  const isRefreshing = ref(false);
  const pullDistance = ref(0);

  let startY = 0;
  let element = null;

  const handleTouchStart = (e) => {
    if (typeof window === "undefined") {
      return;
    }
    if (window.scrollY === 0 && !isRefreshing.value) {
      startY = e.touches[0].clientY;
      isPulling.value = true;
    }
  };

  const handleTouchMove = (e) => {
    if (typeof window === "undefined") {
      return;
    }
    if (!isPulling.value || isRefreshing.value) {
      return;
    }

    const currentY = e.touches[0].clientY;
    const delta = currentY - startY;

    if (delta > 0 && window.scrollY === 0) {
      pullDistance.value = Math.min(delta * 0.5, maxPull);
      if (pullDistance.value > 10) {
        e.preventDefault();
      }
    }
  };

  const handleTouchEnd = async () => {
    if (!isPulling.value) {
      return;
    }

    if (pullDistance.value >= threshold) {
      isRefreshing.value = true;
      try {
        await onRefresh();
      } finally {
        isRefreshing.value = false;
      }
    }

    isPulling.value = false;
    pullDistance.value = 0;
  };

  onMounted(() => {
    if (typeof document === "undefined") {
      return;
    }
    element = document.body;
    element.addEventListener("touchstart", handleTouchStart, { passive: true });
    element.addEventListener("touchmove", handleTouchMove, { passive: false });
    element.addEventListener("touchend", handleTouchEnd, { passive: true });
  });

  onUnmounted(() => {
    if (!element) {
      return;
    }
    element.removeEventListener("touchstart", handleTouchStart);
    element.removeEventListener("touchmove", handleTouchMove);
    element.removeEventListener("touchend", handleTouchEnd);
  });

  return {
    isPulling,
    isRefreshing,
    pullDistance,
  };
}

export default useGestures;
