<template>
  <div class="teach-classes-page">
    <section class="page-header">
      <div class="header-content">
        <div class="header-copy">
          <p class="header-kicker">
            {{
              adminMode
                ? t("teach.classroomPage.hero.adminKicker")
                : t("teach.classroomPage.hero.teacherKicker")
            }}
          </p>
          <h1 class="page-title">{{ t("teach.classroomPage.hero.title") }}</h1>
          <p class="page-subtitle">
            {{
              adminMode
                ? t("teach.classroomPage.hero.adminSubtitle")
                : t("teach.classroomPage.hero.teacherSubtitle")
            }}
          </p>
        </div>

        <aside class="header-panel">
          <div class="header-metrics">
            <div class="metric-item">
              <span>{{ t("teach.classroomPage.metrics.classes") }}</span>
              <strong>{{ loading || loadError ? "—" : classes.length }}</strong>
            </div>
            <div class="metric-item">
              <span>{{ t("teach.classroomPage.metrics.members") }}</span>
              <strong>{{ loading || loadError ? "—" : totalMembers }}</strong>
            </div>
            <div class="metric-item">
              <span>{{ t("teach.classroomPage.metrics.courses") }}</span>
              <strong>{{ loading || loadError ? "—" : totalCourses }}</strong>
            </div>
          </div>

          <button type="button" class="create-btn" @click="openCreateDialog">
            <Plus :size="18" />
            {{
              adminMode
                ? t("teach.classroomPage.actions.createAdmin")
                : t("teach.classroomPage.actions.createTeacher")
            }}
          </button>
        </aside>
      </div>
    </section>

    <div class="content-container">
      <TeachingWriteRecovery
        :operations="['CLASS_CREATE']"
        @changed="teachingWritesChanged"
        @recovered="teachingWriteRecovered"
      />
      <div class="content-header">
        <div>
          <span class="section-eyebrow">{{
            t("teach.classroomPage.sections.catalogKicker")
          }}</span>
          <h2 class="section-title">
            {{ t("teach.classroomPage.sections.catalogTitle") }}
          </h2>
        </div>
        <span class="section-chip">{{
          adminMode
            ? t("teach.classroomPage.sections.adminMode")
            : t("teach.classroomPage.sections.teacherMode")
        }}</span>
      </div>

      <div v-if="loading" class="loading-grid">
        <div v-for="i in 4" :key="i" class="skeleton-card"></div>
      </div>

      <div v-else-if="classes.length" class="classes-grid">
        <article
          v-for="(cls, index) in classes"
          :key="cls.id"
          class="class-card"
        >
          <div class="card-header">
            <div class="card-heading">
              <div class="class-avatar">{{ cls.name?.charAt(0) || "C" }}</div>
              <div>
                <span class="class-index">{{
                  t("teach.classroomPage.card.index", {
                    index: String(index + 1).padStart(2, "0"),
                  })
                }}</span>
                <h3 class="class-name">{{ cls.name }}</h3>
              </div>
            </div>
            <el-dropdown
              trigger="click"
              popper-class="class-menu-popper"
              @command="(cmd) => handleCommand(cmd, cls)"
            >
              <button
                type="button"
                class="more-btn"
                :aria-label="`${cls.name} · ${t('teach.courseManager.workspace.tableActions')}`"
                @click.stop
              >
                <MoreHorizontal :size="20" />
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">{{
                    t("teach.classroomPage.actions.editClass")
                  }}</el-dropdown-item>
                  <el-dropdown-item command="members">{{
                    t("teach.classroomPage.actions.manageMembers")
                  }}</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>{{
                    t("teach.classroomPage.actions.deleteClass")
                  }}</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
          <div class="card-body">
            <p class="class-desc">
              {{
                cls.description || t("teach.classroomPage.card.noDescription")
              }}
            </p>
            <div class="class-info">
              <span class="info-item">
                <User :size="18" />
                {{
                  t("teach.classroomPage.card.memberCount", {
                    count: cls.memberCount || 0,
                  })
                }}
              </span>
              <span class="info-item">
                <BookOpen :size="18" />
                {{
                  t("teach.classroomPage.card.courseCount", {
                    count: cls.courseCount || 0,
                  })
                }}
              </span>
            </div>

            <div class="class-meta">
              <div v-if="cls.code || cls.inviteCode" class="class-code">
                {{ t("teach.classroomPage.card.inviteCode") }}
                <span class="code">{{ cls.code || cls.inviteCode }}</span>
              </div>
              <div v-if="adminMode && cls.teacherId" class="class-code">
                {{ t("teach.classroomPage.card.teacherOwner") }}
                <span class="code">#{{ cls.teacherId }}</span>
              </div>
            </div>

            <div class="card-actions">
              <button
                type="button"
                class="card-action primary"
                @click="openMembersDialog(cls.id)"
              >
                {{ t("teach.classroomPage.actions.manageMembers") }}
              </button>
              <button
                type="button"
                class="card-action"
                @click="handleCommand('edit', cls)"
              >
                {{ t("teach.classroomPage.actions.editClass") }}
              </button>
            </div>
          </div>
        </article>
      </div>

      <div v-else-if="loadError" class="empty-state" role="alert">
        <p>{{ t("teach.messages.classes.loadFailed") }}</p>
        <button type="button" class="empty-action" @click="reloadClasses">
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-else class="empty-state">
        <Building :size="22" />
        <h3>{{ t("teach.classroomPage.empty.title") }}</h3>
        <p>{{ t("teach.classroomPage.empty.description") }}</p>
        <button type="button" class="empty-action" @click="openCreateDialog">
          <Plus :size="18" />
          {{ t("teach.classroomPage.empty.action") }}
        </button>
      </div>
    </div>

    <el-dialog
      v-model="showCreateDialog"
      :title="
        editingClass
          ? t('teach.classroomPage.dialogs.class.editTitle')
          : t('teach.classroomPage.dialogs.class.createTitle')
      "
      width="min(500px, 92vw)"
      class="class-dialog"
      :before-close="requestCloseClassDialog"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
    >
      <div class="dialog-form">
        <div class="dialog-field">
          <label for="class-name" class="dialog-label">{{
            t("teach.classroomPage.dialogs.class.fields.name")
          }}</label>
          <el-input
            id="class-name"
            v-model="classForm.name"
            :disabled="saving"
            :placeholder="
              t('teach.classroomPage.dialogs.class.placeholders.name')
            "
            class="dialog-input"
          />
        </div>
        <div class="dialog-field">
          <label for="class-description" class="dialog-label">{{
            t("teach.classroomPage.dialogs.class.fields.description")
          }}</label>
          <el-input
            id="class-description"
            v-model="classForm.description"
            :disabled="saving"
            type="textarea"
            :rows="3"
            :placeholder="
              t('teach.classroomPage.dialogs.class.placeholders.description')
            "
            class="dialog-input dialog-textarea"
          />
        </div>
        <template v-if="adminMode">
          <div class="dialog-field">
            <label class="dialog-label">{{
              t("teach.classroomPage.dialogs.class.fields.teacher")
            }}</label>
            <el-select
              v-model="classForm.teacherId"
              :disabled="saving"
              :placeholder="
                t('teach.classroomPage.dialogs.class.placeholders.teacher')
              "
              clearable
              class="dialog-select"
            >
              <el-option
                v-for="item in teacherOptions"
                :key="item.id"
                :value="item.id"
                :label="item.nickname || item.username || `#${item.id}`"
              />
            </el-select>
          </div>
        </template>
      </div>
      <p v-if="saveUnknown" role="alert">
        {{ t("teach.courseManager.messages.writeUnknown") }}
      </p>
      <template #footer>
        <button
          type="button"
          class="dialog-secondary-btn"
          :disabled="saving"
          @click="requestCloseClassDialog()"
        >
          {{ t("common.cancel") }}
        </button>
        <el-button
          class="dialog-primary-btn"
          :disabled="saveUnknown"
          :loading="saving"
          @click="saveClass"
          >{{ t("teach.classroomPage.actions.saveClass") }}</el-button
        >
      </template>
    </el-dialog>

    <el-dialog
      v-model="showMembersDialog"
      width="min(920px, 92vw)"
      top="6vh"
      class="class-dialog member-dialog"
      :title="memberDialogTitle"
      :show-close="true"
    >
      <div class="member-toolbar">
        <div class="member-toolbar-copy">
          <span class="section-eyebrow">{{
            t("teach.classroomPage.dialogs.members.kicker")
          }}</span>
          <p class="member-toolbar-note">
            {{ t("teach.classroomPage.dialogs.members.description") }}
          </p>
        </div>
        <div class="member-toolbar-controls">
          <el-input
            v-model="memberForm.userId"
            :aria-label="
              t('teach.classroomPage.dialogs.members.placeholders.userId')
            "
            :disabled="memberSaving"
            :placeholder="
              t('teach.classroomPage.dialogs.members.placeholders.userId')
            "
            class="member-input"
          />
          <el-select
            v-model="memberForm.role"
            :aria-label="t('teach.classroomPage.dialogs.members.columns.role')"
            :disabled="memberSaving"
            :placeholder="t('teach.classroomPage.dialogs.members.columns.role')"
            class="member-role-select"
            popper-class="class-member-role-popper"
          >
            <el-option :label="t('common.roles.student')" value="STUDENT" />
            <el-option :label="t('common.roles.teacher')" value="TEACHER" />
          </el-select>
          <el-button
            class="dialog-primary-btn compact"
            :disabled="membersError || membersLoading"
            :loading="memberSaving"
            @click="addMember"
            >{{ t("teach.classroomPage.actions.addMember") }}</el-button
          >
        </div>
      </div>

      <div v-if="membersLoading" class="member-empty">
        {{ t("teach.classroomPage.dialogs.members.loading") }}
      </div>
      <div v-else-if="membersError" class="member-empty" role="alert">
        <p>{{ t("teach.messages.members.loadFailed") }}</p>
        <button type="button" @click="reloadMembers">
          {{ t("common.retry") }}
        </button>
      </div>
      <div v-else-if="members.length === 0" class="member-empty">
        {{ t("teach.classroomPage.dialogs.members.empty") }}
      </div>
      <div v-else class="members-table-shell">
        <el-table :data="members" class="members-table" table-layout="fixed">
          <el-table-column
            :label="t('teach.classroomPage.dialogs.members.columns.memberId')"
            width="100"
          >
            <template #default="{ row }">{{
              row.userId || row.memberId || row.id
            }}</template>
          </el-table-column>
          <el-table-column
            prop="username"
            :label="t('teach.classroomPage.dialogs.members.columns.username')"
            min-width="150"
          >
            <template #default="{ row }">{{ row.username || "-" }}</template>
          </el-table-column>
          <el-table-column
            prop="nickname"
            :label="t('teach.classroomPage.dialogs.members.columns.nickname')"
            min-width="150"
          >
            <template #default="{ row }">{{ row.nickname || "-" }}</template>
          </el-table-column>
          <el-table-column
            :label="t('teach.classroomPage.dialogs.members.columns.role')"
            width="120"
          >
            <template #default="{ row }">
              <span
                class="member-role-tag"
                :class="(row.role || '').toLowerCase()"
              >
                {{ roleLabel(row.role) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('teach.classroomPage.dialogs.members.columns.actions')"
            width="180"
          >
            <template #default="{ row }">
              <div class="member-actions">
                <button
                  type="button"
                  class="member-link"
                  @click="changeNickname(row)"
                >
                  {{ t("teach.classroomPage.actions.editNickname") }}
                </button>
                <button
                  type="button"
                  class="member-link danger"
                  @click="removeMember(row)"
                >
                  {{ t("teach.classroomPage.actions.removeMember") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import TeachingWriteRecovery from "@/components/teach/TeachingWriteRecovery.vue";
import {
  Plus,
  MoreHorizontal,
  User,
  BookOpen,
  Building,
} from "lucide-vue-next";
import { useTeachClassesPage } from "./teachClasses/useTeachClasses";

const {
  loadClasses, createClass, updateClass, deleteClass, loadClassMembers, addClassMember,
  removeClassMember, updateClassMemberNickname, route, auth, epoch, active,
  membersRequest, classesRequest, current, t, adminMode, loading, saving, loadError,
  saveUnknown, membersError, formBaseline, formVersion, classes, showCreateDialog,
  editingClass, classForm, teacherOptions, showMembersDialog, membersLoading,
  memberSaving, members, memberForm, memberClassId, memberDialogTitle, totalMembers,
  totalCourses, resetClassForm, openCreateDialog, requestCloseClassDialog,
  closeCreateDialog, reloadClasses, handleCommand, saveClass, teachingWritesChanged,
  teachingWriteRecovered, loadTeacherOptions, onDeleteClass, openMembersDialog,
  reloadMembers, addMember, resolveMemberId, removeMember, changeNickname, roleLabel,
  allowNavigation, warnBeforeUnload,
} = useTeachClassesPage();
</script>

<style scoped src="./teachClasses/TeachClassesPage.part1.scoped.css"></style>

<style scoped src="./teachClasses/TeachClassesPage.part2.scoped.css"></style>

<style scoped src="./teachClasses/TeachClassesPage.part3.scoped.css"></style>
