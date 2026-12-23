<template>
  <section class="leaderboard-shell">
    <header class="leaderboard-shell__head">
      <div>
        <p class="leaderboard-shell__eyebrow">{{ displayTitle }}</p>
        <h2 class="leaderboard-shell__title">
          {{ t("leaderboardPage.title") }}
        </h2>
        <p class="leaderboard-shell__subtitle">
          {{ t("leaderboardPage.subtitle") }}
        </p>
      </div>

      <div class="leaderboard-shell__controls">
        <div class="leaderboard-shell__control-group">
          <button
            v-for="option in periodOptions"
            :key="option.value"
            type="button"
            class="leaderboard-shell__chip"
            :class="{ 'is-active': period === option.value }"
            :aria-pressed="period === option.value"
            @click="period = option.value"
          >
            {{ option.label }}
          </button>
        </div>

        <div class="leaderboard-shell__control-group">
          <button
            v-for="option in metricOptions"
            :key="option.value"
            type="button"
            class="leaderboard-shell__chip leaderboard-shell__chip--metric"
            :class="{ 'is-active': metric === option.value }"
            :aria-pressed="metric === option.value"
            @click="metric = option.value"
          >
            {{ option.label }}
          </button>
        </div>
      </div>
    </header>

    <div
      v-if="loadError"
      class="leaderboard-empty leaderboard-empty--error"
      role="alert"
    >
      <div class="leaderboard-empty__copy">
        <Users :size="42" />
        <div>
          <strong>{{ t("leaderboardPage.error.title") }}</strong>
          <p>{{ loadError }}</p>
        </div>
      </div>
      <div class="leaderboard-empty__meta">
        <span class="leaderboard-shell__chip is-active">{{
          activeMetricLabel
        }}</span>
        <span class="leaderboard-shell__chip">{{ activePeriodLabel }}</span>
        <span class="leaderboard-shell__chip">{{ scopeLabel }}</span>
      </div>
      <div class="leaderboard-empty__actions">
        <button
          type="button"
          class="leaderboard-shell__chip is-active"
          @click="loadLeaderboard"
        >
          {{ t("leaderboardPage.actions.retry") }}
        </button>
      </div>
    </div>

    <div
      v-else-if="loading"
      class="leaderboard-empty"
      role="status"
      aria-live="polite"
    >
      {{ t("leaderboardPage.loading") }}
    </div>

    <template v-else-if="leaderboardData.length">
      <div class="leaderboard-podium">
        <article
          v-for="item in topThree"
          :key="`${item.userId}-${item.rank}`"
          class="leaderboard-podium__card"
          :class="knownNumber(item.rank) ? `is-rank-${item.rank}` : ''"
        >
          <div class="leaderboard-podium__medal">
            <Medal
              v-if="knownNumber(item.rank) && item.rank > 0 && item.rank <= 3"
              :size="20"
            />
            <span v-else>{{ formatRank(item.rank) }}</span>
          </div>
          <div
            class="leaderboard-podium__avatar"
            :style="getAvatarStyle(item)"
            role="img"
            :aria-label="getAvatarLabel(item)"
          >
            <img
              v-if="shouldRenderAvatarImage(item)"
              :src="getSafeAvatarSrc(item)"
              alt=""
              aria-hidden="true"
              @error="markAvatarFailed(item)"
            />
            <span v-else aria-hidden="true">{{ getAvatarInitials(item) }}</span>
          </div>
          <div class="leaderboard-podium__copy">
            <strong>{{ item.username }}</strong>
            <small>{{
              knownNumber(item.rank) && Number(item.rank) > 0
                ? t("leaderboardPage.rankLabel", { rank: item.rank })
                : "--"
            }}</small>
          </div>
          <div class="leaderboard-podium__score">
            {{ formatValue(item.value) }}
          </div>
        </article>
      </div>

      <div class="leaderboard-body">
        <div class="leaderboard-body__list">
          <article
            v-for="item in rankedList"
            :key="`${item.userId}-${item.rank}`"
            class="leaderboard-row"
            :class="{ 'is-current-user': item.isCurrentUser }"
          >
            <div class="leaderboard-row__rank">{{ formatRank(item.rank) }}</div>
            <div class="leaderboard-row__identity">
              <div
                class="leaderboard-row__avatar"
                :style="getAvatarStyle(item)"
                role="img"
                :aria-label="getAvatarLabel(item)"
              >
                <img
                  v-if="shouldRenderAvatarImage(item)"
                  :src="getSafeAvatarSrc(item)"
                  alt=""
                  aria-hidden="true"
                  @error="markAvatarFailed(item)"
                />
                <span v-else aria-hidden="true">{{
                  getAvatarInitials(item)
                }}</span>
              </div>
              <div class="leaderboard-row__copy">
                <strong>{{ item.username }}</strong>
                <small v-if="item.isCurrentUser">{{
                  t("leaderboardPage.currentUser")
                }}</small>
                <small v-else>{{ getMetricHint(item.rank) }}</small>
              </div>
            </div>
            <div
              class="leaderboard-row__trend"
              :class="getTrendClass(item.trend)"
            >
              <component
                :is="getTrendIcon(item.trend)"
                v-if="getTrendIcon(item.trend)"
                :size="14"
              />
              <span>{{ formatTrend(item.trend) }}</span>
            </div>
            <div class="leaderboard-row__value">
              {{ formatValue(item.value) }}
            </div>
          </article>
        </div>

        <aside class="leaderboard-body__side">
          <article class="leaderboard-side-card">
            <span class="leaderboard-side-card__eyebrow">{{
              t("leaderboardPage.panels.positionEyebrow")
            }}</span>
            <h3>{{ t("leaderboardPage.panels.positionTitle") }}</h3>
            <div v-if="currentUserRank" class="leaderboard-side-card__stack">
              <div class="leaderboard-side-card__metric">
                <span>{{ t("leaderboardPage.valueLabels.rank") }}</span>
                <strong>{{ formatRank(currentUserRank.rank) }}</strong>
              </div>
              <div class="leaderboard-side-card__metric">
                <span>{{ t("leaderboardPage.valueLabels.value") }}</span>
                <strong>{{ formatValue(currentUserRank.value) }}</strong>
              </div>
              <div class="leaderboard-side-card__metric">
                <span>{{ t("leaderboardPage.valueLabels.trend") }}</span>
                <strong>{{ formatTrend(currentUserRank.trend) }}</strong>
              </div>
            </div>
            <p v-else class="leaderboard-side-card__empty">
              {{ t("leaderboardPage.panels.positionEmpty") }}
            </p>
          </article>

          <article class="leaderboard-side-card leaderboard-side-card--notes">
            <span class="leaderboard-side-card__eyebrow">{{
              t("leaderboardPage.panels.notesEyebrow")
            }}</span>
            <h3>{{ t("leaderboardPage.panels.notesTitle") }}</h3>
            <ul class="leaderboard-side-card__notes">
              <li v-for="note in leaderboardNotes" :key="note">{{ note }}</li>
            </ul>
          </article>
        </aside>
      </div>
    </template>

    <div v-else class="leaderboard-empty">
      <div class="leaderboard-empty__copy">
        <Users :size="42" />
        <div>
          <strong>{{ t("leaderboardPage.empty.title") }}</strong>
          <p>
            {{ t("leaderboardPage.empty.description") }}
          </p>
        </div>
      </div>
      <div class="leaderboard-empty__meta">
        <span class="leaderboard-shell__chip is-active">{{
          activeMetricLabel
        }}</span>
        <span class="leaderboard-shell__chip">{{ activePeriodLabel }}</span>
        <span class="leaderboard-shell__chip">{{ scopeLabel }}</span>
      </div>
      <div class="leaderboard-empty__cards">
        <article
          v-for="item in personalFallbackCards"
          :key="item.label"
          class="leaderboard-side-card leaderboard-side-card--compact"
        >
          <span class="leaderboard-side-card__eyebrow">{{ item.label }}</span>
          <strong>{{ item.value }}</strong>
          <small>{{ item.description }}</small>
        </article>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Medal, TrendingDown, TrendingUp, Users } from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";
import { useAuthStore } from "@/store/auth";

const props = defineProps({
  type: { type: String, default: "class" },
  scopeId: { type: [String, Number], default: null },
  title: { type: String, default: "" },
});

const { t, tm } = useI18n();
const auth = useAuthStore();
let requestEpoch = 0;
let disposed = false;
const period = ref("weekly");
const metric = ref("progress");
const loading = ref(false);
const loadError = ref("");
const leaderboardData = ref([]);
const currentUserRank = ref(null);
const personalOverview = ref(null);
const failedAvatarKeys = ref(new Set());
const displayTitle = computed(() => props.title || t("leaderboardPage.title"));
const avatarPalettes = [
  ["#2563eb", "#14b8a6"],
  ["#7c3aed", "#06b6d4"],
  ["#dc2626", "#f59e0b"],
  ["#0f766e", "#84cc16"],
  ["#be185d", "#8b5cf6"],
  ["#1d4ed8", "#64748b"],
];

const periodOptions = computed(() => [
  { value: "weekly", label: t("leaderboardPage.periods.weekly") },
  { value: "monthly", label: t("leaderboardPage.periods.monthly") },
  { value: "all", label: t("leaderboardPage.periods.all") },
]);

const metricOptions = computed(() => [
  { value: "duration", label: t("leaderboardPage.metrics.duration") },
  { value: "progress", label: t("leaderboardPage.metrics.progress") },
  { value: "score", label: t("leaderboardPage.metrics.score") },
]);

const activeMetricLabel = computed(
  () =>
    metricOptions.value.find((item) => item.value === metric.value)?.label ||
    t("leaderboardPage.metrics.progress"),
);

const activePeriodLabel = computed(
  () =>
    periodOptions.value.find((item) => item.value === period.value)?.label ||
    t("leaderboardPage.periods.weekly"),
);

const scopeLabel = computed(() => {
  if (props.type === "global") {
    return t("leaderboardPage.scopes.global");
  }
  if (props.type === "course") {
    return t("leaderboardPage.scopes.course");
  }
  return t("leaderboardPage.scopes.class");
});

const leaderboardNotes = computed(() => tm("leaderboardPage.notes"));

const topThree = computed(() => leaderboardData.value.slice(0, 3));

const rankedList = computed(() => leaderboardData.value.slice(3, 20));

const resolveUrl = () => {
  if (props.type === "class" && props.scopeId) {
    return `/api/leaderboard/class/${props.scopeId}`;
  }
  if (props.type === "course" && props.scopeId) {
    return `/api/leaderboard/course/${props.scopeId}`;
  }
  return "/api/leaderboard/global";
};

const knownNumber = (value) =>
  value !== null &&
  value !== undefined &&
  value !== "" &&
  Number.isFinite(Number(value));
const formatRank = (rank) =>
  knownNumber(rank) && Number(rank) > 0 ? `#${rank}` : "--";
const formatValue = (value) => {
  if (!knownNumber(value)) return "--";
  const numeric = Number(value);
  if (metric.value === "duration") {
    const hours = Math.floor(numeric / 60);
    const minutes = numeric % 60;
    return hours > 0 ? `${hours}h ${minutes}m` : `${minutes}m`;
  }
  return `${Math.round(numeric)}%`;
};

const formatTrend = (trend) => {
  if (!knownNumber(trend)) return "--";
  const numeric = Number(trend);
  if (!numeric) {
    return t("leaderboardPage.trend.flat");
  }
  return numeric > 0
    ? t("leaderboardPage.trend.up", { value: numeric })
    : t("leaderboardPage.trend.down", { value: numeric });
};

const getTrendClass = (trend) => {
  if (trend > 0) return "is-up";
  if (trend < 0) return "is-down";
  return "is-flat";
};

const getTrendIcon = (trend) => {
  if (trend > 0) return TrendingUp;
  if (trend < 0) return TrendingDown;
  return null;
};

const getMetricHint = (rank) => {
  if (rank <= 5) {
    return t("leaderboardPage.hints.leading");
  }
  if (rank <= 10) {
    return t("leaderboardPage.hints.steady");
  }
  return t("leaderboardPage.hints.catchUp");
};

const getAvatarKey = (item = {}) =>
  `${item.userId ?? "anon"}-${item.rank ?? "rank"}-${item.avatar ?? ""}`;

const isSameOriginAvatar = (url) => {
  if (!url || typeof url !== "string") {
    return false;
  }
  const trimmedUrl = url.trim();
  if (
    !trimmedUrl ||
    trimmedUrl.startsWith("//") ||
    trimmedUrl.startsWith("data:")
  ) {
    return false;
  }
  if (trimmedUrl.startsWith("/") && !trimmedUrl.startsWith("\\\\")) {
    return true;
  }
  if (!/^https?:\/\//i.test(trimmedUrl)) {
    return false;
  }
  if (typeof window === "undefined" || !window.location?.origin) {
    return false;
  }
  try {
    return new URL(trimmedUrl).origin === window.location.origin;
  } catch {
    return false;
  }
};

const getSafeAvatarSrc = (item = {}) => {
  const avatar = typeof item.avatar === "string" ? item.avatar.trim() : "";
  return isSameOriginAvatar(avatar) ? avatar : "";
};

const shouldRenderAvatarImage = (item = {}) => {
  const safeSrc = getSafeAvatarSrc(item);
  return Boolean(safeSrc) && !failedAvatarKeys.value.has(getAvatarKey(item));
};

const markAvatarFailed = (item = {}) => {
  failedAvatarKeys.value = new Set([
    ...failedAvatarKeys.value,
    getAvatarKey(item),
  ]);
};

const getAvatarName = (item = {}) => String(item.username || "").trim();

const getAvatarLabel = (item = {}) => getAvatarName(item) || "User";

const getAvatarInitials = (item = {}) => {
  const name = getAvatarName(item);
  if (!name) {
    return "U";
  }
  const latinParts = name.match(/[A-Za-z0-9]+/g);
  if (latinParts?.length) {
    return latinParts
      .slice(0, 2)
      .map((part) => part.charAt(0).toUpperCase())
      .join("");
  }
  return Array.from(name).slice(0, 1).join("");
};

const hashAvatarSeed = (item = {}) => {
  const seed = `${item.userId ?? ""}-${getAvatarName(item)}-${item.rank ?? ""}`;
  return Array.from(seed).reduce(
    (hash, char) => (hash * 31 + char.charCodeAt(0)) % 997,
    17,
  );
};

const getAvatarStyle = (item = {}) => {
  const [from, to] =
    avatarPalettes[hashAvatarSeed(item) % avatarPalettes.length];
  return {
    "--leaderboard-avatar-from": from,
    "--leaderboard-avatar-to": to,
  };
};

const personalFallbackCards = computed(() => {
  const stats = personalOverview.value || {};
  const hours = knownNumber(stats.hours) ? Number(stats.hours) : null;
  return [
    {
      label: t("leaderboardPage.fallback.progressLabel"),
      value: knownNumber(stats.averageProgress)
        ? `${Math.round(stats.averageProgress)}%`
        : "--",
      description: t("leaderboardPage.fallback.progressDescription"),
    },
    {
      label: t("leaderboardPage.fallback.durationLabel"),
      value: hours === null ? "--" : `${hours.toFixed(hours >= 10 ? 0 : 1)}h`,
      description: t("leaderboardPage.fallback.durationDescription"),
    },
    {
      label: t("leaderboardPage.fallback.coursesLabel"),
      value: knownNumber(stats.enrolled) ? `${stats.enrolled}` : "--",
      description: t("leaderboardPage.fallback.coursesDescription"),
    },
    {
      label: t("leaderboardPage.fallback.cohortLabel"),
      value: knownNumber(stats.cohortAverageProgress)
        ? `${Math.round(stats.cohortAverageProgress)}%`
        : "--",
      description: t("leaderboardPage.fallback.cohortDescription"),
    },
  ];
});

const loadLeaderboard = async () => {
  if (disposed || !auth.isAuthenticated) return;
  const epoch = ++requestEpoch;
  const isCurrent = () => !disposed && epoch === requestEpoch;
  leaderboardData.value = [];
  currentUserRank.value = null;
  personalOverview.value = null;
  loading.value = true;
  loadError.value = "";
  try {
    const [leaderboardRes, statsRes] = await Promise.allSettled([
      http.get(resolveUrl(), {
        params: { period: period.value, metric: metric.value },
      }),
      http.get("/api/stats/my"),
    ]);

    if (!isCurrent()) return;
    if (leaderboardRes.status === "fulfilled") {
      const payload = leaderboardRes.value.data?.data || {};
      leaderboardData.value = payload.rankings || [];
      currentUserRank.value = payload.currentUser || null;
    } else {
      leaderboardData.value = [];
      currentUserRank.value = null;
      loadError.value = t("leaderboardPage.error.description");
    }

    if (statsRes.status === "fulfilled") {
      personalOverview.value = statsRes.value.data?.data || null;
    } else {
      personalOverview.value = null;
    }
  } catch (err) {
    if (!isCurrent()) return;
    console.error("[Leaderboard] load failed", err);
    leaderboardData.value = [];
    currentUserRank.value = null;
    personalOverview.value = null;
    loadError.value =
      err?.response?.data?.msg || t("leaderboardPage.error.description");
    notify.warning(loadError.value);
  } finally {
    if (isCurrent()) loading.value = false;
  }
};

watch(
  () => [auth.accountRevision, auth.profile?.id, auth.isAuthenticated],
  () => {
    requestEpoch++;
    leaderboardData.value = [];
    currentUserRank.value = null;
    personalOverview.value = null;
    failedAvatarKeys.value = new Set();
    loading.value = false;
    loadError.value = "";
    if (auth.isAuthenticated) void loadLeaderboard();
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  requestEpoch++;
});

watch([period, metric], () => {
  void loadLeaderboard();
});

watch(
  () => [props.type, props.scopeId],
  () => {
    void loadLeaderboard();
  },
  { deep: true },
);

onMounted(() => {
  void loadLeaderboard();
});
</script>

<style scoped>
.leaderboard-shell {
  display: grid;
  gap: 16px;
}

.leaderboard-shell__head {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
}

.leaderboard-shell__eyebrow {
  display: inline-flex;
  margin: 0;
  color: var(--text-secondary);
  font-size: 12px;
  letter-spacing: 0;
  text-transform: none;
}

.leaderboard-shell__title {
  margin: 8px 0 0;
  font-size: 1.36rem;
  color: var(--text-primary);
}

.leaderboard-shell__subtitle {
  margin: 10px 0 0;
  max-width: 58ch;
  color: var(--text-secondary);
  line-height: 1.6;
}

.leaderboard-shell__controls {
  display: grid;
  gap: 12px;
  justify-items: end;
}

.leaderboard-shell__control-group {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.leaderboard-shell__chip {
  min-height: 44px;
  padding: 0 16px;
  border-radius: 999px;
  border: 1px solid var(--border-medium);
  background: var(--surface-1);
  color: var(--text-secondary);
  font-weight: 600;
  transition:
    border-color var(--transition-base),
    color var(--transition-base),
    background var(--transition-base),
    transform var(--transition-base);
}

.leaderboard-shell__chip:hover {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.28);
}

.leaderboard-shell__chip.is-active {
  background: var(--surface-2);
  border-color: var(--primary);
  color: var(--primary);
}

.leaderboard-podium {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.leaderboard-podium__card {
  display: grid;
  gap: 12px;
  padding: 20px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-light);
  background: var(--surface-2);
  box-shadow: 0 22px 48px rgba(17, 32, 51, 0.08);
}

.leaderboard-podium__card.is-rank-1 {
  background: var(--surface-2);
  border-color: rgba(212, 175, 55, 0.32);
}

.leaderboard-podium__card.is-rank-2 {
  background: var(--surface-2);
  border-color: rgba(168, 175, 188, 0.32);
}

.leaderboard-podium__card.is-rank-3 {
  background: var(--surface-2);
  border-color: rgba(205, 127, 50, 0.32);
}

.leaderboard-podium__medal {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 14px;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--primary);
}

.is-rank-1 .leaderboard-podium__medal {
  background: linear-gradient(135deg, #f1cf68 0%, #d4af37 100%);
  color: #1d1d1f;
  box-shadow: 0 6px 14px rgba(212, 175, 55, 0.28);
}

.is-rank-2 .leaderboard-podium__medal {
  background: linear-gradient(135deg, #d6dae0 0%, #a8afbc 100%);
  color: #1d1d1f;
  box-shadow: 0 6px 14px rgba(168, 175, 188, 0.26);
}

.is-rank-3 .leaderboard-podium__medal {
  background: linear-gradient(135deg, #e09b5d 0%, #cd7f32 100%);
  color: #1d1d1f;
  box-shadow: 0 6px 14px rgba(205, 127, 50, 0.24);
}

.leaderboard-podium__avatar,
.leaderboard-row__avatar {
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  border-radius: 18px;
  background: linear-gradient(
    135deg,
    rgba(var(--color-primary-rgb), 0.84),
    rgba(var(--color-info-rgb), 0.88)
  );
  background: linear-gradient(
    135deg,
    var(--leaderboard-avatar-from, #2563eb),
    var(--leaderboard-avatar-to, #14b8a6)
  );
  color: #fff;
  font-weight: 700;
  text-transform: uppercase;
  overflow: hidden;
}

.leaderboard-row__avatar {
  width: 40px;
  height: 40px;
  border-radius: 14px;
}

.leaderboard-podium__avatar span,
.leaderboard-row__avatar span {
  max-width: calc(100% - 4px);
  font-size: min(1rem, 18px);
  line-height: 1;
  text-align: center;
  overflow-wrap: anywhere;
}

.leaderboard-row__avatar span {
  font-size: min(0.9rem, 16px);
}

.leaderboard-podium__avatar img,
.leaderboard-row__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.leaderboard-podium__copy {
  display: grid;
  gap: 4px;
}

.leaderboard-podium__copy strong,
.leaderboard-row__copy strong,
.leaderboard-side-card h3 {
  color: var(--text-primary);
}

.leaderboard-podium__copy small,
.leaderboard-row__copy small,
.leaderboard-side-card__empty {
  color: var(--text-secondary);
}

.leaderboard-podium__score {
  font-size: 1.26rem;
  font-weight: 700;
  color: var(--primary);
}

.leaderboard-body {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(280px, 320px);
  gap: 16px;
}

.leaderboard-body__list {
  display: grid;
  gap: 12px;
}

.leaderboard-row {
  display: grid;
  grid-template-columns: 54px minmax(0, 1fr) 92px 108px;
  gap: 16px;
  align-items: center;
  padding: 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-light);
  background: var(--surface-1);
}

.leaderboard-row.is-current-user {
  border-color: rgba(var(--color-primary-rgb), 0.24);
  background: var(--surface-2);
}

.leaderboard-row__rank {
  font-size: 1.04rem;
  font-weight: 700;
  color: var(--text-secondary);
}

.leaderboard-row__identity {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.leaderboard-row__copy {
  display: grid;
  min-width: 0;
  gap: 4px;
}

.leaderboard-row__copy strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.leaderboard-row__trend,
.leaderboard-row__value {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
  font-weight: 700;
}

.leaderboard-row__trend.is-up {
  color: var(--color-success);
}

.leaderboard-row__trend.is-down {
  color: var(--color-danger);
}

.leaderboard-row__trend.is-flat {
  color: var(--text-secondary);
}

.leaderboard-row__value {
  color: var(--text-primary);
}

.leaderboard-body__side {
  display: grid;
  gap: 16px;
}

.leaderboard-side-card {
  display: grid;
  gap: 12px;
  padding: 20px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-light);
  background: var(--surface-1);
}

.leaderboard-side-card__eyebrow {
  color: var(--primary);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
}

.leaderboard-side-card h3 {
  margin: 0;
  font-size: 1.04rem;
}

.leaderboard-side-card__stack {
  display: grid;
  gap: 12px;
}

.leaderboard-side-card__metric {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 44px;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  color: var(--text-secondary);
}

.leaderboard-side-card__metric strong {
  color: var(--text-primary);
}

.leaderboard-side-card__notes {
  margin: 0;
  padding-left: 20px;
  display: grid;
  gap: 8px;
  color: var(--text-secondary);
  line-height: 1.6;
}

.leaderboard-empty {
  display: grid;
  gap: 16px;
  min-height: 220px;
  padding: 24px;
  border-radius: var(--radius-card);
  border: 1px dashed var(--border-medium);
  background: var(--surface-1);
  color: var(--text-secondary);
}

.leaderboard-empty__copy {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.leaderboard-empty__copy strong {
  display: block;
  margin-bottom: 6px;
  color: var(--text-primary);
  font-size: 1.08rem;
}

.leaderboard-empty__copy p {
  margin: 0;
  max-width: 60ch;
  line-height: 1.65;
}

.leaderboard-empty__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.leaderboard-empty__cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}

.leaderboard-empty--error {
  border-color: var(--border-strong);
  background: var(--surface-2);
  color: var(--text-primary);
}

.leaderboard-empty__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.leaderboard-side-card--compact {
  min-height: 108px;
}

.leaderboard-side-card--compact strong {
  color: var(--text-primary);
  font-size: 1.28rem;
}

.leaderboard-side-card--compact small {
  color: var(--text-secondary);
  line-height: 1.55;
}

.leaderboard-shell__chip:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 3px;
}
@media (prefers-reduced-motion: reduce) {
  .leaderboard-shell__chip {
    transition: none;
    transform: none;
  }
}
@media (max-width: 1180px) {
  .leaderboard-shell__head,
  .leaderboard-body {
    grid-template-columns: 1fr;
    display: grid;
  }

  .leaderboard-shell__controls {
    justify-items: start;
  }

  .leaderboard-shell__control-group {
    justify-content: flex-start;
  }
}

@media (max-width: 900px) {
  .leaderboard-podium,
  .leaderboard-row {
    grid-template-columns: 1fr;
  }

  .leaderboard-row {
    justify-items: start;
  }

  .leaderboard-row__trend,
  .leaderboard-row__value {
    justify-content: flex-start;
  }

  .leaderboard-empty__copy {
    flex-direction: column;
  }
}
</style>
