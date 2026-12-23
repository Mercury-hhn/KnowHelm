<template>
  <div class="teach-resources-page">
    <section class="page-header">
      <div class="header-content">
        <div class="header-left">
          <h1 class="page-title">{{ t("teach.resourceManager.title") }}</h1>
          <p class="page-subtitle">{{ t("teach.resourceManager.subtitle") }}</p>
          <div
            class="header-metrics"
            :aria-label="t('teach.resourceManager.title')"
          >
            <div
              v-for="item in resourceMetrics"
              :key="item.label"
              class="metric-chip"
            >
              <strong>{{ item.value }}</strong>
              <span>{{ item.label }}</span>
            </div>
          </div>
        </div>
        <div class="header-actions">
          <el-select
            v-model="selectedCourseId"
            class="course-select"
            :placeholder="t('teach.resourceManager.filters.coursePlaceholder')"
            clearable
            :disabled="
              uploading ||
              hasDraft ||
              saving ||
              transcriptSubmitting ||
              writeUncertain
            "
          >
            <el-option
              v-for="item in courses"
              :key="item.id"
              :label="item.title"
              :value="item.id"
            />
          </el-select>
          <el-select
            v-model="selectedSectionId"
            class="course-select"
            :placeholder="t('teach.resourceManager.filters.sectionPlaceholder')"
            clearable
            :disabled="!selectedCourseId || sectionsLoading || !!sectionsError"
          >
            <el-option
              :label="t('teach.resourceManager.filters.unassignedSection')"
              :value="UNASSIGNED_SECTION_VALUE"
            />
            <el-option
              v-for="item in sections"
              :key="item.id"
              :label="item.title"
              :value="item.id"
            />
          </el-select>
          <button
            type="button"
            class="upload-btn"
            :disabled="uploading || !canMutate()"
            @click="triggerUpload"
          >
            <Upload :size="20" />
            {{ t("teach.resourceManager.actions.upload") }}
          </button>
          <router-link
            class="upload-btn upload-btn--soft"
            to="/teach/knowledge-assets"
          >
            <FolderOpen :size="20" />
            {{ t("teach.resourceManager.actions.openAssets") }}
          </router-link>
        </div>
        <input
          ref="fileInput"
          type="file"
          accept=".pdf,.doc,.docx,.ppt,.pptx,.txt,.md,.mp4,.webm,.mov,.avi,.mp3,.wav,.ogg,.png,.jpg,.jpeg,.gif,.webp,.srt,.vtt"
          multiple
          hidden
          @change="handleUpload"
        />
        <input
          ref="subtitleFileInput"
          type="file"
          accept=".srt,.vtt"
          hidden
          @change="handleSubtitleFileImport"
        />
      </div>
    </section>

    <div class="content-container">
      <div v-if="sectionsError" class="sections-error" role="alert">
        <p>{{ sectionsError }}</p>
        <button
          type="button"
          class="upload-btn"
          :disabled="sectionsLoading"
          @click="retryWorkspace"
        >
          {{ t("common.retry") }}
        </button>
      </div>
      <TeachingWriteRecovery
        v-if="selectedCourseId"
        :operations="['RESOURCE_UPLOAD']"
        :course-id="selectedCourseId"
        @changed="syncUploadRecords"
        @recovered="handleRecoveredUpload"
      />
      <div v-if="uploadRecoveryError" role="alert">
        <p>{{ uploadRecoveryError }}</p>
        <button
          type="button"
          class="upload-btn"
          :disabled="uploading"
          @click="recoverUploads"
        >
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-if="writeUncertain" role="alert">
        <p>{{ uncertainMessage() }}</p>
        <button
          type="button"
          class="upload-btn"
          :disabled="loading"
          @click="inspectUnknown"
        >
          {{ t("teach.resourcePreparation.refresh") }}
        </button>
      </div>
      <ul v-if="uploadQueue.length" aria-live="polite" class="upload-queue">
        <li
          v-for="entry in uploadQueue"
          :key="entry.key"
          :data-request-key="entry.requestKey"
        >
          <span>
            {{ entry.name }} ·
            {{ t(`teach.resourcePreparation.uploadStatus.${entry.status}`) }}
          </span>
          <button
            v-if="entry.status === 'failed' && entry.retryable"
            type="button"
            class="upload-btn upload-btn--soft"
            :disabled="uploading || !canMutate()"
            :aria-label="`${t('common.retry')}：${entry.name}`"
            @click="retryUpload(entry)"
          >
            {{ t("common.retry") }}
          </button>
          <button
            v-else-if="entry.status === 'pending'"
            type="button"
            class="upload-btn upload-btn--soft"
            :disabled="uploading || !canMutate()"
            :aria-label="`${t('teach.resourceManager.actions.upload')}：${entry.name}`"
            @click="resumeUpload(entry)"
          >
            {{ t("teach.resourceManager.actions.upload") }}
          </button>
        </li>
      </ul>
      <div v-if="loading" role="status">{{ t("common.loading") }}</div>
      <div v-else-if="loadError || coursesError" role="alert">
        <p>{{ coursesError || loadError }}</p>
        <button type="button" class="upload-btn" @click="retryWorkspace">
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-else-if="filteredResources.length" class="resources-grid">
        <article
          v-for="resource in filteredResources"
          :key="resource.id"
          class="resource-card"
        >
          <div class="resource-icon" :class="getTypeClass(resource.type)">
            <el-icon :size="24">
              <component :is="getTypeIcon(resource.type)" />
            </el-icon>
          </div>
          <div class="resource-info">
            <h3 class="resource-name">{{ resource.displayName }}</h3>
            <p class="resource-meta">
              {{ resource.sizeLabel }} · {{ formatDate(resource.createdAt) }}
            </p>
            <div class="resource-tags">
              <el-tag size="small" effect="plain">{{
                resource.typeLabel || resource.type || "FILE"
              }}</el-tag>
              <el-tag size="small" type="info" effect="plain">{{
                resource.sectionTitle ||
                t("teach.resourceManager.states.unboundSection")
              }}</el-tag>
              <el-tag
                v-if="resource.knowledgeStatus"
                size="small"
                :type="knowledgeTagType(resource.knowledgeStatus)"
                effect="plain"
              >
                {{
                  knowledgeLabel(
                    resource.knowledgeStatus,
                    resource.knowledgeChunkCount,
                  )
                }}
              </el-tag>
            </div>
          </div>
          <el-dropdown trigger="click">
            <button
              type="button"
              class="more-btn"
              :disabled="writeUncertain || pending.has(resource.id)"
              :aria-label="t('teach.resourceManager.actions.editMeta')"
              @click.stop
            >
              <MoreHorizontal :size="20" />
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="openEditDialog(resource)">{{
                  t("teach.resourceManager.actions.editMeta")
                }}</el-dropdown-item>
                <el-dropdown-item @click="downloadResource(resource)">{{
                  t("teach.resourceManager.actions.download")
                }}</el-dropdown-item>
                <el-dropdown-item
                  v-if="resourceSupportsIndex(resource)"
                  @click="reindexKnowledge(resource)"
                  >{{
                    t("teach.resourceManager.actions.reindexKnowledge")
                  }}</el-dropdown-item
                >
                <el-dropdown-item
                  v-if="resourceSupportsTranscript(resource)"
                  @click="openTranscriptDialog(resource)"
                  >{{
                    t("teach.resourceManager.actions.importTranscript")
                  }}</el-dropdown-item
                >
                <el-dropdown-item
                  v-if="resourceSupportsTranscript(resource)"
                  @click="triggerSubtitleFileImport(resource)"
                  >{{
                    t("teach.resourceManager.actions.importSubtitleFile")
                  }}</el-dropdown-item
                >
                <el-dropdown-item
                  divided
                  @click="deleteResource(resource.id)"
                  >{{
                    t("teach.resourceManager.actions.delete")
                  }}</el-dropdown-item
                >
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </article>
      </div>

      <div v-else class="empty-state">
        <FolderOpen :size="20" />
        <h3>{{ t("teach.resourceManager.empty.title") }}</h3>
        <p>{{ t("teach.resourceManager.empty.description") }}</p>
        <button type="button" class="empty-upload-btn" @click="triggerUpload">
          <Upload :size="18" />
          {{ t("teach.resourceManager.actions.upload") }}
        </button>
      </div>
    </div>

    <el-dialog
      v-model="showEditDialog"
      class="resource-owned-dialog"
      :title="t('teach.resourceManager.dialogs.editTitle')"
      width="min(520px, calc(100vw - 32px))"
      :before-close="(done) => closeDialog('edit', done)"
      append-to-body
    >
      <div v-if="editingResource" class="dialog-banner">
        <div>
          <strong>{{ editingResource.displayName }}</strong>
          <p>{{ t("teach.resourceManager.dialogs.banner") }}</p>
        </div>
      </div>

      <el-form
        :model="resourceForm"
        :disabled="saving || writeUncertain"
        label-position="top"
        class="resource-edit-form"
      >
        <div v-if="editSectionsLoading" role="status">
          {{ t("common.loading") }}
        </div>
        <div v-if="editSectionsError" class="edit-sections-error" role="alert">
          <p>{{ editSectionsError }}</p>
          <button
            type="button"
            class="upload-btn"
            :disabled="editSectionsLoading"
            @click="loadEditSections(resourceForm.courseId)"
          >
            {{ t("common.retry") }}
          </button>
        </div>
        <el-form-item :label="t('teach.resourceManager.form.course')" required>
          <el-select
            v-model="resourceForm.courseId"
            class="dialog-select"
            :placeholder="t('teach.resourceManager.filters.coursePlaceholder')"
            @change="handleEditCourseChange"
          >
            <el-option
              v-for="item in courses"
              :key="item.id"
              :label="item.title"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('teach.resourceManager.form.section')">
          <el-select
            v-model="resourceForm.sectionId"
            class="dialog-select"
            :placeholder="t('teach.resourceManager.filters.sectionPlaceholder')"
            clearable
            :disabled="editSectionsLoading || !!editSectionsError"
          >
            <el-option
              :label="t('teach.resourceManager.filters.unassignedSection')"
              :value="null"
            />
            <el-option
              v-for="item in editSections"
              :key="item.id"
              :label="item.title"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('teach.resourceManager.form.type')">
          <el-select
            v-model="resourceForm.type"
            class="dialog-select"
            :placeholder="t('teach.resourceManager.form.type')"
          >
            <el-option
              v-for="option in resourceTypeOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('teach.resourceManager.form.url')">
          <el-input v-model="resourceForm.url" disabled />
        </el-form-item>
        <el-form-item :label="t('teach.resourceManager.form.size')">
          <el-input :model-value="formatFileSize(resourceForm.size)" disabled />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeDialog('edit')">{{
          t("teach.resourceManager.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="editSectionsLoading || !!editSectionsError"
          @click="saveResource"
          >{{ t("teach.resourceManager.actions.save") }}</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="showTranscriptDialog"
      class="resource-owned-dialog"
      :title="t('teach.resourceManager.dialogs.transcriptTitle')"
      width="min(640px, calc(100vw - 32px))"
      :before-close="(done) => closeDialog('transcript', done)"
      append-to-body
    >
      <div v-if="transcriptResource" class="dialog-banner">
        <div>
          <strong>{{ transcriptResource.displayName }}</strong>
          <p>{{ t("teach.resourceManager.dialogs.transcriptBanner") }}</p>
        </div>
      </div>
      <el-form
        label-position="top"
        :disabled="transcriptSubmitting || writeUncertain"
      >
        <el-form-item :label="t('teach.resourceManager.form.transcriptTitle')">
          <el-input
            v-model="transcriptForm.title"
            :placeholder="t('teach.resourceManager.form.transcriptTitle')"
          />
        </el-form-item>
        <el-form-item
          :label="t('teach.resourceManager.form.transcriptContent')"
          required
        >
          <el-input
            v-model="transcriptForm.content"
            type="textarea"
            :rows="10"
            :placeholder="t('teach.resourceManager.form.transcriptPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeDialog('transcript')">{{
          t("teach.resourceManager.actions.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="transcriptSubmitting"
          @click="submitTranscript"
          >{{ t("teach.resourceManager.actions.saveTranscript") }}</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import {
  computed,
  ref,
  reactive,
  onMounted,
  onBeforeUnmount,
  watch,
} from "vue";
import TeachingWriteRecovery from "@/components/teach/TeachingWriteRecovery.vue";
import {
  Upload,
  MoreHorizontal,
  FolderOpen,
  Play,
  Headphones,
  ImageIcon,
  FileText,
} from "lucide-vue-next";
import { useTeachResources } from "./teachResources/useTeachResources";

const {
  t, router, route, auth, epoch, courseLoadRequest, resourceRequest, sectionRequest,
  editRequest, dialogVersion, disposed, editBaseline, transcriptBaseline, current,
  loading, loadError, coursesError, sectionsLoading, sectionsError,
  editSectionsLoading, editSectionsError, uploading, uploadQueue, uploadRecoveryError,
  uploadGeneration, uploadEntryKey, uploadAbort, selectedUploadFiles, hasUploadDraft,
  clearUploadQueue, pending, writeUncertain, otherWriteUncertain, readbackReady,
  hasDraft, unknownWrite, canMutate, uncertainMessage, markFailure, inspectUnknown,
  syncUploadRecords, recoverUploads, handleRecoveredUpload, closeDialog, resources,
  courses, sections, editSections, selectedCourseId, managingCourseSelection,
  setCourseSelection, selectedSectionId, fileInput, subtitleFileInput, showEditDialog,
  editingResource, saving, showTranscriptDialog, transcriptResource,
  transcriptSubmitting, subtitleUploadResource, resourceForm, transcriptForm,
  UNASSIGNED_SECTION_VALUE, DOCUMENT_TYPES, VIDEO_TYPES, AUDIO_TYPES, IMAGE_TYPES,
  SUBTITLE_TYPES, INDEXABLE_TYPES, resourceTypeOptions, formatDate, formatFileSize,
  extractFileName, resolveResourceUrl, resolveSameOriginFilesPath, normalizeResource,
  getTypeIcon, getTypeClass, triggerUpload, resourceExt, resourceSupportsIndex,
  resourceSupportsTranscript, knowledgeTagType, knowledgeLabel, filteredResources,
  resourceMetrics, resolveResourceType, normalizeIndexingStatus,
  getUploadIndexingStatus, notifyUploadOutcome, loadSections, loadEditSections,
  handleUpload, retryUpload, resumeUpload, uploadEntries, triggerSubtitleFileImport,
  handleSubtitleFileImport, reindexKnowledge, openTranscriptDialog, submitTranscript,
  downloadResource, deleteResource, loadResources, loadCourses, openEditDialog,
  handleEditCourseChange, saveResource, loadCourseResources, retryWorkspace,
  protectDraft,
} = useTeachResources();
</script>

<style scoped src="./teachResources/TeachResourcesPage.part1.scoped.css"></style>

<style scoped src="./teachResources/TeachResourcesPage.part2.scoped.css"></style>
