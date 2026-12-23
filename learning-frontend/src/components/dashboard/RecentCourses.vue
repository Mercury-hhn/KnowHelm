<template>
  <div class="recent-courses">
    <div class="courses-header">
      <h2 class="courses-title">
        <span class="section-marker" aria-hidden="true"></span>
        <span>{{ t("dashboardStatus.recentCourses") }}</span>
      </h2>
      <router-link class="all-courses-link" to="/courses">
        {{ t("dashboardStatus.allCourses") }}
      </router-link>
    </div>

    <EmptyState
      v-if="courses.length === 0"
      type="course"
      :title="t('dashboardStatus.noRecentCourses')"
      :description="t('dashboardStatus.recentCoursesHint')"
      size="small"
      :action="true"
      :action-text="t('dashboardStatus.browseCourses')"
      @action="handleViewAll"
    />

    <div v-else class="courses-list">
      <router-link
        v-for="(course, index) in courses"
        :key="course.id"
        class="course-card"
        :to="`/course/${course.id}`"
        :aria-label="
          t(
            Number.isFinite(course.progress)
              ? 'dashboardStatus.openCourse'
              : 'dashboardStatus.openCourseUnknown',
            {
              name: course.name,
              progress: course.progress,
            },
          )
        "
      >
        <div
          class="course-cover"
          :class="`course-cover--tone-${index % 3}`"
          aria-hidden="true"
        >
          <img
            v-if="coverUrls[course.id]"
            :src="coverUrls[course.id]"
            alt=""
            loading="lazy"
            @error="hideCover(course.id)"
          />
          <div v-else class="cover-plate">
            <span class="cover-plate__code tabular-nums">
              {{ String(course.id ?? index + 1).padStart(2, "0") }}
            </span>
            <Reading :size="20" class="cover-placeholder" />
          </div>
          <span v-if="course.isNew" class="course-badge">
            {{ t("dashboardStatus.newCourse") }}
          </span>
        </div>

        <div class="course-content">
          <div class="course-name">{{ course.name }}</div>
          <div class="course-meta">
            <span v-if="course.teacherName">{{ course.teacherName }}</span>
            <span v-if="course.teacherName && Number.isFinite(course.studentCount)" class="meta-dot" aria-hidden="true">·</span>
            <span v-if="Number.isFinite(course.studentCount)" class="tabular-nums">
              {{ formatStudentCount(course.studentCount) }}
            </span>
          </div>

          <div class="course-progress-bar">
            <div
              v-if="Number.isFinite(course.progress)"
              class="tick-track"
              aria-hidden="true"
            >
              <span
                v-for="tick in TICK_COUNT"
                :key="tick"
                class="tick-bar"
                :class="{
                  'is-filled': tick <= filledTicks(course.progress),
                  'is-seal':
                    index % 3 === 2 && tick <= filledTicks(course.progress),
                }"
              ></span>
            </div>
            <span class="progress-text tabular-nums">
              {{ formatProgress(course.progress) }}
            </span>
          </div>
        </div>

        <span class="course-cta" aria-hidden="true">
          <span>{{ t("dashboardStatus.continueLearning") || t("common.view") }}</span>
          <ArrowUpRight :size="14" />
        </span>
      </router-link>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from "vue-router";
import { computed, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { ArrowUpRight, BookOpen as Reading } from "lucide-vue-next";
import EmptyState from "@/components/common/EmptyState.vue";
import { useAuthStore } from "@/store/auth";
import { loadProtectedAsset } from "@/utils/protectedAsset";

const TICK_COUNT = 24;

const props = defineProps({
  courses: {
    type: Array,
    default: () => [],
  },
});

const router = useRouter();
const { t } = useI18n();
const auth = useAuthStore();

const formatProgress = (progress) =>
  Number.isFinite(progress) ? `${progress}%` : t("dashboardStatus.unavailable");

const filledTicks = (progress) => {
  if (!Number.isFinite(progress)) return 0;
  return Math.max(0, Math.min(TICK_COUNT, Math.round((progress / 100) * TICK_COUNT)));
};

const coverUrls = ref({});
const accountScope = computed(() => {
  const id = auth.profile?.id ?? auth.profile?.userId;
  return auth.token && id != null ? `${id}:${auth.profile?.role ?? ""}` : "";
});

watch(
  [accountScope, () => props.courses],
  ([scope, courses], previous, onCleanup) => {
    let active = true;
    const controller = new globalThis.AbortController();
    const assets = [];
    onCleanup(() => {
      active = false;
      controller.abort();
      assets.forEach((asset) => asset.revoke());
    });
    coverUrls.value = {};
    if (
      !scope ||
      (previous?.[0] !== undefined &&
        scope !== previous[0] &&
        courses === previous[1])
    )
      return;
    courses.forEach(async (course) => {
      if (!course.coverUrl) return;
      try {
        const asset = await loadProtectedAsset(course.coverUrl, {
          signal: controller.signal,
          timeout: 15000,
        });
        if (!active) {
          asset.revoke();
          return;
        }
        assets.push(asset);
        coverUrls.value[course.id] = asset.url;
      } catch {
        // Keep editorial cover plate when a file is missing or unavailable.
      }
    });
  },
  { immediate: true, deep: true, flush: "sync" },
);

function hideCover(id) {
  delete coverUrls.value[id];
}

function formatStudentCount(count) {
  if (!Number.isFinite(count)) return t("dashboardStatus.unavailable");
  if (count >= 1000) {
    return `${(count / 1000).toFixed(1)}k`;
  }
  return count;
}

function handleViewAll() {
  router.push("/courses");
}
</script>

<style scoped>
.recent-courses {
  min-width: 0;
}

.courses-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-default);
}

.courses-title {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: var(--font-size-base);
  font-weight: 600;
  color: var(--text-primary);
}

.section-marker {
  width: 2.5px;
  height: 14px;
  border-radius: 1px;
  background: var(--text-primary);
}

.all-courses-link {
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  text-decoration: none;
  padding: 6px 4px;
}

.all-courses-link:hover {
  text-decoration: underline;
}

.courses-list {
  display: flex;
  flex-direction: column;
}

.course-card {
  display: grid;
  grid-template-columns: 60px minmax(0, 1fr) auto;
  align-items: center;
  gap: 18px;
  padding: 18px 8px;
  border-bottom: 1px solid var(--border-subtle);
  text-decoration: none;
  color: inherit;
  min-width: 0;
  border-radius: var(--radius-sm);
  transition: background-color var(--transition-fast);
}

.course-card:hover {
  background: var(--surface-2);
}

.course-card:hover .course-name {
  color: var(--color-primary);
}

.course-card:focus-visible {
  outline: 2px solid var(--border-focus);
  outline-offset: -2px;
}

.course-cover {
  position: relative;
  width: 60px;
  height: 74px;
  border-radius: var(--radius-xs);
  overflow: hidden;
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  flex-shrink: 0;
}

.course-cover--tone-0 {
  background: color-mix(in srgb, var(--color-primary) 10%, var(--surface-1));
}

.course-cover--tone-1 {
  background: color-mix(in srgb, var(--color-success) 10%, var(--surface-1));
}

.course-cover--tone-2 {
  background: color-mix(in srgb, var(--color-seal) 10%, var(--surface-1));
}

.course-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  outline: 1px solid var(--image-outline);
  outline-offset: -1px;
}

.cover-plate {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: space-between;
  padding: 8px 4px 12px;
  color: var(--text-secondary);
}

.cover-plate__code {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--text-tertiary);
}

.cover-placeholder {
  opacity: 0.78;
}

.course-badge {
  position: absolute;
  top: 4px;
  right: 4px;
  padding: 2px 4px;
  border-radius: 4px;
  background: var(--color-seal);
  color: #ffffff;
  font-size: 12px;
  line-height: 1.2;
  font-weight: 600;
}

.course-content {
  min-width: 0;
  display: grid;
  gap: 8px;
}

.course-name {
  font-size: var(--font-size-base);
  font-weight: 600;
  color: var(--text-primary);
  line-height: 1.35;
  overflow-wrap: anywhere;
  transition: color var(--transition-fast);
}

.course-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

.meta-dot {
  color: var(--text-tertiary);
}

.course-progress-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
}

.tick-track {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.tick-bar {
  width: 3px;
  height: 9px;
  border-radius: 1px;
  background: var(--border-default);
}

.tick-bar.is-filled {
  background: var(--color-primary);
}

.tick-bar.is-seal {
  background: var(--color-seal);
}

.progress-text {
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--text-secondary);
}

.course-cta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  white-space: nowrap;
}

@media (max-width: 640px) {
  .course-card {
    grid-template-columns: 52px minmax(0, 1fr);
    gap: 12px;
  }

  .course-cover {
    width: 52px;
    height: 64px;
  }

  .course-cta {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .course-card,
  .course-name {
    transition: none;
  }
}
</style>
