/**
 * 图片懒加载指令
 * 使用 Intersection Observer API 实现图片懒加载
 *
 * 用法：在真实图片或背景容器上绑定 v-lazy，并为图片提供语义化替代文本。
 */

const defaultOptions = {
  root: null,
  rootMargin: "50px",
  threshold: 0.1,
};

// 占位图 (1x1 透明 PNG base64)
const PLACEHOLDER =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

// 加载中动画样式
const LOADING_CLASS = "v-lazy-loading";
const LOADED_CLASS = "v-lazy-loaded";
const ERROR_CLASS = "v-lazy-error";

/**
 * 创建 Intersection Observer
 */
function createObserver(callback, options = defaultOptions) {
  if (typeof window.IntersectionObserver !== "function") {
    // 回退: 直接加载所有图片
    return null;
  }
  return new window.IntersectionObserver(callback, options);
}

/**
 * 加载图片
 */
function loadImage(el, src, isBackground = false) {
  const img = new Image();

  img.onload = () => {
    if (isBackground) {
      el.style.backgroundImage = `url('${src}')`;
    } else {
      el.src = src;
    }
    el.classList.remove(LOADING_CLASS);
    el.classList.add(LOADED_CLASS);
  };

  img.onerror = () => {
    el.classList.remove(LOADING_CLASS);
    el.classList.add(ERROR_CLASS);
    console.warn("[v-lazy] Failed to load image:", src);
  };

  el.classList.add(LOADING_CLASS);
  img.src = src;
}

/**
 * Observer 回调
 */
function handleIntersection(entries, observer) {
  entries.forEach((entry) => {
    if (entry.isIntersecting) {
      const el = entry.target;
      const src = el._lazySrc;
      const isBackground = el._lazyIsBackground === true;

      if (src) {
        loadImage(el, src, isBackground);
      }

      observer.unobserve(el);
    }
  });
}

// 全局 Observer 实例
let observer = null;

export const lazyLoad = {
  mounted(el, binding) {
    const src = binding.value;

    if (!src) {
      return;
    }

    // 存储真实图片 URL
    el._lazySrc = src;
    el._lazyIsBackground = binding.arg === "bg";

    // 如果不是背景图，设置占位图
    if (binding.arg !== "bg" && el.tagName === "IMG") {
      el.src = PLACEHOLDER;
    }

    // 创建或复用 Observer
    if (!observer) {
      observer = createObserver((entries) => {
        handleIntersection(entries, observer);
      });
    }

    if (observer) {
      observer.observe(el);
    } else {
      // 回退: 直接加载
      loadImage(el, src, binding.arg === "bg");
    }
  },

  updated(el, binding) {
    if (binding.value !== binding.oldValue) {
      el._lazySrc = binding.value;
      el._lazyIsBackground = binding.arg === "bg";

      // 如果已经加载过，直接更新
      if (el.classList.contains(LOADED_CLASS)) {
        if (binding.arg === "bg") {
          el.style.backgroundImage = `url('${binding.value}')`;
        } else {
          el.src = binding.value;
        }
      }
    }
  },

  unmounted(el) {
    if (observer) {
      observer.unobserve(el);
    }
    delete el._lazySrc;
    delete el._lazyIsBackground;
  },
};

/**
 * 全局 CSS 样式
 * 需要在应用中引入此样式
 */
export const lazyLoadStyles = `
.v-lazy-loading {
  opacity: 0.5;
  transition: opacity var(--motion-duration-standard) var(--ease-out-quart);
}

.v-lazy-loaded {
  opacity: 1;
  animation: fadeIn var(--motion-duration-standard) var(--ease-out-quart);
}

.v-lazy-error {
  opacity: 0.3;
}

@media (prefers-reduced-motion: reduce) {
  .v-lazy-loading {
    transition-duration: var(--motion-duration-quick);
  }

  .v-lazy-loaded {
    animation: none;
  }
}

@keyframes fadeIn {
  from { opacity: 0; }
  to { opacity: 1; }
}
`;

export default lazyLoad;
