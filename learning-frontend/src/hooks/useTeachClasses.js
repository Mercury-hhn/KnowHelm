import { onScopeDispose, ref, watch } from "vue";
import { useAuthStore } from "../store/auth";
import { useI18n } from "vue-i18n";
import http from "../api/http";
import notify from "../utils/notify";
import {
  prepareTeachingWrite,
  sendTeachingWrite,
  teachingWriteErrorKey,
} from "../utils/teachingWrites";

/**
 * 班级管理 Composable
 * 提取自 Teach.vue 的班级相关业务逻辑
 */
export function useTeachClasses() {
  const { t } = useI18n();
  const auth = useAuthStore();
  let epoch = 0;
  let disposed = false;
  let listRequest = 0;
  const current = (version) => !disposed && version === epoch;
  onScopeDispose(() => {
    disposed = true;
    epoch += 1;
  });

  // 状态
  const classList = ref([]);
  const classesLoading = ref(false);
  const classCreating = ref(false);

  watch(
    [
      () => auth.accountRevision,
      () => auth.profile?.id,
      () => auth.isAuthenticated,
    ],
    () => {
      epoch += 1;
      listRequest += 1;
      classList.value = [];
      classesLoading.value = false;
      classCreating.value = false;
    },
    { flush: "sync" },
  );

  // 加载班级列表
  const loadClasses = async () => {
    const version = epoch;
    const request = ++listRequest;
    classesLoading.value = true;
    try {
      const { data } = await http.get("/api/classes/teaching");
      if (!current(version) || request !== listRequest) return [];
      classList.value = data.data || [];
      if (!current(version)) return null;
      console.info(
        "[useTeachClasses] Loaded class list",
        classList.value.length,
      );

      return classList.value;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] load classes failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.classes.loadFailed"),
      );
      throw error;
    } finally {
      if (current(version) && request === listRequest)
        classesLoading.value = false;
    }
  };

  // 创建班级
  const createClass = async (classData) => {
    const version = epoch;
    if (!classData.name?.trim()) {
      notify.warning(t("teach.messages.classes.nameRequired"));
      return null;
    }

    classCreating.value = true;
    try {
      const write = prepareTeachingWrite({
        actorId: auth.profile?.id,
        operation: "CLASS_CREATE",
        payload: {
          name: classData.name.trim(),
          description: classData.description?.trim() || "",
          teacherId: classData.teacherId ? Number(classData.teacherId) : null,
        },
      });
      const created = await sendTeachingWrite(write);
      if (!current(version)) return null;
      console.info("[useTeachClasses] Created class", created?.id);
      notify.success(t("teach.messages.classes.createSuccess"));

      try {
        await loadClasses();
      } catch {
        // The POST is confirmed; loadClasses reports this separate read failure.
      }
      if (!current(version)) return null;
      return created;
    } catch (error) {
      if (!current(version)) return null;
      if (error.confirmedResult) {
        notify.error(t(teachingWriteErrorKey(error)));
        return error.confirmedResult;
      }
      const status = Number(
        error?.response?.status || error?.response?.data?.code,
      );
      if (
        error.writeOutcomeUnknown ||
        (!error.teachingWriteCode && !error?.response) ||
        status >= 500 ||
        Number(error?.response?.data?.code) >= 500
      ) {
        error.writeOutcomeUnknown = true;
        try {
          await loadClasses();
        } catch {
          /* Keep the original unknown write outcome. */
        }
      }
      if (!current(version)) return false;
      if (error.teachingWriteCode)
        error.message = t(teachingWriteErrorKey(error));
      console.error("[useTeachClasses] create class failed", error);
      notify.error(
        error.teachingWriteCode
          ? t(teachingWriteErrorKey(error))
          : error.response?.data?.msg ||
              t("teach.messages.classes.createFailed"),
      );
      throw error;
    } finally {
      if (current(version)) classCreating.value = false;
    }
  };

  // 更新班级
  const updateClass = async (classId, classData) => {
    const version = epoch;
    if (!classData.name?.trim()) {
      notify.warning(t("teach.messages.classes.nameRequired"));
      return null;
    }

    try {
      await http.put(`/api/classes/${classId}`, {
        name: classData.name.trim(),
        description: classData.description?.trim() || "",
        teacherId: classData.teacherId ? Number(classData.teacherId) : null,
      });

      if (!current(version)) return null;
      console.info("[useTeachClasses] Updated class", classId);
      notify.success(t("teach.messages.classes.updateSuccess"));

      await loadClasses();
      return true;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] update class failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.classes.updateFailed"),
      );
      throw error;
    }
  };

  // 删除班级
  const deleteClass = async (classId) => {
    const version = epoch;
    try {
      await http.delete(`/api/classes/${classId}`);
      if (!current(version)) return null;
      console.info("[useTeachClasses] Deleted class", classId);
      notify.success(t("teach.messages.classes.deleteSuccess"));

      await loadClasses();
      return true;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] delete class failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.classes.deleteFailed"),
      );
      throw error;
    }
  };

  // 加载班级成员
  const loadClassMembers = async (classId) => {
    const version = epoch;
    try {
      const { data } = await http.get(`/api/classes/${classId}/members`);
      if (!current(version)) return [];
      return data.data || [];
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] load class members failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.members.loadFailed"),
      );
      throw error;
    }
  };

  // 添加班级成员
  const addClassMember = async (classId, userId, role = "STUDENT") => {
    const version = epoch;
    try {
      await http.post(`/api/classes/${classId}/members`, {
        userId,
        role,
      });

      if (!current(version)) return null;
      console.info("[useTeachClasses] Added member to class", classId, userId);
      notify.success(t("teach.messages.members.addSuccess"));
      return true;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] add member failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.members.addFailed"),
      );
      throw error;
    }
  };

  // 移除班级成员
  const removeClassMember = async (classId, memberId) => {
    const version = epoch;
    try {
      await http.delete(`/api/classes/${classId}/members/${memberId}`);
      if (!current(version)) return null;
      console.info(
        "[useTeachClasses] Removed member from class",
        classId,
        memberId,
      );
      notify.success(t("teach.messages.members.removeSuccess"));
      return true;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] remove member failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.members.removeFailed"),
      );
      throw error;
    }
  };

  // 更新成员昵称
  const updateClassMemberNickname = async (classId, memberId, nickname) => {
    const version = epoch;
    try {
      const { data } = await http.put(
        `/api/classes/${classId}/members/${memberId}/nickname`,
        {
          nickname: nickname?.trim() || "",
        },
      );
      if (!current(version)) return null;
      notify.success(t("teach.messages.members.nicknameUpdated"));
      return data.data || null;
    } catch (error) {
      if (!current(version)) return null;
      console.error("[useTeachClasses] update member nickname failed", error);
      notify.error(
        error.response?.data?.msg || t("teach.messages.members.nicknameFailed"),
      );
      throw error;
    }
  };

  return {
    // 状态
    classList,
    classesLoading,
    classCreating,

    // 方法
    loadClasses,
    createClass,
    updateClass,
    deleteClass,
    loadClassMembers,
    addClassMember,
    removeClassMember,
    updateClassMemberNickname,
  };
}
