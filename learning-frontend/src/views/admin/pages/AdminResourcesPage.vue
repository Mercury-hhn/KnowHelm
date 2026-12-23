<template>
  <AdminPageShell
    compact
    :kicker="t('admin.resources.hero.kicker')"
    :title="t('admin.resources.hero.title')"
    :description="t('admin.resources.hero.description')"
    :badge="t('admin.resources.hero.badge')"
  >
    <template #actions>
      <button type="button" class="hero-action" @click="triggerUpload">
        <Upload :size="18" />
        <span>{{ t("admin.resources.manager.actions.upload") }}</span>
      </button>
    </template>

    <input
      ref="fileInput"
      type="file"
      multiple
      class="hidden-input"
      accept=".pdf,.doc,.docx,.ppt,.pptx,.txt,.md,.mp4,.webm,.mov,.avi,.mp3,.wav,.ogg,.png,.jpg,.jpeg,.gif,.webp,.srt,.vtt"
      @change="handleUpload"
    />

    <section class="summary-grid">
      <article
        v-for="item in summaryCards"
        :key="item.label"
        class="summary-card"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
        <p class="summary-hint">{{ item.hint }}</p>
      </article>
    </section>

    <section class="workspace-card">
      <div class="toolbar">
        <label class="search-box">
          <Search :size="18" />
          <el-input
            v-model="searchQuery"
            class="search-input"
            :placeholder="
              t('admin.resources.manager.filters.searchPlaceholder')
            "
            clearable
          />
        </label>

        <el-select
          v-model="selectedCourseId"
          class="toolbar-select"
          clearable
          :placeholder="t('admin.resources.manager.filters.coursePlaceholder')"
        >
          <el-option
            v-for="course in courses"
            :key="course.id"
            :label="course.title"
            :value="course.id"
          />
        </el-select>

        <el-select
          v-model="selectedSectionId"
          class="toolbar-select"
          clearable
          :placeholder="t('admin.resources.manager.filters.sectionPlaceholder')"
        >
          <el-option
            v-for="section in sections"
            :key="section.id"
            :label="section.title"
            :value="section.id"
          />
        </el-select>

        <el-select
          v-model="selectedType"
          class="toolbar-select"
          clearable
          :placeholder="t('admin.resources.manager.filters.typePlaceholder')"
        >
          <el-option
            v-for="option in resourceTypeOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>

        <button
          type="button"
          class="ghost-btn"
          :disabled="loading"
          @click="loadResources"
        >
          {{ t("admin.resources.manager.actions.refresh") }}
        </button>
      </div>

      <div class="table-card">
        <el-table
          v-loading="loading"
          class="admin-resources-table"
          :data="filteredResources"
          size="small"
          stripe
        >
          <el-table-column
            :label="t('admin.resources.manager.table.resource')"
            min-width="280"
          >
            <template #default="{ row }">
              <div class="entity-cell">
                <div class="entity-avatar">
                  <component :is="getTypeIcon(row.type)" :size="18" />
                </div>
                <div class="entity-copy">
                  <span class="entity-title">{{ row.displayName }}</span>
                  <span class="entity-subtitle"
                    >{{
                      row.courseTitle ||
                      t("admin.resources.manager.fallbacks.unlinkedCourse")
                    }}
                    · {{ row.sectionTitle }}</span
                  >
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.resources.manager.table.type')"
            width="110"
          >
            <template #default="{ row }">
              <span
                class="type-pill"
                :class="`type-pill--${(row.type || 'pdf').toLowerCase()}`"
                >{{ getTypeLabel(row.type) }}</span
              >
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.resources.manager.table.size')"
            width="120"
          >
            <template #default="{ row }">{{ row.sizeLabel }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.resources.manager.table.updatedAt')"
            width="150"
          >
            <template #default="{ row }">{{
              formatDate(row.updatedAt || row.createdAt)
            }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.resources.manager.table.actions')"
            width="196"
            :fixed="resourceActionFixed"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action"
                  @click="downloadResource(row)"
                >
                  {{ t("admin.resources.manager.actions.open") }}
                </button>
                <button
                  type="button"
                  class="row-action"
                  @click="openEditDialog(row)"
                >
                  {{ t("admin.resources.manager.actions.edit") }}
                </button>
                <button
                  type="button"
                  class="row-action row-action--danger"
                  @click="deleteResource(row.id)"
                >
                  {{ t("admin.resources.manager.actions.delete") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div
          v-if="!loading && filteredResources.length"
          class="mobile-resource-list"
          role="list"
          :aria-label="t('admin.resources.manager.table.resource')"
        >
          <article
            v-for="row in filteredResources"
            :key="row.id"
            class="mobile-resource-card"
            role="listitem"
          >
            <div class="mobile-resource-head">
              <div class="entity-avatar mobile-resource-avatar">
                <component :is="getTypeIcon(row.type)" :size="18" />
              </div>
              <div class="mobile-resource-copy">
                <h3 class="mobile-resource-title">{{ row.displayName }}</h3>
                <p class="mobile-resource-subtitle">
                  {{
                    row.courseTitle ||
                    t("admin.resources.manager.fallbacks.unlinkedCourse")
                  }}
                  · {{ row.sectionTitle }}
                </p>
              </div>
            </div>

            <dl class="mobile-resource-meta">
              <div class="mobile-resource-field mobile-resource-type">
                <dt>{{ t("admin.resources.manager.table.type") }}</dt>
                <dd>
                  <span
                    class="type-pill"
                    :class="`type-pill--${(row.type || 'pdf').toLowerCase()}`"
                    >{{ getTypeLabel(row.type) }}</span
                  >
                </dd>
              </div>
              <div class="mobile-resource-field mobile-resource-size">
                <dt>{{ t("admin.resources.manager.table.size") }}</dt>
                <dd>{{ row.sizeLabel }}</dd>
              </div>
              <div class="mobile-resource-field mobile-resource-updated">
                <dt>{{ t("admin.resources.manager.table.updatedAt") }}</dt>
                <dd>{{ formatDate(row.updatedAt || row.createdAt) }}</dd>
              </div>
            </dl>

            <div class="mobile-resource-actions row-actions">
              <button
                type="button"
                class="row-action"
                @click="downloadResource(row)"
              >
                {{ t("admin.resources.manager.actions.open") }}
              </button>
              <button
                type="button"
                class="row-action"
                @click="openEditDialog(row)"
              >
                {{ t("admin.resources.manager.actions.edit") }}
              </button>
              <button
                type="button"
                class="row-action row-action--danger"
                @click="deleteResource(row.id)"
              >
                {{ t("admin.resources.manager.actions.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div
          v-if="!loading && filteredResources.length === 0"
          class="empty-state"
        >
          <FolderOpen :size="20" />
          <h3>{{ t("admin.resources.manager.empty.title") }}</h3>
          <p>{{ t("admin.resources.manager.empty.description") }}</p>
        </div>
      </div>
    </section>

    <el-dialog
      v-model="showEditDialog"
      :title="t('admin.resources.manager.dialog.title')"
      width="560px"
    >
      <el-form label-position="top">
        <div class="dialog-grid">
          <el-form-item
            :label="t('admin.resources.manager.dialog.course')"
            required
          >
            <el-select
              v-model="resourceForm.courseId"
              filterable
              :placeholder="
                t('admin.resources.manager.dialog.coursePlaceholder')
              "
              class="dialog-control"
              @change="handleEditCourseChange"
            >
              <el-option
                v-for="course in courses"
                :key="course.id"
                :label="course.title"
                :value="course.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('admin.resources.manager.dialog.section')">
            <el-select
              v-model="resourceForm.sectionId"
              clearable
              filterable
              :placeholder="
                t('admin.resources.manager.dialog.sectionPlaceholder')
              "
              class="dialog-control"
            >
              <el-option
                v-for="section in editSections"
                :key="section.id"
                :label="section.title"
                :value="section.id"
              />
            </el-select>
          </el-form-item>
        </div>
        <div class="dialog-grid">
          <el-form-item :label="t('admin.resources.manager.dialog.type')">
            <el-select
              v-model="resourceForm.type"
              :placeholder="t('admin.resources.manager.dialog.type')"
              class="dialog-control"
            >
              <el-option
                v-for="option in resourceTypeOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item :label="t('admin.resources.manager.dialog.size')">
            <el-input-number
              v-model="resourceForm.size"
              :aria-label="t('admin.resources.manager.dialog.size')"
              class="compact-number"
              :min="0"
            />
          </el-form-item>
        </div>
        <el-form-item :label="t('admin.resources.manager.dialog.url')">
          <el-input
            v-model="resourceForm.url"
            :placeholder="t('admin.resources.manager.dialog.urlPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEditDialog = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveResource">{{
          t("common.save")
        }}</el-button>
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from "vue";
import {
  FileText,
  FolderOpen,
  Headphones,
  ImageIcon,
  Play,
  Search,
  Upload,
} from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import { useAdminResources } from "./adminResources/useAdminResources";

const {
  t, fileInput, loading, saving, resources, courses, sections, editSections,
  selectedCourseId, selectedSectionId, selectedType, searchQuery, showEditDialog,
  editingResource, isCompact, resourceForm, resourceTypeOptions, resourceActionFixed,
  filteredResources, summaryCards, formatDate, getTypeIcon, getTypeLabel,
  RESOURCE_TYPE_BY_EXTENSION, RESOURCE_TYPE_ALIASES, resourceNameCandidates,
  inferTypeFromExtension, inferTypeFromMime, normalizeExplicitResourceType,
  inferResourceType, formatFileSize, extractFileName, resolveResourceUrl,
  resolveSameOriginFilesUrl, normalizeCourseList, normalizeResourceList,
  normalizeResource, loadSections, loadEditSections, loadCourses, loadResources,
  triggerUpload, resolveResourceType, handleUpload, downloadResource, deleteResource,
  openEditDialog, handleEditCourseChange, saveResource,
} = useAdminResources();
</script>

<style scoped src="./adminResources/AdminResourcesPage.part1.scoped.css"></style>

<style scoped src="./adminResources/AdminResourcesPage.part2.scoped.css"></style>
