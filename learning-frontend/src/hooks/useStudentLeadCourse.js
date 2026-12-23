import { computed, ref, onScopeDispose, watch } from "vue";
import { translate as t } from "@/i18n";
import { fetchEnrolledCourses } from "@/api/courseApi";
import { useAuthStore } from "@/store/auth";
import { selectLeadCourse } from "@/utils/courseSelection";

export function useStudentLeadCourse() {
  const auth = useAuthStore();
  const leadCourseLoading = ref(false);
  const leadCourseError = ref(false);
  const courses = ref([]);
  let requestRevision = 0;
  let disposed = false;
  onScopeDispose(() => {
    disposed = true;
    requestRevision++;
  });

  const leadCourse = computed(() => {
    return selectLeadCourse(courses.value);
  });

  const leadCourseName = computed(
    () =>
      String(leadCourse.value?.title || "").trim() ||
      t("common.noEnrolledCourse"),
  );

  const leadCourseDetailTo = computed(() =>
    leadCourse.value?.id ? `/course/${leadCourse.value.id}` : "/courses",
  );

  const leadCoursePathTo = computed(() =>
    leadCourse.value?.id
      ? {
          path: "/learning-path",
          query: { courseId: String(leadCourse.value.id) },
        }
      : "/learning-path",
  );

  const loadLeadCourse = async () => {
    if (disposed || !auth.isAuthenticated) return;
    const revision = ++requestRevision;
    const isCurrent = () => !disposed && revision === requestRevision;
    leadCourseLoading.value = true;
    leadCourseError.value = false;
    try {
      const { data } = await fetchEnrolledCourses({ timeout: 10000 });
      if (!isCurrent()) return;
      const records = data?.data;
      courses.value = Array.isArray(records) ? records : [];
    } catch (error) {
      if (!isCurrent()) return;
      courses.value = [];
      leadCourseError.value = true;
      console.warn("[StudentLeadCourse] load failed:", error);
    } finally {
      if (isCurrent()) leadCourseLoading.value = false;
    }
  };

  watch(
    () => [auth.accountRevision, auth.profile?.id, auth.isAuthenticated],
    () => {
      requestRevision++;
      courses.value = [];
      leadCourseError.value = false;
      leadCourseLoading.value = false;
      if (auth.isAuthenticated) void loadLeadCourse();
    },
    { flush: "sync" },
  );

  return {
    courses,
    leadCourse,
    leadCourseName,
    leadCourseDetailTo,
    leadCoursePathTo,
    leadCourseLoading,
    leadCourseError,
    loadLeadCourse,
  };
}
