<template>
  <section class="search-box" @keydown="handleNavigation">
    <label class="search-label" :for="inputId">{{
      t("globalSearch.label")
    }}</label>
    <div class="search-field">
      <Search :size="20" aria-hidden="true" />
      <input
        :id="inputId"
        ref="inputRef"
        v-model="inputValue"
        type="search"
        :placeholder="t('globalSearch.placeholder')"
        :aria-describedby="`${inputId}-status`"
        autocomplete="off"
        maxlength="100"
        @compositionstart="startComposition"
        @compositionend="endComposition"
        @keydown.enter="handleEnter"
        @keydown.down="handleDown"
      />
      <button
        v-if="modelValue"
        type="button"
        class="clear-search"
        :aria-label="t('globalSearch.clear')"
        @click="clear"
      >
        <X :size="18" aria-hidden="true" />
      </button>
    </div>
    <p
      :id="`${inputId}-status`"
      class="search-status"
      role="status"
      aria-live="polite"
    >
      {{ statusText }}
    </p>
    <div v-if="error" class="search-error">
      <p>{{ error }}</p>
      <button type="button" class="retry-search" @click="emit('search')">
        {{ t("common.retry") }}
      </button>
    </div>
    <div
      v-else-if="!loading && results.length"
      ref="resultsRef"
      class="search-results"
    >
      <section v-for="group in groups" :key="group.type" class="search-group">
        <h3>{{ t(`globalSearch.categories.${group.type}`) }}</h3>
        <ul>
          <li
            v-for="result in group.items"
            :key="`${result.type}:${result.id}`"
          >
            <router-link
              class="search-result"
              :to="result.link"
              @click="emit('select', result)"
            >
              <component
                :is="icons[result.type]"
                :size="20"
                aria-hidden="true"
                class="result-icon"
              />
              <span class="result-copy">
                <strong>{{ result.title }}</strong>
                <span v-if="result.description">{{ result.description }}</span>
              </span>
              <ArrowUpRight
                :size="16"
                aria-hidden="true"
                class="result-arrow"
              />
            </router-link>
          </li>
        </ul>
      </section>
    </div>
    <p class="search-hint">{{ t("globalSearch.hint") }}</p>
  </section>
</template>

<script setup>
import { computed, ref } from "vue";
import { useI18n } from "vue-i18n";
import {
  ArrowUpRight,
  BookmarkCheck,
  BookOpen,
  Bot,
  ClipboardList,
  MessageCircle,
  Search,
  X,
} from "lucide-vue-next";

const props = defineProps({
  modelValue: { type: String, default: "" },
  results: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  error: { type: String, default: "" },
  inputId: { type: String, default: "global-search-input" },
});
const emit = defineEmits([
  "update:modelValue",
  "search",
  "select",
  "composition-change",
]);
const composing = ref(false);
const inputValue = computed({
  get: () => props.modelValue,
  set: (value) => emit("update:modelValue", value),
});
const { t } = useI18n();
const inputRef = ref(null),
  resultsRef = ref(null);
const icons = {
  course: BookOpen,
  assignment: ClipboardList,
  discussion: MessageCircle,
  assistant_session: Bot,
  saved_asset: BookmarkCheck,
};
const groups = computed(() =>
  Object.keys(icons)
    .map((type) => ({
      type,
      items: props.results.filter((result) => result.type === type),
    }))
    .filter((group) => group.items.length),
);
const statusText = computed(() => {
  if (composing.value) return t("globalSearch.initial");
  if (!props.modelValue.trim()) return t("globalSearch.initial");
  if (props.loading) return t("globalSearch.loading");
  if (props.error) return t("globalSearch.failed");
  return props.results.length
    ? t("globalSearch.count", { count: props.results.length })
    : t("globalSearch.empty");
});
const links = () => [
  ...(resultsRef.value?.querySelectorAll("a.search-result") || []),
];
function focusResult(index) {
  links()[index]?.focus();
}
function startComposition() {
  composing.value = true;
  emit("composition-change", true);
}
function endComposition() {
  composing.value = false;
  emit("composition-change", false);
}
function handleEnter(event) {
  if (event.isComposing || composing.value) return;
  event.preventDefault();
  if (!props.loading && props.results.length) links()[0]?.click();
  else emit("search");
}
function handleDown(event) {
  if (event.isComposing || composing.value) return;
  event.preventDefault();
  focusResult(0);
}
function handleNavigation(event) {
  if (
    event.target === inputRef.value ||
    !["ArrowDown", "ArrowUp"].includes(event.key)
  )
    return;
  const items = links(),
    index = items.indexOf(event.target);
  if (index < 0) return;
  event.preventDefault();
  if (event.key === "ArrowUp" && index === 0) inputRef.value?.focus();
  else
    items[
      Math.max(
        0,
        Math.min(
          items.length - 1,
          index + (event.key === "ArrowDown" ? 1 : -1),
        ),
      )
    ]?.focus();
}
function clear() {
  emit("update:modelValue", "");
  inputRef.value?.focus();
}
defineExpose({ focus: () => inputRef.value?.focus() });
</script>

<style scoped>
.search-box {
  color: var(--color-text-1);
  font-size: 1rem;
  min-width: 0;
}
.search-label {
  display: block;
  margin-bottom: 0.5rem;
  font-size: 0.875rem;
  font-weight: 600;
}
.search-field {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  min-height: 48px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  background: var(--color-surface-2);
  padding-left: 0.75rem;
}
.search-field:focus-within {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}
.search-field > svg {
  color: var(--color-text-2);
  flex: none;
}
.search-field input {
  width: 100%;
  min-width: 0;
  min-height: 48px;
  border: 0;
  outline: none;
  padding: 0.5rem 0;
  font: inherit;
  color: inherit;
  background: transparent;
  box-shadow: none;
}
.search-field input::-webkit-search-cancel-button {
  display: none;
}
.clear-search {
  width: 44px;
  height: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  border: 0;
  background: transparent;
  color: var(--color-text-2);
  cursor: pointer;
}
.search-status,
.search-hint {
  color: var(--color-text-2);
  font-size: 0.875rem;
  line-height: 1.6;
  margin: 0.875rem 0;
  overflow-wrap: anywhere;
}
.search-hint {
  border-top: 1px solid var(--color-border);
  padding-top: 0.75rem;
  margin-bottom: 0;
}
.search-error {
  padding: 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
}
.search-error p {
  margin: 0 0 0.5rem;
}
.retry-search {
  min-height: 44px;
  padding: 0.5rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2);
  background: var(--color-surface-2);
  color: inherit;
  font: inherit;
  cursor: pointer;
}
.search-results {
  max-height: min(48dvh, 28rem);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 3px;
  margin: -3px;
}
.search-group + .search-group {
  margin-top: 1rem;
}
.search-group h3 {
  font-size: 0.8125rem;
  color: var(--color-text-2);
  margin: 0 0 0.375rem;
  font-weight: 600;
}
.search-group ul {
  list-style: none;
  padding: 0;
  margin: 0;
}
.search-result {
  display: flex;
  gap: 0.75rem;
  align-items: flex-start;
  min-height: 44px;
  padding: 0.75rem 0.5rem;
  color: inherit;
  text-decoration: none;
  border-radius: var(--radius-2);
  transition: background-color var(--duration-fast) var(--ease-out-quad);
}
.search-result:hover {
  background: var(--color-surface-2);
}
.search-result:focus-visible,
.clear-search:focus-visible,
.retry-search:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 1px;
}
.result-icon,
.result-arrow {
  flex: none;
  margin-top: 0.2rem;
  color: var(--color-text-2);
}
.result-copy {
  flex: 1;
  min-width: 0;
  line-height: 1.5;
  overflow-wrap: anywhere;
}
.result-copy strong {
  display: block;
  font-size: 1rem;
  font-weight: 600;
}
.result-copy > span {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 0.875rem;
  color: var(--color-text-2);
  margin-top: 0.2rem;
}
@media (prefers-reduced-motion: reduce) {
  .search-result {
    transition: none;
  }
}
</style>
