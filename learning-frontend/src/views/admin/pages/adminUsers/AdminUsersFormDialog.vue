<template>
      <el-dialog
        v-model="showDialog"
        :title="dialogTitle"
        width="520px"
        append-to-body
        top="8vh"
        class="admin-user-dialog"
      >
        <el-form :model="editForm" label-position="top">
          <el-form-item
            v-if="!editingUser"
            :label="t('admin.users.form.fields.username')"
            required
          >
            <el-input
              v-model="editForm.username"
              :placeholder="t('admin.users.form.placeholders.username')"
            />
          </el-form-item>
          <el-form-item :label="t('admin.users.form.fields.nickname')">
            <el-input
              v-model="editForm.nickname"
              :placeholder="t('admin.users.form.placeholders.nickname')"
            />
          </el-form-item>
          <el-form-item :label="t('admin.users.form.fields.email')">
            <el-input
              v-model="editForm.email"
              :placeholder="t('admin.users.form.placeholders.email')"
            />
          </el-form-item>
          <el-form-item
            v-if="!editingUser"
            :label="t('admin.users.form.fields.phone')"
          >
            <el-input
              v-model="editForm.phone"
              :placeholder="t('admin.users.form.placeholders.phone')"
            />
          </el-form-item>
          <el-form-item :label="t('admin.users.form.fields.role')">
            <el-select
              v-model="editForm.role"
              :disabled="Boolean(fixedRole)"
              :placeholder="t('admin.users.form.fields.role')"
              :aria-label="t('admin.users.form.fields.role')"
              popper-class="admin-users-role-editor-popper"
              class="role-editor admin-filter-control"
            >
              <el-option
                v-for="option in roleOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            v-if="!editingUser"
            :label="t('admin.users.form.fields.password')"
          >
            <el-input
              v-model="editForm.password"
              type="password"
              show-password
              :placeholder="t('admin.users.form.placeholders.password')"
            />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="showDialog = false">{{
            t("common.cancel")
          }}</el-button>
          <el-button type="primary" :loading="saving" @click="saveUser">{{
            t("common.save")
          }}</el-button>
        </template>
      </el-dialog>
</template>

<script setup>
import { inject } from "vue";
import { ADMINUSERSPAGE_CONTEXT_KEY } from "./useAdminUsers";

const ctx = inject(ADMINUSERSPAGE_CONTEXT_KEY);
const {
  t, loading, saving, users, showDialog, editingUser, editForm, fixedRole, title,
  dialogTitle, roleOptions, saveUser,
} = ctx;
</script>

<style scoped src="./AdminUsersPage.part1.scoped.css"></style>
<style scoped src="./AdminUsersPage.part2.scoped.css"></style>
