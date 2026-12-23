import { ref, computed } from "vue";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import http from "../api/http";
import notify from "../utils/notify";
import { useAuthStore } from "../store/auth";

/**
 * 课程管理 Composable
 * 提取自 Teach.vue 的课程相关业务逻辑
 */
export function useTeachCourses() {
  const { t } = useI18n();
  const auth = useAuthStore();

  // 状态
  const courseList = ref([]);
  const coursesLoading = ref(false);
  const courseCreating = ref(false);
  const coverUploadLoading = ref(false);
  const managementCourseId = ref("");

  // 计算属性
  const currentTeacherId = computed(() => {
    const id = auth.profile?.id;
    return id == null ? null : Number(id);
  });

  const isAdmin = computed(() => auth.isAdmin);
  const isTeacherOnly = computed(() => auth.profile?.role === "TEACHER");

  const managedCourseList = computed(() => {
    if (isAdmin.value || !isTeacherOnly.value) {
      return courseList.value;
    }
    const teacherId = currentTeacherId.value;
    if (teacherId == null) {
      return [];
    }
    return courseList.value.filter(
      (course) => Number(course.teacherId) === teacherId,
    );
  });

  const courseOptions = computed(() =>
    managedCourseList.value.map((course) => ({
      value: String(course.id),
      label:
        course.title || t("teach.courses.options.untitled", { id: course.id }),
    })),
  );

  // 加载课程列表
  const loadCourses = async () => {
    coursesLoading.value = true;
    try {
      const { data } = await http.get("/api/courses", {
        params: { page: 1, size: 50 },
      });
      const rawCourses = data.data?.records || data.data || [];
      courseList.value = rawCourses.map((item) => ({
        ...item,
        cover: item.cover || "",
        coverVariants: item.coverVariants || {},
      }));

      const accessibleCourses = managedCourseList.value;
      console.info(
        "[useTeachCourses] Loaded course list",
        courseList.value.length,
        "| accessible",
        accessibleCourses.length,
      );

      // 自动选择第一个可访问的课程
      if (accessibleCourses.length) {
        const firstId = String(accessibleCourses[0].id);
        if (!managementCourseId.value) {
          managementCourseId.value = firstId;
        } else if (
          !accessibleCourses.some(
            (item) => String(item.id) === String(managementCourseId.value),
          )
        ) {
          managementCourseId.value = firstId;
        }
      } else {
        managementCourseId.value = "";
      }

      return courseList.value;
    } catch (error) {
      console.error("[useTeachCourses] load courses failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.courses.loadFailed"),
      );
      throw error;
    } finally {
      coursesLoading.value = false;
    }
  };

  // 创建课程
  const createCourse = async (courseData) => {
    if (!courseData.title?.trim()) {
      notify.warning(t("teach.messages.courses.nameRequired"));
      return null;
    }

    courseCreating.value = true;
    try {
      const { data } = await http.post("/api/courses", {
        title: courseData.title.trim(),
        description: courseData.description?.trim() || "",
        tags: courseData.tags?.trim() || "",
        cover: courseData.cover?.trim() || "",
      });

      const created = data.data;
      if (created?.id) {
        managementCourseId.value = String(created.id);
      }

      console.info("[useTeachCourses] Created course", created?.id);
      notify.success(t("teach.messages.courses.publishSuccess"));

      await loadCourses();
      return created;
    } catch (error) {
      console.error("[useTeachCourses] publish course failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.courses.publishFailed"),
      );
      throw error;
    } finally {
      courseCreating.value = false;
    }
  };

  // 更新课程
  const updateCourse = async (courseId, courseData) => {
    if (!courseData.title?.trim()) {
      notify.warning(t("teach.messages.courses.nameRequired"));
      return null;
    }

    try {
      await http.put("/api/courses", {
        id: courseId,
        title: courseData.title.trim(),
        description: courseData.description?.trim() || "",
        tags: courseData.tags?.trim() || "",
        cover: courseData.cover === "" ? "" : courseData.cover?.trim() || "",
      });

      console.info("[useTeachCourses] Updated course", courseId);
      notify.success(t("teach.messages.courses.updateSuccess"));

      await loadCourses();
      return true;
    } catch (error) {
      console.error("[useTeachCourses] update course failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.courses.updateFailed"),
      );
      throw error;
    }
  };

  // 删除课程
  const deleteCourse = async (courseId) => {
    try {
      await http.delete("/api/courses/" + courseId);
      console.info("[useTeachCourses] Deleted course", courseId);
      notify.success(t("teach.messages.courses.deleteSuccess"));

      await loadCourses();
      return true;
    } catch (error) {
      console.error("[useTeachCourses] delete course failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.courses.deleteFailed"),
      );
      throw error;
    }
  };

  // 上传课程封面
  const uploadCourseCover = async (file) => {
    if (!file) {
      throw new Error(t("teach.errors.missingFile"));
    }

    const formData = new FormData();
    formData.append("file", file);
    coverUploadLoading.value = true;

    try {
      const { data } = await http.post("/api/courses/cover", formData, {
        headers: { "Content-Type": "multipart/form-data" },
      });

      const payload = data.data || {};
      notify.success(t("teach.messages.courses.coverUploadSuccess"));

      return {
        url: payload.url || "",
        variants: payload.variants || {},
      };
    } catch (error) {
      console.error("[useTeachCourses] course cover upload failed", error);
      notify.error(
        error.response?.data?.msg ||
          t("teach.messages.courses.coverUploadFailed"),
      );
      throw error;
    } finally {
      coverUploadLoading.value = false;
    }
  };

  return {
    // 状态
    courseList,
    coursesLoading,
    courseCreating,
    coverUploadLoading,
    managementCourseId,

    // 计算属性
    managedCourseList,
    courseOptions,

    // 方法
    loadCourses,
    createCourse,
    updateCourse,
    deleteCourse,
    uploadCourseCover,
  };
}
