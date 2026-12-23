<template>
  <article class="course-card">
    <router-link
      class="course-card__open"
      :to="to || `/course/${course.id}`"
      :aria-label="summaryLabel"
    >
      <div class="course-card__cover">
        <img
          v-if="coverUrl && !coverError"
          :src="coverUrl"
          :alt="course.title"
          class="course-card__cover-img"
          loading="lazy"
          @error="coverError = true"
        />
        <span v-else class="course-card__cover-plate" aria-hidden="true">
          <BookOpen :size="24" />
        </span>
        <span v-if="firstTag" class="course-card__tag">{{ firstTag }}</span>
      </div>
      <div class="course-card__body">
        <h2>{{ course.title }}</h2>
        <p>
          {{
            course.teacherName ||
            t("studentCoursesPage.fallbacks.unknownTeacher")
          }}
        </p>
        <p>
          {{
            t(
              course.enrolled == null
                ? "studentCoursesPage.workspace.unknown"
                : course.enrolled
                  ? "studentCoursesPage.workspace.enrolled"
                  : "studentCoursesPage.workspace.notEnrolled",
            )
          }}
        </p>
        <p>
          {{
            course.description || t("sharedComponents.courseCard.noDescription")
          }}
        </p>
        <div class="course-card__meta">
          <span
            ><strong>{{
              course.viewCount ?? t("studentCoursesPage.workspace.unknown")
            }}</strong>
            {{ t("sharedComponents.courseCard.views") }}</span
          >
          <span
            ><strong>{{
              course.enrollCount ?? t("studentCoursesPage.workspace.unknown")
            }}</strong>
            {{ t("sharedComponents.courseCard.learners") }}</span
          >
        </div>
        <p
          v-if="course.enrolled && course.progress == null"
          class="course-card__progress-unknown"
        >
          {{ t("studentCoursesPage.workspace.progressUnknown") }}
        </p>
        <div v-if="course.progress != null" class="course-card__footer">
          <el-progress
            :percentage="course.progress ?? 0"
            :stroke-width="6"
            :show-text="false"
            color="var(--primary)"
          />
          <span class="course-card__progress">{{
            t("sharedComponents.courseCard.progress", {
              value: course.progress ?? 0,
            })
          }}</span>
        </div>
      </div>
    </router-link>
    <button
      v-if="auth.isAuthenticated"
      class="course-card__fav icon-btn icon-btn--ghost"
      type="button"
      :class="{ 'is-favored': isFavored }"
      :aria-label="favoriteLabel"
      :aria-pressed="isFavored"
      :disabled="favoriteLoading"
      @click="toggleFav"
    >
      <Star :size="20" />
    </button>
  </article>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { BookOpen, Star } from "lucide-vue-next";
import { ElProgress } from "element-plus";
import http from "../api/http";
import { useAuthStore } from "../store/auth";
import notify from "../utils/notify";
import { useI18n } from "vue-i18n";
import { loadProtectedAsset } from "../utils/protectedAsset";

const props = defineProps({
  to: { type: [String, Object], default: null },
  course: {
    type: Object,
    required: true,
  },
});

const router = useRouter();
const auth = useAuthStore();
const { t } = useI18n();
const favoriteLoading = ref(false);
let favoriteRevision = 0;
let favoriteController;
const accountScope = computed(() =>
  auth.token
    ? `${auth.profile?.id ?? auth.profile?.userId}:${auth.profile?.role}:${auth.accountRevision ?? 0}`
    : "",
);
watch(
  [accountScope, () => props.course.id],
  () => {
    favoriteRevision++;
    favoriteController?.abort();
    favoriteLoading.value = false;
    isFavored.value = false;
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  favoriteRevision++;
  favoriteController?.abort();
});
const isFavored = ref(Boolean(props.course.favored));
const coverUrl = ref("");
const coverError = ref(false);
const loadCover = async (value, _previous, onCleanup) => {
  let active = true;
  let revoke = () => {};
  onCleanup(() => {
    active = false;
    revoke();
  });
  coverUrl.value = "";
  coverError.value = false;
  if (!value) return;
  try {
    const asset = await loadProtectedAsset(value);
    if (!active) {
      asset.revoke();
      return;
    }
    coverUrl.value = asset.url;
    revoke = asset.revoke;
  } catch {
    if (active) coverUrl.value = "";
  }
};

watch(
  [() => props.course.cover, accountScope],
  ([cover], previous, cleanup) => loadCover(cover, previous, cleanup),
  { immediate: true, flush: "sync" },
);

watch(
  () => props.course.favored,
  (val) => {
    isFavored.value = Boolean(val);
  },
);

const toggleFav = async () => {
  if (favoriteLoading.value) return;
  const targetId = props.course.id;
  if (!auth.isAuthenticated) {
    notify.warning(t("sharedComponents.courseCard.loginRequired"));
    router.push("/login");
    return;
  }
  favoriteLoading.value = true;
  const version = ++favoriteRevision;
  favoriteController = new globalThis.AbortController();
  const config = { signal: favoriteController.signal };
  const current = () =>
    version === favoriteRevision && props.course.id === targetId;
  try {
    if (isFavored.value) {
      await http.delete(`/api/fav/${targetId}`, config);
      if (!current()) return;
      isFavored.value = false;
      notify.success(t("sharedComponents.courseCard.favoriteRemoved"));
    } else {
      await http.post(`/api/fav/${targetId}`, undefined, config);
      if (!current()) return;
      isFavored.value = true;
      notify.success(t("sharedComponents.courseCard.favoriteAdded"));
    }
  } catch (error) {
    if (!current()) return;
    console.error("[COURSE-CARD] favorite action failed", error);
    notify.error(
      error.response?.data?.msg ||
        t("sharedComponents.courseCard.favoriteFailed"),
    );
  } finally {
    if (current()) favoriteLoading.value = false;
  }
};

const firstTag = computed(() =>
  String(props.course.tags || "")
    .split(",")[0]
    ?.trim(),
);

const summaryLabel = computed(() =>
  t("courses.card.summary", {
    title: props.course.title,
    progress:
      props.course.progress ?? t("studentCoursesPage.workspace.unknown"),
  }),
);

const favoriteLabel = computed(() =>
  t(
    isFavored.value
      ? "courses.card.favoriteRemove"
      : "courses.card.favoriteAdd",
    {
      title: props.course.title,
    },
  ),
);
</script>

<style scoped>
.course-card {
  position: relative;
  min-width: 0;
  background: var(--surface-1);
  color: var(--text-primary);
  border: 1px solid var(--border-light);
  border-radius: 10px;
  overflow: hidden;
}
.course-card__open {
  display: flex;
  flex-direction: column;
  height: 100%;
  color: inherit;
  text-decoration: none;
  min-width: 0;
}
.course-card__cover {
  height: 112px;
  background: var(--surface-2);
  position: relative;
  overflow: hidden;
  border-bottom: 1px solid var(--border-subtle);
}
.course-card__cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  outline: 1px solid var(--image-outline);
  outline-offset: -1px;
}
.course-card__cover-plate {
  width: 100%;
  height: 100%;
  display: grid;
  place-items: center;
  color: var(--text-tertiary);
}
.course-card__footer :deep(.el-progress) {
  flex: 1;
}
.course-card__tag {
  position: absolute;
  left: 16px;
  bottom: 12px;
  background: var(--surface-1);
  color: var(--text-secondary);
  border-radius: 6px;
  padding: 4px 8px;
  font-size: 0.875rem;
}
.course-card__body {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 20px;
  flex: 1;
  min-width: 0;
}
.course-card h2 {
  font-size: 1.25rem;
  line-height: 1.4;
  margin: 0;
  overflow-wrap: anywhere;
  text-wrap: balance;
}
.course-card p {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.course-card__meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  color: var(--text-secondary);
  font-size: 0.875rem;
  margin-top: auto;
  padding-top: 8px;
}
.course-card__footer {
  display: flex;
  align-items: center;
  gap: 12px;
  color: var(--text-secondary);
  font-size: 0.875rem;
}
.course-card__progress {
  min-width: 55px;
  font-variant-numeric: tabular-nums;
}
.course-card__fav {
  position: absolute;
  right: 12px;
  top: 12px;
  border: 1px solid var(--border-light);
  border-radius: 8px;
  background: var(--surface-1);
  color: var(--primary);
  height: 44px;
  width: 44px;
  display: grid;
  place-items: center;
  cursor: pointer;
}
.course-card__fav.is-favored {
  background: var(--primary-light);
}
.course-card__fav:disabled {
  cursor: wait;
}
.course-card:hover {
  border-color: var(--primary);
}
.course-card__open:focus-visible,
.course-card__fav:focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: -3px;
}
</style>
