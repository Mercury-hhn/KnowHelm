<template>
  <section
    class="student-course-context"
    :class="{ 'student-course-context--compact': compact }"
  >
    <div class="student-course-context__copy">
      <div class="student-course-context__copy-head">
        <div class="student-course-context__heading">
          <component :is="headingTag" class="student-course-context__title">
            {{ title }}
          </component>
        </div>
        <span v-if="courseLabel" class="student-course-context__badge">
          {{ courseLabel }}
        </span>
      </div>
      <p v-if="description" class="student-course-context__description">
        {{ description }}
      </p>
    </div>

    <div class="student-course-context__body">
      <div class="student-course-context__course">
        <div class="student-course-context__course-copy">
          <strong class="student-course-context__name">{{ courseName }}</strong>
          <span v-if="courseHint" class="student-course-context__hint">{{
            courseHint
          }}</span>
        </div>
      </div>

      <div class="student-course-context__actions">
        <router-link
          v-if="primaryTo"
          :to="primaryTo"
          class="student-course-context__action student-course-context__action--primary"
        >
          {{ primaryLabel }}
        </router-link>
        <router-link
          v-if="secondaryTo"
          :to="secondaryTo"
          class="student-course-context__action student-course-context__action--secondary"
        >
          {{ secondaryLabel }}
        </router-link>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import type { RouteLocationRaw } from "vue-router";

interface Props {
  eyebrow?: string;
  headingTag?: "h1" | "h2";
  title: string;
  description?: string;
  courseLabel?: string;
  courseName: string;
  courseHint?: string;
  primaryLabel?: string;
  primaryTo?: RouteLocationRaw;
  secondaryLabel?: string;
  secondaryTo?: RouteLocationRaw;
  compact?: boolean;
}

withDefaults(defineProps<Props>(), {
  eyebrow: "",
  headingTag: "h1",
  description: "",
  courseLabel: "",
  courseHint: "",
  primaryLabel: "",
  primaryTo: "",
  secondaryLabel: "",
  secondaryTo: "",
  compact: false,
});
</script>

<style scoped>
.student-course-context {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(280px, 0.88fr);
  gap: 12px 16px;
  padding: 18px 20px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: none;
  overflow: hidden;
}

.student-course-context--compact {
  gap: 12px;
  padding: 16px;
  border-radius: var(--radius-card);
}

.student-course-context::after {
  content: "";
  position: absolute;
  right: 22px;
  bottom: 16px;
  width: 132px;
  height: 72px;
  pointer-events: none;
  opacity: 0.48;
}

.student-course-context__copy {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.student-course-context__copy-head {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  justify-content: space-between;
}

.student-course-context__heading {
  display: grid;
  gap: 8px;
  min-width: 0;
}

.student-course-context__eyebrow {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-2xs);
  font-weight: 600;
  letter-spacing: 0.02em;
}

.student-course-context__title {
  margin: 0;
  color: var(--text-primary);
  font-family: var(--font-serif);
  font-size: 1.25rem;
  font-weight: 600;
  line-height: 1.25;
}

.student-course-context__badge {
  display: inline-flex;
  align-items: center;
  min-height: 24px;
  padding: 0 10px;
  border-radius: var(--radius-sm);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-size: 0.75rem;
  font-weight: 600;
  white-space: nowrap;
}

.student-course-context__description {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.58;
  max-width: 54ch;
  overflow-wrap: anywhere;
}

.student-course-context__body {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  align-content: start;
}

.student-course-context__course {
  display: grid;
  gap: 8px;
  min-height: 44px;
  padding: 0;
}

.student-course-context__course-copy {
  display: grid;
  gap: 4px;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.student-course-context__name {
  color: var(--text-primary);
  font-size: 0.95rem;
  line-height: 1.35;
  overflow-wrap: anywhere;
}

.student-course-context__hint {
  color: var(--text-secondary);
  font-size: 0.84rem;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.student-course-context__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: flex-start;
}

.student-course-context__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 16px;
  border-radius: var(--radius-md);
  font-size: var(--font-size-xs);
  font-weight: 600;
  text-decoration: none;
  transition:
    transform 120ms var(--ease-standard),
    border-color var(--transition-fast),
    background-color var(--transition-fast),
    color var(--transition-fast);
}

.student-course-context__action:active {
  transform: scale(0.97);
}

.student-course-context__action--primary {
  background: var(--color-primary);
  color: var(--text-inverse);
  border: 1px solid var(--color-primary);
}

.student-course-context__action--secondary {
  background: var(--surface-1);
  color: var(--text-primary);
  border: 1px solid var(--border-default);
}

@media (hover: hover) and (pointer: fine) {
  .student-course-context__action--primary:hover {
    background: var(--color-primary-hover);
    border-color: var(--color-primary-hover);
  }

  .student-course-context__action--secondary:hover {
    background: var(--surface-2);
    border-color: var(--border-strong);
  }
}

@media (max-width: 960px) {
  .student-course-context {
    grid-template-columns: 1fr;
  }

  .student-course-context__copy-head {
    align-items: flex-start;
  }

  .student-course-context__body {
    grid-template-columns: 1fr;
  }

  .student-course-context__actions {
    justify-content: flex-start;
  }
}

@media (max-width: 768px) {
  .student-course-context {
    padding: 14px 16px;
    border-radius: var(--radius-card);
  }

  .student-course-context__copy-head {
    flex-direction: column;
  }

  .student-course-context__course {
    gap: 8px;
  }

  .student-course-context__course-copy {
    padding-left: 0;
    border-left: 0;
  }

  .student-course-context__action {
    width: 100%;
  }
}
</style>
