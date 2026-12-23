import { onScopeDispose, reactive, ref, watch } from "vue";
import { useAuthStore } from "@/store/auth";
import { useI18n } from "vue-i18n";
import http from "@/api/http";
import notify, { confirmAction } from "@/utils/notify";
import {
  prepareTeachingWrite,
  sendTeachingWrite,
  teachingWriteErrorKey,
} from "@/utils/teachingWrites";

export const createAiDefaults = () => ({
  enabled: false,
  personaName: "",
  personaDescription: "",
  tone: "professional",
  expertiseLevel: 4,
  friendlinessLevel: 3,
  citationPreference: 3,
  knowledgeOutline: "",
  responseGuidelines: "",
  sampleQuestions: "",
});

export const normalizeCourseStatus = (status) => {
  if (status === null || status === undefined) return "UNKNOWN";
  if (typeof status === "number")
    return { 0: "DRAFT", 1: "ACTIVE", 2: "COMPLETED" }[status] || "UNKNOWN";

  const normalized = String(status).toUpperCase();
  if (normalized === "0") return "DRAFT";
  if (normalized === "1") return "ACTIVE";
  if (normalized === "2") return "COMPLETED";
  if (normalized === "PUBLISHED") return "ACTIVE";
  if (normalized === "ARCHIVED") return "COMPLETED";
  return normalized;
};

export const normalizeSection = (item, index = 0, t) => ({
  ...item,
  sort: Number(item?.sort) || index + 1,
  title:
    item?.title ||
    t("teach.courseManager.sections.untitled", { index: index + 1 }),
});

export function useTeachCourseWorkspace() {
  const { t } = useI18n();
  const auth = useAuthStore();
  let epoch = 0;
  let disposed = false;
  let coursesRequest = 0;
  let sectionsRequest = 0;
  let aiRequest = 0;
  let aiReadbackRequest = 0;
  const current = (version) => !disposed && version === epoch;
  onScopeDispose(() => {
    disposed = true;
    epoch += 1;
  });

  const courses = ref([]);
  const coursesLoading = ref(false);
  const sections = ref([]);
  const sectionsLoading = ref(false);
  const sectionSaving = ref(false);
  const aiLoading = ref(false);
  const aiSaving = ref(false);
  const aiWriteUncertain = ref(false);
  const aiReadbackFailed = ref(false);
  const aiReadback = ref(null);
  const aiForm = reactive(createAiDefaults());

  watch(
    [
      () => auth.accountRevision,
      () => auth.profile?.id,
      () => auth.isAuthenticated,
    ],
    () => {
      epoch += 1;
      coursesRequest += 1;
      sectionsRequest += 1;
      aiRequest += 1;
      aiReadbackRequest += 1;
      aiWriteUncertain.value = false;
      aiReadbackFailed.value = false;
      aiReadback.value = null;
      courses.value = [];
      sections.value = [];
      coursesLoading.value = false;
      sectionsLoading.value = false;
      sectionSaving.value = false;
      aiLoading.value = false;
      aiSaving.value = false;
      Object.assign(aiForm, createAiDefaults());
    },
    { flush: "sync" },
  );

  const loadCourses = async () => {
    const version = epoch;
    const request = ++coursesRequest;
    const valid = () => current(version) && request === coursesRequest;
    coursesLoading.value = true;
    try {
      const { data } = await http.get("/api/courses/teaching");
      if (!valid()) return [];
      courses.value = (data.data || []).map((item) => ({
        ...item,
        status: normalizeCourseStatus(item.status),
      }));
      return courses.value;
    } catch (error) {
      if (!valid()) return [];
      courses.value = [];
      console.error("[TeachCourseWorkspace] load courses failed", error);
      throw error;
    } finally {
      if (valid()) coursesLoading.value = false;
    }
  };

  const ensureCourse = async (courseId) => {
    const version = epoch;
    if (!courses.value.length) {
      await loadCourses();
    }
    if (!current(version)) return null;
    return (
      courses.value.find((item) => Number(item.id) === Number(courseId)) || null
    );
  };

  const saveCourse = async (
    payload,
    editingCourse = null,
    coverFile = null,
  ) => {
    const version = epoch;
    if (!payload.title?.trim()) {
      notify.warning(t("teach.courseManager.messages.courseNameRequired"));
      return false;
    }

    try {
      if (coverFile) {
        const form = new FormData();
        const course = editingCourse?.id
          ? { ...payload, id: editingCourse.id }
          : payload;
        form.append(
          "course",
          new Blob([JSON.stringify(course)], { type: "application/json" }),
        );
        form.append("file", coverFile);
        const result = editingCourse?.id
          ? (
              await http.request({
                method: "put",
                url: "/api/courses/with-cover",
                data: form,
              })
            ).data?.data
          : await sendTeachingWrite(
              prepareTeachingWrite({
                actorId: auth.profile?.id,
                operation: "COURSE_CREATE_WITH_COVER",
                payload,
                file: coverFile,
              }),
              { file: coverFile },
            );
        if (!result?.id || !result.cover) {
          throw new Error(t("teach.courseManager.messages.courseSaveFailed"));
        }
        if (!current(version)) return false;
        notify.success(
          t(
            editingCourse?.id
              ? "teach.courseManager.messages.courseUpdated"
              : "teach.courseManager.messages.courseCreated",
          ),
        );
        return result;
      } else if (editingCourse?.id) {
        await http.put("/api/courses", { ...payload, id: editingCourse.id });
        if (!current(version)) return false;
        notify.success(t("teach.courseManager.messages.courseUpdated"));
      } else {
        const created = await sendTeachingWrite(
          prepareTeachingWrite({
            actorId: auth.profile?.id,
            operation: "COURSE_CREATE",
            payload,
          }),
        );
        if (!current(version)) return false;
        notify.success(t("teach.courseManager.messages.courseCreated"));
        return created;
      }
      return true;
    } catch (error) {
      if (!current(version)) return false;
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
          await loadCourses();
        } catch {
          /* Keep the original unknown write outcome. */
        }
      }
      if (!current(version)) return false;
      if (error.teachingWriteCode)
        error.message = t(teachingWriteErrorKey(error));
      console.error("[TeachCourseWorkspace] save course failed", error);
      notify.error(
        t(
          error.teachingWriteCode
            ? teachingWriteErrorKey(error)
            : "teach.courseManager.messages.courseSaveFailed",
        ),
      );
      throw error;
    }
  };

  const removeCourse = async (courseId) => {
    const version = epoch;
    const confirmed = await confirmAction(
      t("teach.courseManager.messages.courseDeleteConfirm"),
    );
    if (!confirmed || !current(version)) {
      return false;
    }

    try {
      await http.delete(`/api/courses/${courseId}`);
      if (!current(version)) return false;
      notify.success(t("teach.courseManager.messages.courseDeleted"));
      return true;
    } catch (error) {
      if (!current(version)) return false;
      console.error("[TeachCourseWorkspace] delete course failed", error);
      notify.error(t("teach.courseManager.messages.deleteFailed"));
      throw error;
    }
  };

  const loadSections = async (courseId) => {
    const version = epoch;
    const request = ++sectionsRequest;
    const valid = () => current(version) && request === sectionsRequest;
    const resolvedCourseId = Number(courseId);
    if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
      sections.value = [];
      return [];
    }

    sectionsLoading.value = true;
    try {
      const { data } = await http.get(
        `/api/courses/${resolvedCourseId}/sections`,
      );
      if (!valid()) return [];
      sections.value = Array.isArray(data?.data)
        ? data.data.map((item, index) => normalizeSection(item, index, t))
        : [];
      return sections.value;
    } catch (error) {
      if (!valid()) return [];
      sections.value = [];
      console.error("[TeachCourseWorkspace] load sections failed", error);
      throw error;
    } finally {
      if (valid()) sectionsLoading.value = false;
    }
  };

  const saveSection = async ({ courseId, sectionId = null, title, sort }) => {
    const version = epoch;
    if (!title?.trim()) {
      notify.warning(t("teach.courseManager.messages.sectionTitleRequired"));
      return false;
    }

    sectionSaving.value = true;
    try {
      const payload = {
        courseId,
        title: title.trim(),
        sort: Number(sort) || 1,
      };

      const saved = sectionId
        ? (await http.put(`/api/sections/${sectionId}`, payload)).data?.data
        : await sendTeachingWrite(
            prepareTeachingWrite({
              actorId: auth.profile?.id,
              operation: "SECTION_CREATE",
              payload,
            }),
          );
      if (!current(version)) return false;
      if (!saved?.id)
        throw new Error(t("teach.courseManager.messages.sectionSaveFailed"));
      notify.success(
        t(
          sectionId
            ? "teach.courseManager.messages.sectionUpdated"
            : "teach.courseManager.messages.sectionCreated",
        ),
      );

      // Keep the acknowledged result if refreshing the surrounding list fails.
      const confirmedSections = [
        ...sections.value.filter(
          (item) => Number(item.id) !== Number(saved.id),
        ),
        normalizeSection(saved, 0, t),
      ].sort((a, b) => Number(a.sort) - Number(b.sort));
      try {
        await loadSections(courseId);
      } catch (error) {
        if (!current(version)) return false;
        sections.value = confirmedSections;
        notify.error(
          error.response?.data?.msg ||
            t("teach.courseManager.workspace.loadErrorDescription"),
        );
      }
      return current(version) ? saved : false;
    } catch (error) {
      if (!current(version)) return false;
      if (error.confirmedResult) {
        sections.value = [
          ...sections.value.filter(
            (item) => Number(item.id) !== Number(error.confirmedResult.id),
          ),
          normalizeSection(error.confirmedResult, 0, t),
        ].sort((a, b) => Number(a.sort) - Number(b.sort));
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
          await loadSections(courseId);
        } catch {
          /* Keep the original unknown write outcome. */
        }
      }
      if (!current(version)) return false;
      if (error.teachingWriteCode)
        error.message = t(teachingWriteErrorKey(error));
      console.error("[TeachCourseWorkspace] save section failed", error);
      notify.error(
        t(
          error.teachingWriteCode
            ? teachingWriteErrorKey(error)
            : "teach.courseManager.messages.sectionSaveFailed",
        ),
      );
      throw error;
    } finally {
      if (current(version)) sectionSaving.value = false;
    }
  };

  const removeSection = async (section) => {
    const version = epoch;
    if (!section?.id) {
      return false;
    }

    const confirmed = await confirmAction(
      t("teach.courseManager.messages.sectionDeleteConfirm", {
        title:
          section.title || t("teach.courseManager.sections.untitledGeneric"),
      }),
    );
    if (!confirmed || !current(version)) {
      return false;
    }

    try {
      await http.delete(`/api/sections/${section.id}`);
      if (!current(version)) return false;
      notify.success(t("teach.courseManager.messages.sectionDeleted"));
      return true;
    } catch (error) {
      if (!current(version)) return false;
      console.error("[TeachCourseWorkspace] delete section failed", error);
      notify.error(t("teach.courseManager.messages.sectionDeleteFailed"));
      throw error;
    }
  };

  const resetAiForm = (payload = null) => {
    Object.assign(aiForm, createAiDefaults(), payload || {});
  };

  const loadAiProfile = async (courseId) => {
    const version = epoch;
    const request = ++aiRequest;
    const valid = () => current(version) && request === aiRequest;
    const resolvedCourseId = Number(courseId);
    if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
      if (!valid()) return false;
      resetAiForm();
      return aiForm;
    }

    aiLoading.value = true;
    try {
      const { data } = await http.get(
        `/api/courses/${resolvedCourseId}/ai-profile`,
      );
      if (!valid()) return false;
      if (
        !data?.data ||
        typeof data.data !== "object" ||
        Array.isArray(data.data)
      )
        throw new Error("Invalid AI profile");
      resetAiForm(data.data);
      return aiForm;
    } catch (error) {
      if (!valid()) return false;
      console.error("[TeachCourseWorkspace] load ai profile failed", error);
      throw error;
    } finally {
      if (valid()) aiLoading.value = false;
    }
  };

  const refreshAiWriteOutcome = async (courseId) => {
    const version = epoch;
    const request = ++aiReadbackRequest;
    const target = Number(courseId);
    if (!Number.isInteger(target) || target <= 0) return null;
    const { data } = await http.get(`/api/courses/${target}/ai-profile`);
    if (!current(version) || request !== aiReadbackRequest) return null;
    if (
      !data?.data ||
      typeof data.data !== "object" ||
      Array.isArray(data.data)
    )
      throw new Error("Invalid AI profile");
    aiReadback.value = { courseId: target, profile: data.data };
    return aiReadback.value;
  };

  const reconcileAiFailure = async (error, courseId, version) => {
    const status = Number(error?.response?.status);
    const code = Number(error?.response?.data?.code);
    if (!error?.response || status >= 500 || code >= 500) {
      aiWriteUncertain.value = true;
      error.writeOutcomeUnknown = true;
      try {
        await refreshAiWriteOutcome(courseId);
      } catch {
        /* Unknown stays locked even if readback fails. */
      }
    }
    return current(version);
  };

  const saveAiProfile = async (courseId) => {
    if (aiSaving.value || aiWriteUncertain.value) return false;
    const version = epoch;
    let saved = false;
    aiSaving.value = true;
    try {
      await http.put(`/api/courses/${courseId}/ai-profile`, { ...aiForm });
      if (!current(version)) return false;
      saved = true;
      if (!(await loadAiProfile(courseId)) || !current(version)) return false;
      aiReadbackFailed.value = false;
      notify.success(t("teach.courseManager.messages.aiSaved"));
      return true;
    } catch (error) {
      if (!current(version)) return false;
      if (saved) {
        // The PUT succeeded; keep the submitted values until its readback is reviewed.
        aiReadbackFailed.value = true;
        aiWriteUncertain.value = true;
        aiReadback.value = null;
        notify.error(t("teach.resourcePreparation.savedReadbackFailed"));
      } else {
        if (!(await reconcileAiFailure(error, courseId, version))) return false;
        notify.error(t("teach.courseManager.messages.aiSaveFailed"));
      }
      console.error("[TeachCourseWorkspace] save ai profile failed", error);
      throw error;
    } finally {
      if (current(version)) aiSaving.value = false;
    }
  };

  const syncAiProfile = async (courseId) => {
    if (aiSaving.value || aiWriteUncertain.value) return false;
    const version = epoch;
    aiSaving.value = true;
    try {
      const { data } = await http.post(
        `/api/courses/${courseId}/ai-profile/sync`,
      );
      if (!current(version)) return false;
      resetAiForm(data?.data || null);
      notify.success(t("teach.courseManager.messages.aiSynced"));
      return true;
    } catch (error) {
      if (!current(version)) return false;
      if (!(await reconcileAiFailure(error, courseId, version))) return false;
      console.error("[TeachCourseWorkspace] sync ai profile failed", error);
      notify.error(t("teach.courseManager.messages.aiSyncFailed"));
      throw error;
    } finally {
      if (current(version)) aiSaving.value = false;
    }
  };

  const removeAiProfile = async (courseId) => {
    if (aiSaving.value || aiWriteUncertain.value) return false;
    const version = epoch;
    const confirmed = await confirmAction(
      t("teach.courseManager.messages.aiResetConfirm"),
    );
    if (
      !confirmed ||
      !current(version) ||
      aiSaving.value ||
      aiWriteUncertain.value
    ) {
      return false;
    }

    aiSaving.value = true;
    try {
      await http.delete(`/api/courses/${courseId}/ai-profile`);
      if (!current(version)) return false;
      resetAiForm();
      notify.success(t("teach.courseManager.messages.aiReset"));
      return true;
    } catch (error) {
      if (!current(version)) return false;
      if (!(await reconcileAiFailure(error, courseId, version))) return false;
      console.error("[TeachCourseWorkspace] reset ai profile failed", error);
      notify.error(t("teach.courseManager.messages.aiResetFailed"));
      throw error;
    } finally {
      if (current(version)) aiSaving.value = false;
    }
  };

  const invalidateWorkspace = () => {
    epoch += 1;
    coursesRequest += 1;
    sectionsRequest += 1;
    aiRequest += 1;
    aiReadbackRequest += 1;
    aiLoading.value = false;
    aiSaving.value = false;
    aiWriteUncertain.value = false;
    aiReadbackFailed.value = false;
    aiReadback.value = null;
    Object.assign(aiForm, createAiDefaults());
    sections.value = [];
    sectionsLoading.value = false;
    sectionSaving.value = false;
  };

  return {
    invalidateWorkspace,
    courses,
    coursesLoading,
    sections,
    sectionsLoading,
    sectionSaving,
    aiForm,
    aiLoading,
    aiSaving,
    aiWriteUncertain,
    aiReadbackFailed,
    aiReadback,
    refreshAiWriteOutcome,
    loadCourses,
    ensureCourse,
    saveCourse,
    removeCourse,
    loadSections,
    saveSection,
    removeSection,
    loadAiProfile,
    saveAiProfile,
    syncAiProfile,
    removeAiProfile,
  };
}
