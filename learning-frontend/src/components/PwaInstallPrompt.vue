<template>
  <Transition name="slide-up">
    <div
      v-if="showPrompt"
      class="pwa-install-prompt"
      :inert="mobileNavigationOpen ? '' : undefined"
      :aria-hidden="mobileNavigationOpen ? 'true' : undefined"
    >
      <div class="prompt-content">
        <div class="prompt-icon" aria-hidden="true">
          <Smartphone :size="32" />
        </div>
        <div class="prompt-text">
          <h4>{{ t("sharedComponents.pwa.title") }}</h4>
          <p>{{ t("sharedComponents.pwa.description") }}</p>
        </div>
        <div class="prompt-actions">
          <button type="button" class="btn-install" @click="install">
            {{ t("sharedComponents.pwa.install") }}
          </button>
          <button type="button" class="btn-dismiss" @click="dismiss">
            {{ t("sharedComponents.pwa.later") }}
          </button>
        </div>
      </div>
    </div>
  </Transition>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { Smartphone } from "lucide-vue-next";
import { mobileNavigationOpen } from "./shell/shellOverlayState";

const showPrompt = ref(false);
const { t } = useI18n();
let deferredPrompt = null;

const install = async () => {
  if (!deferredPrompt) return;

  deferredPrompt.prompt();
  await deferredPrompt.userChoice;

  deferredPrompt = null;
  showPrompt.value = false;
};

const dismiss = () => {
  showPrompt.value = false;
  localStorage.setItem("pwa-prompt-dismissed", Date.now().toString());
};

const shouldShowPrompt = () => {
  const dismissed = localStorage.getItem("pwa-prompt-dismissed");
  if (!dismissed) return true;

  const dismissedTime = parseInt(dismissed, 10);
  const oneDayMs = 24 * 60 * 60 * 1000;
  return Date.now() - dismissedTime > oneDayMs;
};

let showTimer = null;

const handleBeforeInstallPrompt = (event) => {
  event.preventDefault();
  deferredPrompt = event;

  if (shouldShowPrompt()) {
    showTimer = window.setTimeout(() => {
      showPrompt.value = true;
    }, 3000);
  }
};

const handleAppInstalled = () => {
  showPrompt.value = false;
  deferredPrompt = null;
};

onMounted(() => {
  window.addEventListener("beforeinstallprompt", handleBeforeInstallPrompt);
  window.addEventListener("appinstalled", handleAppInstalled);
});

onBeforeUnmount(() => {
  if (showTimer != null) {
    window.clearTimeout(showTimer);
    showTimer = null;
  }
  window.removeEventListener("beforeinstallprompt", handleBeforeInstallPrompt);
  window.removeEventListener("appinstalled", handleAppInstalled);
});
</script>

<style scoped>
.pwa-install-prompt {
  position: fixed;
  bottom: max(24px, env(safe-area-inset-bottom));
  left: 50%;
  transform: translateX(-50%);
  z-index: var(--z-popover);
  width: calc(100% - 32px);
  max-width: 420px;
}

.prompt-content {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 20px;
  background: var(--color-surface);
  border-radius: 16px;
  box-shadow: var(--shadow-lg);
}

.prompt-icon {
  font-size: 36px;
  flex-shrink: 0;
}

.prompt-text {
  flex: 1;
  min-width: 0;
}

.prompt-text h4 {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.prompt-text p {
  margin: 0;
  font-size: 13px;
  color: var(--color-text-muted);
}

.prompt-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.btn-install {
  min-height: 44px;
  padding: 10px 20px;
  background: var(--gradient-primary);
  color: white;
  border: none;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: transform var(--motion-duration-quick) var(--ease-out-quart);
}

.btn-install:hover {
  transform: translateY(-1px);
}

.btn-install:active {
  transform: scale(0.96);
}

.btn-dismiss {
  min-height: 44px;
  padding: 10px 16px;
  background: var(--color-bg-muted);
  color: var(--color-text-secondary);
  border: none;
  border-radius: 10px;
  font-size: 14px;
  cursor: pointer;
}

.btn-dismiss:hover {
  background: var(--color-surface-hover);
}

.slide-up-enter-active {
  transition:
    opacity var(--transition-slow) var(--ease-out-quint),
    transform var(--transition-slow) var(--ease-out-quint);
}

.slide-up-leave-active {
  transition:
    opacity var(--transition-fast) var(--ease-out-quart),
    transform var(--transition-fast) var(--ease-out-quart);
}

.slide-up-enter-from,
.slide-up-leave-to {
  opacity: 0;
  transform: translateX(-50%) translateY(100%);
}

@media (prefers-reduced-motion: reduce) {
  .btn-install {
    transition:
      transform var(--motion-duration-quick) var(--ease-out-quart),
      background-color var(--motion-duration-quick) var(--ease-out-quart),
      color var(--motion-duration-quick) var(--ease-out-quart);
  }

  .slide-up-enter-active,
  .slide-up-leave-active {
    transition:
      opacity var(--motion-duration-quick) var(--ease-out-quart),
      transform var(--motion-duration-quick) var(--ease-out-quart);
  }

  .slide-up-enter-from,
  .slide-up-leave-to {
    transform: translateX(-50%);
  }
}

@media (max-width: 480px) {
  .pwa-install-prompt {
    bottom: calc(100px + env(safe-area-inset-bottom));
  }

  .prompt-content {
    flex-wrap: wrap;
    justify-content: center;
    text-align: center;
  }

  .prompt-text {
    width: 100%;
  }
}
</style>
