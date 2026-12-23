<template>
  <AdminPageShell
    compact
    :badge="heroBadge"
    :kicker="t('admin.users.hero.kicker')"
    :title="title"
    :description="subtitle"
  >
    <template #actions>
      <button type="button" class="create-btn" @click="openCreateDialog">
        <Plus :size="18" />
        <span>{{ t("admin.users.actions.create") }}</span>
      </button>
      <button
        type="button"
        class="create-btn create-btn--ghost"
        @click="showBulkImport = true"
      >
        <Upload :size="18" />
        <span>{{ t("admin.users.actions.bulkImport") }}</span>
      </button>
    </template>

    <div class="admin-users-page">
      <AdminUsersFiltersSection />

      <section
        class="table-card admin-table-shell"
        :aria-label="t('admin.users.columns.user')"
      >
        <TaskStatePanel
          v-if="loadError"
          tone="error"
          icon="alert"
          :title="t('admin.users.empty.errorTitle')"
          :description="t('admin.users.empty.errorDescription')"
          :primary-label="t('admin.users.actions.refresh')"
          :secondary-label="t('admin.users.actions.create')"
          @primary="loadUsers"
          @secondary="openCreateDialog"
        />

        <TaskStatePanel
          v-else-if="!loading && !users.length"
          icon="search"
          :title="
            hasActiveFilters
              ? t('admin.users.empty.filteredTitle')
              : t('admin.users.empty.title')
          "
          :description="emptyDescription"
          :primary-label="t('admin.users.actions.create')"
          :secondary-label="hasActiveFilters ? t('common.reset') : ''"
          @primary="openCreateDialog"
          @secondary="resetFilters"
        />

        <el-table
          v-else
          ref="usersTable"
          v-loading="loading"
          class="admin-users-table"
          :data="users"
          size="small"
          stripe
          row-key="id"
          @selection-change="handleSelectionChange"
        >
          <el-table-column
            type="selection"
            width="52"
            align="center"
            reserve-selection
          />
          <el-table-column
            :label="t('admin.users.columns.user')"
            min-width="220"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <div class="user-cell">
                <div class="user-avatar">
                  {{ (row.nickname || row.username || "?").charAt(0) }}
                </div>
                <div class="user-info">
                  <span class="user-name">{{
                    row.nickname || row.username
                  }}</span>
                  <span class="user-email">{{
                    row.email || row.phone || t("admin.users.fallbacks.contact")
                  }}</span>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="username"
            :label="t('admin.users.columns.username')"
            min-width="140"
            align="center"
            header-align="center"
          />
          <el-table-column
            :label="t('admin.users.columns.role')"
            width="110"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <span class="role-badge" :class="row.role?.toLowerCase()">{{
                getRoleLabel(row.role)
              }}</span>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.users.columns.status')"
            width="100"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <span
                class="status-pill"
                :class="
                  row.enabled ? 'status-pill--success' : 'status-pill--danger'
                "
              >
                {{
                  row.enabled
                    ? t("admin.users.status.enabled")
                    : t("admin.users.status.disabled")
                }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.users.columns.createdAt')"
            min-width="180"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              {{ formatTime(row.createdAt) }}
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.users.columns.actions')"
            width="150"
            fixed="right"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button class="row-action" type="button" @click="editUser(row)">
                  {{ t("admin.users.actions.edit") }}
                </button>
                <el-dropdown
                  :ref="(instance) => setRowDropdownRef(row.id, instance)"
                  trigger="click"
                  popper-class="admin-users-row-actions-popper"
                  @visible-change="handleRowDropdownVisibility($event, row.id)"
                  @command="handleRowCommand($event, row)"
                >
                  <button
                    :ref="(element) => setRowMenuTriggerRef(row.id, element)"
                    class="more-btn"
                    type="button"
                    :aria-label="t('admin.users.actions.more')"
                    @keydown.enter.prevent="openRowDropdown(row.id)"
                    @keydown.space.prevent="openRowDropdown(row.id)"
                    @keydown.esc.prevent="closeRowDropdown(row.id)"
                  >
                    <MoreHorizontal :size="18" />
                  </button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="toggle">
                        {{
                          row.enabled
                            ? t("admin.users.actions.disable")
                            : t("admin.users.actions.enable")
                        }}
                      </el-dropdown-item>
                      <el-dropdown-item
                        command="delete"
                        divided
                        class="danger-dropdown-item"
                      >
                        {{ t("admin.users.actions.delete") }}
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div
          v-if="!loadError && users.length"
          class="mobile-record-stack"
          :aria-label="t('admin.users.columns.user')"
        >
          <article v-for="row in users" :key="row.id" class="mobile-record">
            <div class="mobile-record__head">
              <label class="mobile-record__select">
                <input
                  type="checkbox"
                  :checked="isUserSelected(row)"
                  :aria-label="row.nickname || row.username"
                  @change="toggleUserSelection(row)"
                />
              </label>
              <div class="user-cell mobile-record__identity">
                <div class="user-avatar">
                  {{ (row.nickname || row.username || "?").charAt(0) }}
                </div>
                <div class="user-info">
                  <span class="user-name">{{
                    row.nickname || row.username
                  }}</span>
                  <span class="user-email">{{
                    row.email || row.phone || t("admin.users.fallbacks.contact")
                  }}</span>
                </div>
              </div>
            </div>

            <dl class="mobile-record__meta">
              <div>
                <dt>{{ t("admin.users.columns.username") }}</dt>
                <dd>{{ row.username || "-" }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.users.columns.role") }}</dt>
                <dd>
                  <span class="role-badge" :class="row.role?.toLowerCase()">{{
                    getRoleLabel(row.role)
                  }}</span>
                </dd>
              </div>
              <div>
                <dt>{{ t("admin.users.columns.status") }}</dt>
                <dd>
                  <span
                    class="status-pill"
                    :class="
                      row.enabled
                        ? 'status-pill--success'
                        : 'status-pill--danger'
                    "
                  >
                    {{
                      row.enabled
                        ? t("admin.users.status.enabled")
                        : t("admin.users.status.disabled")
                    }}
                  </span>
                </dd>
              </div>
              <div>
                <dt>{{ t("admin.users.columns.createdAt") }}</dt>
                <dd>{{ formatTime(row.createdAt) }}</dd>
              </div>
            </dl>

            <div class="mobile-record__actions">
              <button class="row-action" type="button" @click="editUser(row)">
                {{ t("admin.users.actions.edit") }}
              </button>
              <button
                class="row-action"
                type="button"
                @click="updateUserStatus(row, !row.enabled)"
              >
                {{
                  row.enabled
                    ? t("admin.users.actions.disable")
                    : t("admin.users.actions.enable")
                }}
              </button>
              <button
                class="row-action row-action--danger"
                type="button"
                @click="removeUser(row)"
              >
                {{ t("admin.users.actions.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div v-if="!loadError && total > pageSize" class="pagination-wrapper">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="total"
            background
            layout="total, prev, pager, next"
            @current-change="loadUsers"
          />
        </div>

        <div v-if="!loadError && users.length" class="table-footer">
          <div class="table-footer__copy">
            <strong>{{ tableFooterTitle }}</strong>
            <span>{{ tableFooterHint }}</span>
          </div>
          <div class="table-footer__actions">
            <button class="ghost-btn" type="button" @click="openCreateDialog">
              {{ t("admin.users.actions.create") }}
            </button>
            <button
              v-if="hasActiveFilters"
              class="ghost-btn"
              type="button"
              @click="resetFilters"
            >
              {{ t("common.reset") }}
            </button>
          </div>
        </div>
      </section>

      <AdminUsersFormDialog />

      <BulkImportDialog
        v-model="showBulkImport"
        :title="t('admin.users.dialog.bulkImportTitle')"
        upload-url="/api/admin/users/bulk-import"
        template-url="/api/admin/templates/users.xlsx"
        @imported="loadUsers"
      />
    </div>
  </AdminPageShell>
</template>

<script setup>
import { provide } from "vue";
import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import {
  MoreHorizontal,
  Plus,
  RefreshCw,
  Search,
  Upload,
} from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import BulkImportDialog from "@/components/admin/BulkImportDialog.vue";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import AdminUsersFiltersSection from "./adminUsers/AdminUsersFiltersSection.vue";
import AdminUsersFormDialog from "./adminUsers/AdminUsersFormDialog.vue";
import { useAdminUsers, ADMINUSERSPAGE_CONTEXT_KEY } from "./adminUsers/useAdminUsers";

const props = defineProps({
  rolePreset: {
    type: String,
    default: "",
  },
  titleKey: {
    type: String,
    default: "admin.users.pages.users.title",
  },
  subtitleKey: {
    type: String,
    default: "admin.users.pages.users.subtitle",
  },
});

const ctx = useAdminUsers(props);
provide(ADMINUSERSPAGE_CONTEXT_KEY, { ...ctx, props });
const {
  t, locale, usersTable, loading, loadError, saving, batchRunning, users,
  selectedUsers, total, currentPage, pageSize, searchQuery, roleFilter, lastLoadedAt,
  showDialog, editingUser, showBulkImport, rowDropdownRefs, rowMenuTriggerRefs,
  editForm, fixedRole, title, subtitle, dialogTitle, hasActiveFilters,
  emptyDescription, getRoleLabel, roleOptions, effectiveRole, heroBadge,
  currentScopeLabel, lastLoadedLabel, tableFooterTitle, tableFooterHint, confirmDanger,
  resetForm, clearSelection, handleSelectionChange, isUserSelected,
  toggleUserSelection, setRowDropdownRef, setRowMenuTriggerRef, focusRowMenuTrigger,
  openRowDropdown, closeRowDropdown, handleRowDropdownVisibility, searchDebounce,
  handleSearch, handleRoleChange, resetFilters, openCreateDialog, editUser, saveUser,
  updateUserStatus, removeUser, handleRowCommand, applyBatchStatus,
  removeSelectedUsers, formatTime, loadUsers,
} = ctx;
</script>

<style scoped src="./adminUsers/AdminUsersPage.part1.scoped.css"></style>

<style scoped src="./adminUsers/AdminUsersPage.part2.scoped.css"></style>
