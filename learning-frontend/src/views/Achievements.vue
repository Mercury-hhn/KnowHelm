<template>
  <div class="achievements-page">
    <section class="achievements-header">
      <StudentCourseContext
        :eyebrow="t('studentCourseContext.eyebrow')"
        :title="t('achievementsPage.hero.title')"
        :description="t('achievementsPage.hero.subtitle')"
        :course-label="t('common.currentCourse')"
        :course-name="leadCourseName"
        :course-hint="achievementCourseHint"
        :primary-label="t('common.returnCourse')"
        :primary-to="leadCourseDetailTo"
        :secondary-label="t('common.viewPath')"
        :secondary-to="leadCoursePathTo"
        compact
      />

      <div class="achievements-status">
        <div class="overview-progress">
          <div class="progress-bar-container">
            <div
              class="progress-bar-fill"
              :style="{
                width:
                  loading || loadError || !auth.isAuthenticated
                    ? '0%'
                    : `${progressPercent}%`,
              }"
            ></div>
          </div>
          <span class="progress-label">{{
            loading || loadError || !auth.isAuthenticated
              ? "--"
              : t("achievementsPage.hero.progress", {
                  percent: progressPercent,
                })
          }}</span>
        </div>
        <p class="overview-note">
          {{
            loading || loadError || !auth.isAuthenticated
              ? "--"
              : t("achievementsPage.hero.noteDesc", {
                  points: stats.totalPoints,
                  count: catalogCount,
                })
          }}
        </p>
        <StudentMetricRail :items="statsRailItems" compact />
      </div>
    </section>

    <section class="workspace-panel overview-panel">
      <div class="category-tabs">
        <button
          type="button"
          v-for="cat in categories"
          :key="cat.value"
          class="category-chip"
          :class="{ active: activeCategory === cat.value }"
          @click="activeCategory = cat.value"
        >
          <component :is="cat.icon" :size="16" />
          {{ cat.label }}
        </button>
      </div>
    </section>

    <section v-if="loading" class="achievement-list">
      <div v-for="i in 6" :key="i" class="achievement-skeleton"></div>
    </section>

    <section
      v-if="loadError"
      class="workspace-panel achievements-error-state"
      role="alert"
      aria-live="polite"
    >
      <TaskStatePanel
        tone="error"
        icon="alert"
        :title="t('achievementsPage.messages.loadFailed')"
        :description="t('achievementsPage.messages.loadErrorDescription')"
        :primary-label="t('common.retry')"
        @primary="loadAchievements"
      />
    </section>

    <section
      v-if="!loading && filteredAchievements.length"
      class="achievement-list"
    >
      <article
        v-for="achievement in filteredAchievements"
        :key="achievement.id"
        class="achievement-card"
        :class="[achievement.rarity, { unlocked: achievement.unlocked }]"
      >
        <div class="achievement-card__accent"></div>
        <div class="achievement-card__main">
          <div class="achievement-head">
            <div class="achievement-icon">
              <component :is="getIcon(achievement.icon)" :size="24" />
            </div>
            <div class="achievement-info">
              <div class="achievement-meta">
                <span class="rarity-tag" :class="achievement.rarity">
                  {{ rarityLabels[achievement.rarity] }}
                </span>
                <span class="achievement-category">{{
                  getCategoryLabel(achievement.category)
                }}</span>
              </div>
              <h3>{{ achievement.name }}</h3>
              <p>{{ achievement.description }}</p>
            </div>
          </div>

          <div
            v-if="
              !achievement.unlocked &&
              hasAchievementTarget(achievement) &&
              hasAchievementProgress(achievement)
            "
            class="achievement-progress"
          >
            <div class="progress-bar">
              <div
                class="progress-fill"
                :style="{ width: `${getProgressPercent(achievement)}%` }"
              ></div>
            </div>
            <span class="progress-text">
              {{ getProgressText(achievement) }}
            </span>
          </div>

          <div
            v-else-if="!achievement.unlocked"
            class="achievement-progress achievement-progress--pending"
          >
            <span class="progress-text">{{
              hasAchievementTarget(achievement)
                ? "--"
                : t("achievementsPage.status.noTarget")
            }}</span>
          </div>

          <div v-else class="achievement-status">
            <span class="status-pill status-pill--success">
              <CheckCircle :size="16" />
              {{ formatDate(achievement.unlockedAt) }}
            </span>
          </div>
        </div>

        <div class="achievement-points">
          <Sparkles :size="14" />
          {{ getAchievementPoints(achievement) }}
        </div>
      </article>
    </section>

    <section v-else-if="!loading && !loadError" class="empty-state">
      <Trophy :size="56" />
      <h3>{{ t("achievementsPage.empty.title") }}</h3>
      <p>{{ t("achievementsPage.empty.description") }}</p>
      <router-link class="empty-state__action" :to="leadCoursePathTo">
        {{ t("common.viewPath") }}
      </router-link>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import {
  Trophy,
  Medal,
  Sparkles,
  CheckCircle,
  Clock,
  Flame,
  Book,
  MessageCircle,
  Heart,
  Award,
  Star,
  Target,
  Zap,
} from "lucide-vue-next";
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import { useStudentLeadCourse } from "@/hooks/useStudentLeadCourse";
import http from "@/api/http";
import { useAuthStore } from "@/store/auth";

const { t, locale } = useI18n();
const { leadCourseName, leadCourseDetailTo, leadCoursePathTo, loadLeadCourse } =
  useStudentLeadCourse();

const auth = useAuthStore();
let requestEpoch = 0;
let disposed = false;
const achievements = ref([]);
const achievementCatalog = ref([]);
const stats = ref({ unlockedCount: null, totalCount: null, totalPoints: null });
const activeCategory = ref("all");
const loading = ref(false);
const loadError = ref(false);

const categories = computed(() => [
  { value: "all", label: t("achievementsPage.categories.all"), icon: Award },
  {
    value: "learning",
    label: t("achievementsPage.categories.learning"),
    icon: Clock,
  },
  {
    value: "streak",
    label: t("achievementsPage.categories.streak"),
    icon: Flame,
  },
  {
    value: "course",
    label: t("achievementsPage.categories.course"),
    icon: Book,
  },
  {
    value: "social",
    label: t("achievementsPage.categories.social"),
    icon: MessageCircle,
  },
]);

const rarityLabels = computed(() => ({
  common: t("achievementsPage.rarity.common"),
  rare: t("achievementsPage.rarity.rare"),
  epic: t("achievementsPage.rarity.epic"),
  legendary: t("achievementsPage.rarity.legendary"),
}));

const iconMap = {
  clock: Clock,
  flame: Flame,
  book: Book,
  "message-circle": MessageCircle,
  heart: Heart,
  award: Award,
  star: Star,
  target: Target,
  zap: Zap,
  medal: Medal,
};

const filteredAchievements = computed(() => {
  if (activeCategory.value === "all") {
    return achievements.value;
  }
  return achievements.value.filter((a) => a.category === activeCategory.value);
});

const catalogCount = computed(() => {
  return (
    achievementCatalog.value.length ||
    toSafeNumber(stats.value.totalCount) ||
    achievements.value.length
  );
});

const progressPercent = computed(() => {
  const total = toSafeNumber(stats.value.totalCount);
  const unlocked = toSafeNumber(stats.value.unlockedCount);
  if (total === 0) return 0;
  return Math.min(100, Math.round((unlocked / total) * 100));
});
const achievementCourseHint = computed(() =>
  loading.value || loadError.value || !auth.isAuthenticated
    ? "--"
    : t("achievementsPage.hero.progress", { percent: progressPercent.value }),
);

const statsRailItems = computed(() => [
  {
    label: t("achievementsPage.summary.unlocked.label"),
    value:
      loading.value || loadError.value || !auth.isAuthenticated
        ? "--"
        : toSafeNumber(stats.value.unlockedCount),
    hint: achievementCourseHint.value,
    tone: "success",
  },
  {
    label: t("achievementsPage.summary.total.label"),
    value:
      loading.value || loadError.value || !auth.isAuthenticated
        ? "--"
        : catalogCount.value,
    hint:
      loading.value || loadError.value || !auth.isAuthenticated
        ? "--"
        : t("achievementsPage.hero.noteDesc", {
            points: toSafeNumber(stats.value.totalPoints),
            count: catalogCount.value,
          }),
    tone: "accent",
  },
  {
    label: t("achievementsPage.summary.points.label"),
    value:
      loading.value || loadError.value || !auth.isAuthenticated
        ? "--"
        : toSafeNumber(stats.value.totalPoints),
    hint: t("achievementsPage.hero.subtitle"),
    tone: "warning",
  },
]);

const getIcon = (iconName) => {
  return iconMap[iconName] || Award;
};

const getCategoryLabel = (category) => {
  return t(
    `achievementsPage.categories.${category}`,
    t("achievementsPage.categories.other"),
  );
};

const toSafeNumber = (value, fallback = 0) => {
  const number = Number(value);
  return Number.isFinite(number) && number >= 0 ? number : fallback;
};

const hasAchievementTarget = (achievement) =>
  toSafeNumber(achievement?.threshold) > 0;

const hasAchievementProgress = (achievement) =>
  achievement?.progress != null &&
  achievement.progress !== "" &&
  Number.isFinite(Number(achievement.progress)) &&
  Number(achievement.progress) >= 0;

const getProgressPercent = (achievement) => {
  const threshold = toSafeNumber(achievement?.threshold);
  if (!threshold) return 0;
  return Math.min(
    100,
    Math.round((toSafeNumber(achievement?.progress) / threshold) * 100),
  );
};

const getProgressText = (achievement) => {
  const threshold = toSafeNumber(achievement?.threshold);
  if (!threshold) return t("achievementsPage.status.noTarget");
  return `${toSafeNumber(achievement?.progress)} / ${threshold}`;
};

const getAchievementPoints = (achievement) => {
  return achievement?.points == null
    ? "--"
    : toSafeNumber(achievement.points, "--");
};

const formatDate = (dateStr) => {
  if (!dateStr) return t("achievementsPage.status.unlocked");
  const date = new Date(dateStr);
  return date.toLocaleDateString(locale.value, {
    month: "short",
    day: "numeric",
  });
};

const buildAchievementKey = (achievement) => {
  return achievement?.code || achievement?.id;
};

const mergeAchievements = (userAchievements = [], catalog = []) => {
  if (!catalog.length) {
    return userAchievements;
  }
  const userMap = new Map(
    userAchievements.map((item) => [buildAchievementKey(item), item]),
  );
  const merged = catalog.map((item) => {
    const matched = userMap.get(buildAchievementKey(item));
    return {
      ...item,
      progress: 0,
      unlocked: false,
      unlockedAt: null,
      ...matched,
    };
  });
  userAchievements.forEach((item) => {
    const exists = merged.some(
      (mergedItem) =>
        buildAchievementKey(mergedItem) === buildAchievementKey(item),
    );
    if (!exists) {
      merged.push(item);
    }
  });
  return merged;
};

const loadAchievements = async () => {
  if (disposed || !auth.isAuthenticated) return;
  const epoch = ++requestEpoch;
  const isCurrent = () => !disposed && epoch === requestEpoch;
  loading.value = true;
  loadError.value = false;
  try {
    const [userRes, catalogRes] = await Promise.allSettled([
      http.get("/api/achievements", { silentHttpError: true }),
      http.get("/api/achievements/all", { silentHttpError: true }),
    ]);

    if (!isCurrent()) return;
    // Catalog availability does not prove this user's achievement state.
    if (
      userRes.status !== "fulfilled" ||
      !Array.isArray(userRes.value.data?.data?.achievements)
    ) {
      throw new Error(t("achievementsPage.messages.loadFailed"));
    }
    const userPayload =
      userRes.status === "fulfilled" ? userRes.value.data.data : null;
    achievementCatalog.value =
      catalogRes.status === "fulfilled" ? catalogRes.value.data.data || [] : [];
    achievements.value = mergeAchievements(
      userPayload?.achievements || [],
      achievementCatalog.value,
    );
    const fallbackUnlockedCount = achievements.value.filter(
      (item) => item.unlocked,
    ).length;
    const fallbackTotalCount =
      achievementCatalog.value.length || achievements.value.length;
    const fallbackTotalPoints = achievements.value
      .filter((item) => item.unlocked)
      .reduce((sum, item) => sum + toSafeNumber(item.points), 0);
    stats.value = {
      unlockedCount:
        userPayload?.unlockedCount == null
          ? fallbackUnlockedCount
          : toSafeNumber(userPayload.unlockedCount),
      totalCount:
        userPayload?.totalCount == null
          ? fallbackTotalCount
          : toSafeNumber(userPayload.totalCount),
      totalPoints:
        userPayload?.totalPoints == null
          ? fallbackTotalPoints
          : toSafeNumber(userPayload.totalPoints),
    };
  } catch (err) {
    if (!isCurrent()) return;
    achievements.value = [];
    achievementCatalog.value = [];
    stats.value = { unlockedCount: null, totalCount: null, totalPoints: null };
    loadError.value = true;
    console.warn("[Achievements] load failed:", err);
  } finally {
    if (isCurrent()) loading.value = false;
  }
};

watch(
  () => [auth.accountRevision, auth.profile?.id, auth.isAuthenticated],
  () => {
    requestEpoch++;
    achievements.value = [];
    achievementCatalog.value = [];
    stats.value = { unlockedCount: null, totalCount: null, totalPoints: null };
    loadError.value = false;
    loading.value = false;
    activeCategory.value = "all";
    if (auth.isAuthenticated) void loadAchievements();
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  requestEpoch++;
});

onMounted(() => {
  loadLeadCourse();
  loadAchievements();
});
</script>

<style scoped>
.achievements-page {
  --color-primary: var(--primary);
  --color-primary-rgb: var(--primary-rgb);
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.achievements-page :deep(.student-course-context__title),
.achievements-page :deep(.student-metric-rail__value) {
  line-height: 1.35;
}

.achievements-page :deep(.student-metric-rail__label) {
  white-space: normal;
  overflow-wrap: anywhere;
}

.achievements-header,
.workspace-panel,
.empty-state {
  border: var(--glass-border);
  background: var(--color-surface);
  box-shadow: var(--shadow-xl);
}

.achievements-header {
  display: grid;
  grid-template-columns: minmax(0, 1.18fr) minmax(320px, 0.82fr);
  gap: 16px;
  padding: 20px 24px;
  border-radius: 14px;
}

.hero-copy {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hero-kicker {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 0.75rem;
  letter-spacing: 0;
  text-transform: none;
  color: var(--color-text-muted);
}

.page-title {
  margin: 0;
  font-size: 1.9rem;
}

.page-subtitle {
  margin: 0;
  color: var(--color-text-secondary);
  max-width: 720px;
}

.achievements-status {
  display: grid;
  gap: 16px;
  align-content: start;
}

.overview-progress {
  display: flex;
  align-items: center;
  gap: 16px;
}

.progress-bar-container {
  flex: 1;
  height: 10px;
  background: rgba(184, 207, 228, 0.28);
  border-radius: 999px;
  overflow: hidden;
}

.progress-bar-fill {
  height: 100%;
  border-radius: inherit;
  background: var(--surface-2);
}

.progress-label {
  min-width: 88px;
  text-align: right;
  color: var(--color-text-secondary);
  font-weight: 600;
}

.overview-note {
  margin: 0;
  color: var(--color-text-secondary);
}

.stat-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.stat-chip {
  display: grid;
  gap: 4px;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  border: var(--glass-border);
  background: var(--surface-2);
}

.stat-chip span {
  font-size: 0.75rem;
  color: var(--text-secondary);
}

.stat-chip strong {
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.35rem;
  color: var(--text-primary);
}

.overview-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
  border-radius: var(--radius-card);
  padding: 20px;
}

.category-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.category-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  padding: 8px 16px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--surface-1);
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    color var(--transition-fast),
    background-color var(--transition-fast);
}

.category-chip:hover,
.category-chip:focus-visible {
  border-color: var(--border-strong);
  background: var(--surface-2);
  color: var(--text-primary);
  outline: 2px solid transparent;
}

.category-chip:focus-visible,
.empty-state__action:focus-visible {
  box-shadow: var(--focus-ring);
}

.category-chip.active {
  color: var(--text-inverse);
  border-color: var(--color-primary);
  background: var(--color-primary);
}

[data-theme="dark"] .category-chip {
  background: var(--surface-2, var(--color-bg-alt));
  color: var(--text-primary, var(--color-text));
}

[data-theme="dark"] .category-chip:hover,
[data-theme="dark"] .category-chip:focus-visible {
  border-color: var(--primary, var(--color-primary));
  color: var(--primary, var(--color-text));
}

[data-theme="dark"] .category-chip.active {
  background: #195d92;
  color: #fff;
}

.achievement-list {
  display: grid;
  gap: 16px;
}

.achievement-skeleton {
  min-height: 168px;
  border-radius: var(--radius-xl);
  background: var(--surface-2);
  background-size: 200% 100%;
  animation: shimmer 1.6s linear infinite;
}

.achievement-card {
  display: grid;
  grid-template-columns: 8px minmax(0, 1fr) auto;
  gap: 0;
  overflow: hidden;
  border-radius: 14px;
  border: var(--glass-border);
  background: var(--surface-1, var(--color-surface));
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.08);
  transition:
    transform var(--transition-base),
    border-color var(--transition-base),
    box-shadow var(--transition-base);
}

.achievement-card:hover {
  transform: translateY(-2px);
  border-color: rgba(var(--color-primary-rgb), 0.18);
  box-shadow: 0 20px 40px rgba(15, 23, 42, 0.1);
}

.achievement-card__accent {
  background: var(--surface-2);
}

.achievement-card.unlocked .achievement-card__accent {
  background: var(--surface-2);
}

.achievement-card.rare .achievement-card__accent {
  background: var(--surface-2);
}

.achievement-card.epic .achievement-card__accent {
  background: var(--surface-2);
}

.achievement-card.legendary .achievement-card__accent {
  background: var(--surface-2);
}

.achievement-card__main {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 20px;
}

.achievement-head {
  display: flex;
  gap: 16px;
}

.achievement-icon {
  width: 52px;
  height: 52px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.1);
}

.achievement-info {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 8px;
}

.achievement-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.achievement-category {
  font-size: 0.75rem;
  color: var(--color-text-muted);
}

.achievement-info h3 {
  margin: 0;
  font-size: 1.1rem;
  line-height: 1.35;
  overflow-wrap: anywhere;
}

.achievement-info p {
  margin: 0;
  color: var(--color-text-secondary);
}

.rarity-tag {
  display: inline-flex;
  align-items: center;
  padding: 4px 12px;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
}

.rarity-tag.common {
  color: var(--color-text-secondary);
  background: rgba(99, 125, 149, 0.12);
}

.rarity-tag.rare {
  color: var(--color-primary);
  background: rgba(var(--color-primary-rgb), 0.12);
}

.rarity-tag.epic {
  color: var(--color-accent);
  background: rgba(var(--color-accent-rgb), 0.12);
}

.rarity-tag.legendary {
  color: var(--color-warning-strong);
  background: rgba(var(--color-warning-rgb), 0.12);
}

.achievement-progress {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.achievement-progress--pending {
  padding: 12px;
  border-radius: var(--radius-sm);
  background: rgba(99, 125, 149, 0.08);
}

.progress-bar {
  height: 8px;
  border-radius: 999px;
  background: rgba(99, 125, 149, 0.14);
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  border-radius: inherit;
  background: var(--surface-2);
}

.progress-text {
  color: var(--color-text-secondary);
  font-size: 0.8125rem;
}

.achievement-status {
  display: flex;
  align-items: center;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 999px;
  font-size: 0.8125rem;
  font-weight: 700;
}

.status-pill--success {
  color: var(--color-success-strong);
  background: rgba(var(--color-success-rgb), 0.12);
}

.achievement-points {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 16px;
  border-left: 1px solid rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary);
  font-weight: 700;
  background: var(--surface-2, var(--color-bg-alt));
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 32px 24px;
  border-radius: var(--radius-xl);
  text-align: center;
}

.empty-state__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 16px;
  border-radius: 999px;
  background: var(--gradient-primary);
  color: #fff;
  font-weight: 700;
  text-decoration: none;
  box-shadow: 0 14px 26px rgba(25, 93, 146, 0.16);
}

.empty-state p {
  font-size: 0.8125rem;
}

@keyframes shimmer {
  0% {
    background-position: 0 0;
  }

  100% {
    background-position: 200% 0;
  }
}

@media (max-width: 960px) {
  .achievements-header {
    grid-template-columns: 1fr;
  }

  .stat-strip {
    grid-template-columns: 1fr;
  }

  .achievement-card {
    grid-template-columns: 8px minmax(0, 1fr);
  }

  .achievement-points {
    grid-column: 2 / -1;
    border-left: 0;
    border-top: 1px solid rgba(var(--color-primary-rgb), 0.1);
    justify-content: flex-start;
  }
}

@media (max-width: 720px) {
  .achievements-page {
    gap: 16px;
  }

  .achievements-header {
    padding: 16px;
  }

  .achievement-head {
    flex-direction: column;
  }
}

@media (prefers-reduced-motion: reduce) {
  .achievement-skeleton,
  .achievement-card,
  .category-chip,
  .empty-state__action {
    animation: none;
    transition: none;
  }
}
</style>
