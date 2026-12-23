import { ref } from "vue";
import { useI18n } from "vue-i18n";
import http from "../api/http";
import notify from "../utils/notify";

/**
 * 作业管理 Composable
 * 提取自 Teach.vue 的作业相关业务逻辑
 */
export function useTeachAssignments() {
  const { t } = useI18n();

  // 状态
  const assignments = ref([]);
  const assignmentsLoading = ref(false);
  const assignmentCreating = ref(false);

  // 按截止日期排序作业
  const sortAssignmentsByDeadline = (list) => {
    return [...list].sort((a, b) => {
      const aDeadline = a.deadline || a.createdAt || "";
      const bDeadline = b.deadline || b.createdAt || "";
      if (!aDeadline) return 1;
      if (!bDeadline) return -1;
      return aDeadline.localeCompare(bDeadline);
    });
  };

  // 加载作业列表
  const loadAssignments = async () => {
    assignmentsLoading.value = true;
    try {
      const { data } = await http.get("/api/assignments/teaching");
      const payload = Array.isArray(data.data) ? data.data : [];

      const normalized = payload.map((item) => {
        const submissionCount = Number(item.submissionCount || 0);
        const gradedCount = Number(item.gradedCount || 0);
        const ungradedCount = Math.max(0, submissionCount - gradedCount);
        return {
          ...item,
          submissionCount,
          gradedCount,
          ungradedCount,
          deadline: item.deadline || item.createdAt || "",
        };
      });

      assignments.value = sortAssignmentsByDeadline(normalized);
      console.info(
        "[useTeachAssignments] Loaded assignments",
        assignments.value.length,
      );

      return assignments.value;
    } catch (error) {
      console.error("[useTeachAssignments] load assignments failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.assignments.loadFailed"),
      );
      throw error;
    } finally {
      assignmentsLoading.value = false;
    }
  };

  // 创建作业
  const createAssignment = async (assignmentData) => {
    if (!assignmentData.title?.trim() || !assignmentData.courseId) {
      notify.warning(t("teach.messages.assignments.titleCourseRequired"));
      return null;
    }

    assignmentCreating.value = true;
    try {
      const { data } = await http.post("/api/assignments", {
        title: assignmentData.title.trim(),
        description: assignmentData.description?.trim() || "",
        deadline: assignmentData.deadline || null,
        courseId: Number(assignmentData.courseId),
        classId: assignmentData.classId ? Number(assignmentData.classId) : null,
      });

      const created = data.data;
      console.info("[useTeachAssignments] Created assignment", created?.id);
      notify.success(t("teach.messages.assignments.publishSuccess"));

      await loadAssignments();
      return created;
    } catch (error) {
      console.error("[useTeachAssignments] create assignment failed", error);
      notify.error(
        error.response?.data?.msg ||
          t("teach.messages.assignments.publishFailed"),
      );
      throw error;
    } finally {
      assignmentCreating.value = false;
    }
  };

  // 更新作业
  const updateAssignment = async (assignmentId, assignmentData) => {
    if (!assignmentData.title?.trim() || !assignmentData.courseId) {
      notify.warning(t("teach.messages.assignments.titleCourseRequired"));
      return null;
    }

    try {
      await http.put(`/api/assignments/${assignmentId}`, {
        title: assignmentData.title.trim(),
        description: assignmentData.description?.trim() || "",
        deadline: assignmentData.deadline || null,
        courseId: Number(assignmentData.courseId),
        classId: assignmentData.classId ? Number(assignmentData.classId) : null,
      });

      console.info("[useTeachAssignments] Updated assignment", assignmentId);
      notify.success(t("teach.messages.assignments.updateSuccess"));

      await loadAssignments();
      return true;
    } catch (error) {
      console.error("[useTeachAssignments] update assignment failed", error);
      notify.error(
        error.response?.data?.msg ||
          t("teach.messages.assignments.updateFailed"),
      );
      throw error;
    }
  };

  // 删除作业
  const deleteAssignment = async (assignmentId) => {
    try {
      await http.delete("/api/assignments/" + assignmentId);
      console.info("[useTeachAssignments] Deleted assignment", assignmentId);
      notify.success(t("teach.messages.assignments.deleteSuccess"));

      await loadAssignments();
      return true;
    } catch (error) {
      console.error("[useTeachAssignments] delete assignment failed", error);
      notify.error(
        error.response?.data?.msg ||
          t("teach.messages.assignments.deleteFailed"),
      );
      throw error;
    }
  };

  // 加载作业提交记录
  const loadSubmissions = async (assignmentId) => {
    try {
      const { data } = await http.get(
        `/api/assignments/${assignmentId}/submissions`,
      );
      return data.data || [];
    } catch (error) {
      console.error("[useTeachAssignments] load submissions failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.submissions.loadFailed"),
      );
      throw error;
    }
  };

  return {
    // 状态
    assignments,
    assignmentsLoading,
    assignmentCreating,

    // 方法
    loadAssignments,
    createAssignment,
    updateAssignment,
    deleteAssignment,
    loadSubmissions,
    sortAssignmentsByDeadline,
  };
}
