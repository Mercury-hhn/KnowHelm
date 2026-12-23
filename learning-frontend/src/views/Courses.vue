<template>
  <section class="courses-page" aria-labelledby="courses-title">
    <header>
      <p class="eyebrow">{{ t("studentCoursesPage.hero.title") }}</p>
      <h1 id="courses-title">{{ t("studentCoursesPage.workspace.title") }}</h1>
      <p>{{ t("studentCoursesPage.hero.subtitle") }}</p>
    </header>
    <form
      class="course-toolbar"
      @submit.prevent="changeQuery({ kw: keyword, tag, page: 1 })"
    >
      <label
        >{{ t("studentCoursesPage.filters.searchAria")
        }}<el-input
          v-model="keyword"
          clearable
          :placeholder="t('studentCoursesPage.filters.searchPlaceholder')"
      /></label>
      <label
        >{{ t("studentCoursesPage.workspace.tag")
        }}<el-input
          v-model="tag"
          clearable
          @keyup.enter="changeQuery({ tag, page: 1 })"
      /></label>
      <label
        >{{ t("studentCoursesPage.workspace.sort")
        }}<el-select
          :model-value="sort"
          popper-class="course-entry-sort-popup"
          @change="(value) => changeQuery({ sort: value, page: 1 })"
        >
          <el-option
            v-for="opt in sortOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select></label
      >
      <el-button native-type="submit" type="primary">{{
        t("studentCoursesPage.workspace.search")
      }}</el-button>
    </form>
    <div
      class="course-filter"
      role="group"
      :aria-label="t('studentCoursesPage.workspace.enrollmentFilter')"
    >
      <el-button
        v-for="value in ['all', 'enrolled', 'ongoing', 'completed', 'pending']"
        :key="value"
        :type="filter === value ? 'primary' : 'default'"
        :aria-pressed="filter === value"
        :disabled="value !== 'all' && enrollmentError"
        @click="
          changeQuery({ filter: value === 'all' ? undefined : value, page: 1 })
        "
        ><span
          v-if="filter === value"
          class="course-filter__check"
          aria-hidden="true"
          >✓</span
        >{{ t(`studentCoursesPage.filters.${value}`) }}</el-button
      >
    </div>
    <el-alert
      v-if="enrollmentError"
      type="warning"
      show-icon
      :closable="false"
      :title="t('studentCoursesPage.workspace.enrollmentUnknown')"
    >
      <template #default>
        <el-button size="small" @click="loadCourses">{{
          t("common.retry")
        }}</el-button>
      </template>
    </el-alert>
    <el-alert
      v-if="rerankError"
      type="warning"
      show-icon
      :closable="false"
      :title="t('studentCoursesPage.workspace.rerankFailed')"
    />
    <div class="courses-spin-wrap" :aria-busy="loading">
      <section v-if="loadError" role="alert" class="course-state">
        <h2>
          {{
            loadError === "progress"
              ? t("studentCoursesPage.workspace.progressUnavailable")
              : loadError === "permission"
                ? t("studentCoursesPage.workspace.permission")
                : t("studentCoursesPage.messages.loadFailed")
          }}
        </h2>
        <el-button @click="loadCourses">{{ t("common.retry") }}</el-button>
        <el-button
          v-if="loadError === 'progress'"
          @click="changeQuery({ filter: undefined, page: 1 })"
          >{{ t("studentCoursesPage.workspace.clear") }}</el-button
        >
      </section>
      <template v-else>
        <p class="course-result" aria-live="polite">
          {{
            t("studentCoursesPage.workspace.results", {
              count: total ?? courses.length,
            })
          }}
        </p>
        <section
          v-if="courses.length"
          class="course-grid"
          :aria-label="t('studentCoursesPage.hero.title')"
        >
          <CourseCard
            v-for="course in courses"
            :key="course.id"
            :course="course"
            :to="{
              path: `/course/${course.id}`,
              query: { returnTo: route.fullPath },
            }"
          />
        </section>
        <el-empty
          v-else-if="!loading"
          :description="t('studentCoursesPage.empty.title')"
        >
          <el-button
            @click="
              changeQuery({ kw: '', tag: '', filter: undefined, page: 1 })
            "
            >{{ t("studentCoursesPage.workspace.clear") }}</el-button
          >
        </el-empty>
        <el-pagination
          v-if="total != null && total > pageSize"
          :current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="prev, pager, next"
          @current-change="(value) => changeQuery({ page: value })"
        />
        <el-alert
          v-if="pagingUnavailable"
          type="warning"
          :closable="false"
          :title="t('studentCoursesPage.workspace.pagingUnavailable')"
        />
      </template>
    </div>
  </section>
</template>
<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import {
  ElAlert,
  ElButton,
  ElEmpty,
  ElInput,
  ElOption,
  ElPagination,
  ElSelect,
} from "element-plus";
import { fetchCourses, fetchEnrolledCourses } from "@/api/courseApi";
import { useAuthStore } from "@/store/auth";
import { requestRerank } from "@/utils/aiRerank";
import CourseCard from "@/components/CourseCard.vue";
const { t } = useI18n();
const route = useRoute(),
  router = useRouter(),
  auth = useAuthStore();
const courses = ref([]),
  total = ref(null),
  loading = ref(false),
  loadError = ref(""),
  enrollmentError = ref(false),
  pagingUnavailable = ref(false),
  reranking = ref(false),
  rerankError = ref(false);
const keyword = ref(""),
  tag = ref("");
const pageSize = 12;
const page = computed(() =>
  Math.max(1, Math.floor(Number(route.query.page) || 1)),
);
const filter = computed(() =>
  ["enrolled", "ongoing", "completed", "pending"].includes(route.query.filter)
    ? route.query.filter
    : "all",
);
const sort = computed(() =>
  route.query.sort === "latest" || route.query.sort === "hot"
    ? route.query.sort
    : "ai",
);
const sortOptions = computed(() =>
  ["ai", "latest", "hot"].map((value) => ({
    value,
    label: t(`studentCoursesPage.workspace.${value}`),
  })),
);
const identity = computed(() =>
  auth.token
    ? `${auth.profile?.id ?? auth.profile?.userId}:${auth.profile?.role}:${auth.accountRevision ?? 0}`
    : "",
);
let revision = 0,
  controller,
  disposed = false;
const changeQuery = (values) => {
  const query = { ...route.query, ...values };
  for (const key of ["kw", "tag", "sort", "page", "filter"])
    if (
      !query[key] ||
      (key === "page" && Number(query[key]) === 1) ||
      (key === "sort" && query[key] === "ai")
    )
      delete query[key];
  return router.push({ path: "/courses", query });
};
const loadCourses = async () => {
  const version = ++revision;
  controller?.abort();
  controller = new globalThis.AbortController();
  const current = () =>
    !disposed && version === revision && Boolean(identity.value);
  courses.value = [];
  total.value = null;
  loadError.value = "";
  enrollmentError.value = false;
  pagingUnavailable.value = false;
  reranking.value = false;
  rerankError.value = false;
  keyword.value = String(route.query.kw || "");
  tag.value = String(route.query.tag || "");
  if (!identity.value) {
    loading.value = false;
    return;
  }
  loading.value = true;
  const config = {
    signal: controller.signal,
    timeout: 10000,
    silentHttpError: true,
  };
  const scoped = filter.value !== "all";
  const results = await Promise.allSettled([
    fetchCourses(
      {
        kw: keyword.value || undefined,
        tag: tag.value || undefined,
        sort: sort.value === "ai" ? "latest" : sort.value,
        page: scoped ? 1 : page.value,
        size: scoped ? 100 : pageSize,
      },
      config,
    ),
    fetchEnrolledCourses(config),
  ]);
  if (!current()) return;
  const [list, enrollments] = results;
  enrollmentError.value = enrollments.status !== "fulfilled";
  if (list.status === "rejected") {
    loadError.value =
      list.reason?.response?.status === 403 ? "permission" : "error";
    loading.value = false;
    return;
  }
  const payload = list.value.data?.data;
  let records = Array.isArray(payload) ? payload : payload?.records;
  if (!Array.isArray(records)) {
    loadError.value = "error";
    loading.value = false;
    return;
  }
  const count = payload?.total;
  const validPage =
    typeof count === "number" &&
    Number.isFinite(count) &&
    count >= records.length &&
    records.length <= (scoped ? 100 : pageSize);
  total.value = validPage ? count : null;
  pagingUnavailable.value = !validPage;
  const enrolled =
    enrollments.status === "fulfilled" &&
    Array.isArray(enrollments.value.data?.data)
      ? enrollments.value.data.data
      : null;
  enrollmentError.value = !enrolled;
  if (scoped && validPage && enrolled) {
    try {
      for (let next = 2; records.length < count; next++) {
        const response = await fetchCourses(
          {
            kw: keyword.value || undefined,
            tag: tag.value || undefined,
            sort: sort.value === "ai" ? "latest" : sort.value,
            page: next,
            size: 100,
          },
          config,
        );
        if (!current()) return;
        const batch = response.data?.data?.records;
        if (!Array.isArray(batch) || !batch.length || batch.length > 100)
          throw new Error("Incomplete course collection");
        records = records.concat(batch);
      }
      if (
        new Set(records.map((item) => String(item.id))).size !== count ||
        records.length !== count
      )
        throw new Error("Unstable course collection");
    } catch {
      if (!current()) return;
      loadError.value = "error";
      loading.value = false;
      return;
    }
  }
  let merged = records.map((course) => {
    const found = enrolled?.find(
      (item) => String(item.courseId ?? item.id) === String(course.id),
    );
    return {
      ...course,
      enrolled: enrolled ? Boolean(found) : null,
      progress:
        typeof found?.progress === "number" &&
        Number.isFinite(found.progress) &&
        found.progress >= 0 &&
        found.progress <= 100
          ? found.progress
          : null,
    };
  });
  if (scoped) {
    if (
      ["ongoing", "completed"].includes(filter.value) &&
      merged.some((item) => item.enrolled && item.progress == null)
    ) {
      loadError.value = "progress";
      loading.value = false;
      return;
    }
    if (!validPage || !enrolled) {
      merged = [];
      total.value = null;
    } else {
      merged = merged.filter((item) =>
        filter.value === "enrolled"
          ? item.enrolled
          : filter.value === "pending"
            ? !item.enrolled
            : filter.value === "completed"
              ? item.enrolled && item.progress != null && item.progress >= 100
              : item.enrolled && item.progress != null && item.progress < 100,
      );
      total.value = merged.length;
      merged = merged.slice((page.value - 1) * pageSize, page.value * pageSize);
    }
  }
  courses.value = merged;
  loading.value = false;
  if (sort.value === "ai" && merged.length >= 2) {
    void rerank(version);
  }
};
const rerank = async (expectedVersion = revision) => {
  if (reranking.value || courses.value.length < 2) return;
  const version = expectedVersion;
  reranking.value = true;
  rerankError.value = false;
  try {
    const result = await requestRerank(
      "student:courses:list",
      courses.value.map((item) => ({
        ...item,
        baseScore: null,
        aiScore: null,
      })),
    );
    if (disposed || version !== revision) return;
    if (result.status === "error" || !Array.isArray(result.reranked)) {
      rerankError.value = true;
      return;
    }
    const order = new Map(
      result.reranked.map((item, index) => [String(item.id), index]),
    );
    courses.value = [...courses.value].sort(
      (a, b) =>
        (order.get(String(a.id)) ?? Infinity) -
        (order.get(String(b.id)) ?? Infinity),
    );
  } catch {
    if (version === revision && !disposed) rerankError.value = true;
  } finally {
    if (version === revision && !disposed) reranking.value = false;
  }
};
watch([() => route.fullPath, identity], loadCourses, {
  immediate: true,
  flush: "sync",
});
onBeforeUnmount(() => {
  disposed = true;
  revision++;
  controller?.abort();
});
</script>
<style scoped>
.courses-page {
  font-size: 1rem;
  display: grid;
  gap: 24px;
  color: var(--text-primary);
  max-width: 1320px;
  margin: auto;
  padding: 24px;
  min-width: 0;
}
.courses-page h1 {
  font-family: var(--font-serif);
  font-size: 1.875rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  line-height: 1.28;
  margin: 6px 0 8px;
  overflow-wrap: anywhere;
  text-wrap: balance;
}
.courses-page header p {
  color: var(--text-secondary);
  margin: 0;
  max-width: 70ch;
  line-height: 1.6;
}
.eyebrow {
  color: var(--color-seal) !important;
  font-size: var(--font-size-xs);
  font-weight: 600;
  letter-spacing: 0.02em;
}
.course-toolbar {
  display: flex;
  gap: 16px;
  align-items: end;
  flex-wrap: wrap;
  padding: 16px 20px;
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-1);
}
.course-toolbar label {
  display: grid;
  gap: 8px;
  flex: 1;
  min-width: 140px;
  font-size: var(--font-size-xs);
  font-weight: 600;
  color: var(--text-secondary);
}
.course-toolbar label:first-child {
  flex: 2;
}
.course-toolbar :deep(.el-select) {
  width: 100%;
}
.courses-page :deep(.el-input),
.courses-page :deep(.el-button),
.courses-page :deep(.el-select),
.courses-page :deep(.el-pagination),
.courses-spin-wrap {
  font-size: 1rem;
}
.course-toolbar :deep(.el-select__wrapper) {
  min-height: 44px;
}
.courses-page :deep(.el-button) {
  height: auto;
  white-space: normal;
}
.courses-page :deep(.course-card__footer) {
  flex-wrap: wrap;
}
.courses-page :deep(.course-card__progress) {
  overflow-wrap: anywhere;
}
.course-toolbar :deep(.el-input__wrapper),
.course-toolbar :deep(.el-select__wrapper),
.course-toolbar :deep(.el-button) {
  min-height: 44px;
}
.course-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 20px;
}
.course-result {
  color: var(--text-secondary);
}
.course-state {
  padding: 40px 20px;
  background: var(--surface-1);
}
.courses-page :deep(.el-pagination) {
  margin-top: 24px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.courses-page :deep(a:focus-visible),
.courses-page :deep(button:focus-visible) {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
@media (max-width: 1000px) {
  .course-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 600px) {
  .courses-page {
    padding: 16px;
    gap: 16px;
  }
  .course-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .course-toolbar {
    padding: 16px;
  }
  .course-toolbar label {
    flex-basis: 100%;
  }
  .course-toolbar :deep(.el-button) {
    flex: 1;
  }
}
.course-filter {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.course-filter :deep(.el-button) {
  min-height: 44px;
  height: auto;
  white-space: normal;
}
.course-filter__check {
  margin-inline-end: 0.375rem;
  font-weight: 700;
}
</style>

<style>
.course-entry-sort-popup .el-select-dropdown__item {
  font-size: 1rem;
  line-height: 1.5;
  white-space: normal;
  overflow-wrap: anywhere;
  height: auto;
  padding-block: 6px;
}
</style>
