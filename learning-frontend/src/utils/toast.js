import { createApp, h } from "vue";
import {
  CheckCircle2,
  AlertCircle,
  Info,
  AlertTriangle,
  X,
} from "lucide-vue-next";

const ToastComponent = {
  name: "Toast",
  props: {
    message: String,
    type: {
      type: String,
      default: "info",
      validator: (value) => ["success", "error", "warning", "info"].includes(value),
    },
    duration: {
      type: Number,
      default: 3000,
    },
    onClose: Function,
  },
  data() {
    return {
      visible: false,
    };
  },
  mounted() {
    this.visible = true;
    if (this.duration > 0) {
      setTimeout(() => {
        this.close();
      }, this.duration);
    }
  },
  methods: {
    close() {
      this.visible = false;
      setTimeout(() => {
        this.onClose?.();
      }, 300);
    },
  },
  render() {
    const iconMap = {
      success: CheckCircle2,
      error: AlertCircle,
      warning: AlertTriangle,
      info: Info,
    };

    const Icon = iconMap[this.type];

    return h(
      "div",
      {
        class: ["toast", `toast--${this.type}`, { "toast--visible": this.visible }],
        role: "alert",
        "aria-live": "polite",
      },
      [
        h(
          "div",
          { class: "toast-icon" },
          h(Icon, { size: 20, strokeWidth: 2 })
        ),
        h("div", { class: "toast-message" }, this.message),
        h(
          "button",
          {
            class: "toast-close",
            onClick: () => this.close(),
            "aria-label": "关闭",
          },
          h(X, { size: 16 })
        ),
      ]
    );
  },
};

const containerStyle = `
  .toast-container {
    position: fixed;
    top: 20px;
    right: 20px;
    z-index: 9999;
    display: flex;
    flex-direction: column;
    gap: 12px;
    pointer-events: none;
  }

  .toast {
    display: flex;
    align-items: center;
    gap: 12px;
    min-width: 320px;
    max-width: 420px;
    padding: 16px 20px;
    border-radius: 12px;
    background: var(--color-surface-1, #0a0d12);
    border: 1px solid var(--color-border, rgba(226, 232, 240, 0.1));
    box-shadow: 0 10px 15px -3px rgba(0, 0, 0, 0.3),
                0 4px 6px -4px rgba(0, 0, 0, 0.3);
    color: var(--color-text-1, #e2e8f0);
    opacity: 0;
    transform: translateX(100%);
    transition: background-color 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94), border-color 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94), color 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94), opacity 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94), transform 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94), box-shadow 0.3s cubic-bezier(0.25, 0.46, 0.45, 0.94);
    pointer-events: auto;
  }

  .toast--visible {
    opacity: 1;
    transform: translateX(0);
  }

  .toast-icon {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  .toast--success .toast-icon {
    color: #6ee7b7;
  }

  .toast--error .toast-icon {
    color: #f87171;
  }

  .toast--warning .toast-icon {
    color: #fbbf24;
  }

  .toast--info .toast-icon {
    color: #38bdf8;
  }

  .toast-message {
    flex: 1;
    font-size: 14px;
    line-height: 1.5;
    font-weight: 500;
  }

  .toast-close {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    justify-content: center;
    width: 24px;
    height: 24px;
    border: none;
    background: transparent;
    color: var(--color-text-3, #94a3b8);
    cursor: pointer;
    border-radius: 6px;
    transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease, opacity 0.15s ease, transform 0.15s ease, box-shadow 0.15s ease;
  }

  .toast-close:hover {
    background: var(--color-surface-3, #161d2b);
    color: var(--color-text-1, #e2e8f0);
  }

  @media (max-width: 640px) {
    .toast-container {
      top: 12px;
      right: 12px;
      left: 12px;
    }

    .toast {
      min-width: auto;
      max-width: none;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .toast {
      transition: opacity 0.15s linear;
    }

    .toast--visible {
      transform: none;
    }
  }
`;

class ToastManager {
  constructor() {
    this.container = null;
    this.instances = [];
    this.init();
  }

  init() {
    if (typeof document === "undefined") return;

    // Add styles
    if (!document.getElementById("toast-styles")) {
      const style = document.createElement("style");
      style.id = "toast-styles";
      style.textContent = containerStyle;
      document.head.appendChild(style);
    }

    // Create container
    this.container = document.createElement("div");
    this.container.className = "toast-container";
    document.body.appendChild(this.container);
  }

  show(options) {
    const { message, type = "info", duration = 3000 } = options;

    const wrapper = document.createElement("div");
    this.container.appendChild(wrapper);

    const instance = createApp(ToastComponent, {
      message,
      type,
      duration,
      onClose: () => {
        this.remove(instance, wrapper);
      },
    });

    instance.mount(wrapper);
    this.instances.push({ instance, wrapper });

    return instance;
  }

  remove(instance, wrapper) {
    instance.unmount();
    wrapper.remove();
    this.instances = this.instances.filter((item) => item.instance !== instance);
  }

  clear() {
    this.instances.forEach(({ instance, wrapper }) => {
      this.remove(instance, wrapper);
    });
  }
}

const toastManager = new ToastManager();

export const toast = {
  success(message, duration) {
    return toastManager.show({ message, type: "success", duration });
  },
  error(message, duration) {
    return toastManager.show({ message, type: "error", duration });
  },
  warning(message, duration) {
    return toastManager.show({ message, type: "warning", duration });
  },
  info(message, duration) {
    return toastManager.show({ message, type: "info", duration });
  },
  clear() {
    toastManager.clear();
  },
};

export default toast;
