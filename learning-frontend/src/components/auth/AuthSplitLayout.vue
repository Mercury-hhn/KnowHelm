<template>
  <div class="auth-split">
    <aside class="auth-split__aside">
      <div class="auth-split__aside-top">
        <div class="auth-brand">
          <span class="auth-brand__seal" aria-hidden="true">{{ sealText }}</span>
          <div class="auth-brand__copy">
            <strong class="auth-brand__name">{{ t("layout.brand.title") }}</strong>
            <span class="auth-brand__sub">{{ t("layout.brand.subtitle") }}</span>
          </div>
        </div>

        <h1 class="auth-aside__headline">
          <span class="sr-only">{{ headline }}</span>
          <span
            v-if="typewriter"
            class="auth-aside__headline-stage"
            aria-hidden="true"
          >
            <span class="auth-aside__headline-ghost">{{ headline }}</span>
            <span class="auth-aside__headline-live"
              >{{ displayedHeadline
              }}<span
                v-if="showCaret"
                class="auth-aside__caret"
                :class="{ 'is-fading': typingDone }"
            /></span>
          </span>
          <span v-else aria-hidden="true">{{ headline }}</span>
        </h1>
        <p class="auth-aside__lead">{{ lead }}</p>
      </div>

      <dl v-if="notes.length" class="auth-aside__notes">
        <div v-for="note in notes" :key="note.label" class="auth-aside__note">
          <dt>{{ note.label }}</dt>
          <dd>{{ note.detail }}</dd>
        </div>
      </dl>

      <slot name="aside-footer" />
    </aside>

    <main class="auth-split__main">
      <div class="auth-split__toolbar">
        <button
          type="button"
          class="auth-tool-btn"
          :aria-label="isDark ? t('common.theme.light') : t('common.theme.dark')"
          @click="toggleTheme"
        >
          <Sun v-if="isDark" :size="16" aria-hidden="true" />
          <Moon v-else :size="16" aria-hidden="true" />
          <span>{{ isDark ? t("common.theme.light") : t("common.theme.dark") }}</span>
        </button>

        <button
          type="button"
          class="auth-tool-btn"
          :aria-label="currentLocale === 'zh-CN' ? t('layout.locale.en') : t('layout.locale.zh')"
          @click="toggleLocale"
        >
          <span>{{ currentLocale === "zh-CN" ? "EN" : "中文" }}</span>
        </button>
      </div>

      <div class="auth-split__card">
        <slot />
      </div>
    </main>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Moon, Sun } from "lucide-vue-next";
import { useTheme } from "@/hooks/useTheme";
import { setLocale } from "@/i18n";

const props = defineProps({
  sealText: {
    type: String,
    default: "知",
  },
  kicker: {
    type: String,
    default: "",
  },
  headline: {
    type: String,
    required: true,
  },
  lead: {
    type: String,
    default: "",
  },
  notes: {
    type: Array,
    default: () => [],
  },
  typewriter: {
    type: Boolean,
    default: false,
  },
});

const { t, locale } = useI18n();
const { isDark, toggleTheme } = useTheme();
const currentLocale = computed(() => locale?.value || "zh-CN");

const displayedHeadline = ref(props.headline);
const showCaret = ref(false);
const typingDone = ref(true);
let typingTimer = null;
let fadeTimer = null;
let hideTimer = null;

const clearTypingTimers = () => {
  if (typingTimer) {
    window.clearInterval(typingTimer);
    typingTimer = null;
  }
  if (fadeTimer) {
    window.clearTimeout(fadeTimer);
    fadeTimer = null;
  }
  if (hideTimer) {
    window.clearTimeout(hideTimer);
    hideTimer = null;
  }
};

const prefersReducedMotion = () => {
  if (typeof window === "undefined" || typeof window.matchMedia !== "function") {
    return true;
  }
  return window.matchMedia("(prefers-reduced-motion: reduce)").matches;
};

const startTypewriter = () => {
  clearTypingTimers();
  const fullText = props.headline || "";
  if (!props.typewriter || !fullText || prefersReducedMotion()) {
    displayedHeadline.value = fullText;
    showCaret.value = false;
    typingDone.value = true;
    return;
  }

  const chars = Array.from(fullText);
  let index = 0;
  displayedHeadline.value = "";
  showCaret.value = true;
  typingDone.value = false;

  typingTimer = window.setInterval(() => {
    index += 1;
    displayedHeadline.value = chars.slice(0, index).join("");
    if (index >= chars.length) {
      window.clearInterval(typingTimer);
      typingTimer = null;
      fadeTimer = window.setTimeout(() => {
        typingDone.value = true;
        hideTimer = window.setTimeout(() => {
          showCaret.value = false;
        }, 320);
      }, 450);
    }
  }, 45);
};

watch(
  () => [props.headline, props.typewriter],
  () => {
    startTypewriter();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  clearTypingTimers();
});

const toggleLocale = async () => {
  const next = currentLocale.value === "zh-CN" ? "en-US" : "zh-CN";
  await setLocale(next);
  try {
    localStorage.setItem("locale", next);
  } catch {
    /* ignore storage errors */
  }
};
</script>

<style scoped>
.auth-split {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(340px, 44%) minmax(0, 1fr);
  background: var(--surface-base);
  color: var(--text-primary);
}

.auth-split__aside {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: var(--space-8);
  padding: clamp(32px, 5vw, 56px);
  background: var(--shell-sidebar-bg);
  border-right: 1px solid var(--shell-sidebar-border);
}

.auth-split__aside-top {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  max-width: 460px;
}

.auth-brand {
  display: inline-flex;
  align-items: center;
  gap: 12px;
}

.auth-brand__seal {
  width: 38px;
  height: 38px;
  border-radius: 6px;
  background: var(--color-seal);
  color: #ffffff;
  font-family: var(--font-serif);
  font-size: 1.25rem;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.auth-brand__copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.auth-brand__name {
  font-family: var(--font-serif);
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--text-primary);
}

.auth-brand__sub {
  font-size: var(--font-size-2xs);
  color: var(--text-tertiary);
  letter-spacing: 0.04em;
}

.auth-aside__kicker {
  margin: var(--space-4) 0 0;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  letter-spacing: 0.04em;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.auth-aside__headline {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.875rem;
  line-height: 1.3;
  font-weight: 600;
  color: var(--text-primary);
  text-wrap: balance;
}

.auth-aside__headline-stage {
  position: relative;
  display: inline-block;
  width: 100%;
}

.auth-aside__headline-ghost {
  visibility: hidden;
  display: block;
}

.auth-aside__headline-live {
  position: absolute;
  inset: 0;
  display: block;
}

.auth-aside__caret {
  display: inline-block;
  width: 2px;
  height: 0.92em;
  margin-left: 3px;
  vertical-align: -0.1em;
  border-radius: 1px;
  background: var(--color-seal);
  opacity: 0.85;
  transition: opacity 280ms var(--ease-out-quart);
}

.auth-aside__caret.is-fading {
  opacity: 0;
}

.auth-aside__lead {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: 1.7;
  color: var(--text-secondary);
  text-wrap: pretty;
}

.auth-aside__notes {
  margin: 0;
  padding-top: var(--space-6);
  border-top: 1px solid var(--border-default);
  display: grid;
  gap: var(--space-4);
  max-width: 460px;
}

.auth-aside__note {
  display: grid;
  gap: 4px;
}

.auth-aside__note dt {
  font-size: var(--font-size-xs);
  font-weight: 600;
  color: var(--text-primary);
}

.auth-aside__note dd {
  margin: 0;
  font-size: var(--font-size-xs);
  line-height: 1.55;
  color: var(--text-secondary);
}

.auth-split__main {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  position: relative;
  padding: clamp(24px, 4vw, 48px);
}

.auth-split__toolbar {
  position: absolute;
  top: 20px;
  right: 24px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.auth-tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 44px;
  padding: 0 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    border-color var(--transition-fast),
    color var(--transition-fast);
}

@media (hover: hover) and (pointer: fine) {
  .auth-tool-btn:hover {
    background: var(--surface-2);
    border-color: var(--border-strong);
    color: var(--text-primary);
  }
}

.auth-tool-btn:focus-visible {
  outline: 2px solid var(--border-focus);
  outline-offset: 2px;
}

.auth-split__card {
  width: 100%;
  max-width: 440px;
  padding: 28px 32px;
  border-radius: var(--radius-card);
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  box-shadow: none;
}

@media (max-width: 900px) {
  .auth-split {
    grid-template-columns: 1fr;
  }

  .auth-split__aside {
    padding: 24px 20px;
    border-right: none;
    border-bottom: 1px solid var(--shell-sidebar-border);
    gap: var(--space-4);
  }

  .auth-aside__notes {
    display: none;
  }

  .auth-split__main {
    padding: 64px 16px 32px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .auth-tool-btn {
    transition: none;
  }
}
</style>
