<template>
      <section
        class="control-shell admin-control-shell"
        :aria-label="t('admin.users.hero.badge')"
      >
        <div class="control-row">
          <label class="search-box admin-filter-control">
            <Search :size="18" />
            <el-input
              v-model="searchQuery"
              :placeholder="t('admin.users.filters.searchPlaceholder')"
              class="search-input"
              clearable
              @input="handleSearch"
            />
          </label>

          <div class="control-actions">
            <el-select
              v-if="!fixedRole"
              v-model="roleFilter"
              class="role-filter admin-filter-control"
              tabindex="0"
              :placeholder="t('admin.users.filters.rolePlaceholder')"
              :aria-label="t('admin.users.filters.rolePlaceholder')"
              popper-class="admin-users-role-filter-popper"
              clearable
              @change="handleRoleChange"
            >
              <el-option
                v-for="option in roleOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>

            <button
              type="button"
              class="ghost-btn"
              :disabled="loading"
              @click="loadUsers"
            >
              <RefreshCw :size="16" />
              <span>{{ t("admin.users.actions.refresh") }}</span>
            </button>
          </div>
        </div>

        <div class="results-strip">
          <span class="results-pill">{{ total }}</span>
          <div class="results-meta">
            <span class="results-copy">{{
              t("admin.users.hero.highlights.scope", {
                value: currentScopeLabel,
              })
            }}</span>
            <span class="results-copy results-copy--muted">{{
              lastLoadedLabel
            }}</span>
          </div>
        </div>

        <div v-if="selectedUsers.length" class="selection-bar">
          <div class="selection-copy">
            <strong>{{
              t("admin.users.selection.title", { count: selectedUsers.length })
            }}</strong>
            <span>{{ t("admin.users.selection.description") }}</span>
          </div>
          <div class="selection-actions">
            <button
              type="button"
              class="ghost-btn"
              :disabled="batchRunning"
              @click="applyBatchStatus(true)"
            >
              {{ t("admin.users.actions.enable") }}
            </button>
            <button
              type="button"
              class="ghost-btn"
              :disabled="batchRunning"
              @click="applyBatchStatus(false)"
            >
              {{ t("admin.users.actions.disable") }}
            </button>
            <button
              type="button"
              class="ghost-btn danger-btn"
              :disabled="batchRunning"
              @click="removeSelectedUsers"
            >
              {{ t("admin.users.actions.delete") }}
            </button>
            <button
              type="button"
              class="ghost-btn"
              :disabled="batchRunning"
              @click="clearSelection"
            >
              {{ t("admin.users.actions.clearSelection") }}
            </button>
          </div>
        </div>
      </section>
</template>

<script setup>
import { inject } from "vue";
import {
  MoreHorizontal,
  Plus,
  RefreshCw,
  Search,
  Upload,
} from "lucide-vue-next";
import { ADMINUSERSPAGE_CONTEXT_KEY } from "./useAdminUsers";

const ctx = inject(ADMINUSERSPAGE_CONTEXT_KEY);
const {
  t, loading, batchRunning, users, selectedUsers, total, searchQuery, roleFilter,
  fixedRole, title, roleOptions, currentScopeLabel, lastLoadedLabel, clearSelection,
  handleSearch, handleRoleChange, applyBatchStatus, removeSelectedUsers, loadUsers,
} = ctx;
</script>

<style scoped src="./AdminUsersPage.part1.scoped.css"></style>
<style scoped src="./AdminUsersPage.part2.scoped.css"></style>
