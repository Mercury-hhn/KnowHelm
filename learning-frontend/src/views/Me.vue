<template>
  <div class="me-page system-page" :aria-busy="loading">
    <section class="profile-header">
      <div class="header-content">
        <div class="avatar-section">
          <div class="avatar-ring">
            <div class="avatar"><AccountAvatar /></div>
          </div>
          <div class="user-info">
            <p class="system-kicker">
              <span>{{ t("me.desk.kicker") }}</span>
              <span>{{ roleLabel }}</span>
            </p>
            <h1 class="user-name">{{ displayName }}</h1>
            <p class="user-role">{{ t("me.desk.subtitle") }}</p>
            <AvatarEditor />
          </div>
        </div>
        <div class="header-actions">
          <div class="user-stats">
            <span class="stat">
              <Calendar :size="20" />
              {{ joinedDaysLabel }}
            </span>
            <span class="stat">
              <Trophy :size="20" />
              {{ streakDaysLabel }}
            </span>
          </div>
          <button
            type="button"
            class="action-btn"
            @click="showSettings = true"
          >
            <Settings :size="20" />
            {{ t("me.desk.actions.settings") }}
          </button>
        </div>
      </div>
    </section>

    <section
      v-if="pageWarningVisible"
      class="page-alert"
      aria-live="polite"
      role="alert"
    >
      <div class="page-alert__copy">
        <strong>{{ t("me.desk.messages.partialLoadTitle") }}</strong>
        <p>{{ t("me.desk.messages.partialLoadDescription") }}</p>
      </div>
      <button class="page-alert__action" type="button" @click="loadData">
        {{ t("common.retry") }}
      </button>
    </section>

    <p v-if="refreshError" class="page-alert" role="alert">
      {{
        t(
          refreshUncertain
            ? "me.desk.messages.refreshUncertain"
            : "me.desk.messages.refreshFailed",
        )
      }}
      <button
        v-if="refreshUncertain"
        type="button"
        class="page-alert__action"
        :disabled="loading"
        @click="loadData"
      >
        {{ t("common.retry") }}
      </button>
    </p>
    <p v-if="logoutError" class="page-alert" role="alert">
      {{ t("me.desk.messages.logoutFailed") }}
    </p>
    <!-- Main Content -->
    <div class="content-wrapper">
      <!-- Overview Cards -->
      <div class="overview-grid system-stat-grid">
        <div
          v-for="(item, index) in overviewStats"
          :key="item.label"
          class="overview-card system-stat-card"
          :style="{ animationDelay: `${index * 0.1}s` }"
        >
          <div
            class="card-icon system-stat-icon"
            :style="{ background: item.gradient }"
          >
            <el-icon :size="24">
              <component :is="item.icon" />
            </el-icon>
          </div>
          <div class="card-content system-stat-copy">
            <span class="card-value">{{ item.value }}</span>
            <span class="card-label">{{ item.label }}</span>
            <small class="card-hint">{{ item.hint }}</small>
          </div>
        </div>
      </div>

      <div class="content-grid">
        <!-- Left Column -->
        <div class="content-main">
          <!-- Learning Profile -->
          <section class="section-card system-card">
            <div class="section-header">
              <h2 class="section-title">
                <BarChart3 :size="20" />
                {{ t("me.desk.profile.title") }}
              </h2>
              <button
                type="button"
                class="refresh-btn"
                :disabled="refreshing || refreshUncertain || loading"
                :aria-label="t('me.desk.actions.refreshProfile')"
                :title="t('me.desk.actions.refresh')"
                @click="refreshProfile"
              >
                <RefreshCw
                  :class="{ spinning: refreshing }"
                  :size="20"
                  aria-hidden="true"
                />
              </button>
            </div>
            <div v-if="profileLoaded && profile" class="profile-content">
              <div class="profile-item">
                <span class="item-label">{{
                  t("me.desk.profile.fields.learningStyle")
                }}</span>
                <span class="item-value">{{ learningStyleLabel }}</span>
              </div>
              <div class="profile-item">
                <span class="item-label">{{
                  t("me.desk.profile.fields.aiSessions")
                }}</span>
                <span class="item-value">
                  {{
                    t("me.desk.profile.fields.aiSessionsValue", {
                      count: displayNumber(profile.aiSessionCount),
                    })
                  }}
                  <span class="item-sub"
                    >({{ formatRatio(profile.aiSessionRatio) }})</span
                  >
                </span>
              </div>
              <div class="profile-item">
                <span class="item-label">{{
                  t("me.desk.profile.fields.activeDays")
                }}</span>
                <span class="item-value">
                  {{
                    t("me.desk.profile.fields.activeDaysValue", {
                      days7: displayNumber(profile.activeDays7d),
                      days30: displayNumber(profile.activeDays30d),
                    })
                  }}
                </span>
              </div>
              <div v-if="focusTags.length" class="profile-tags">
                <span class="item-label">{{
                  t("me.desk.profile.fields.focusTags")
                }}</span>
                <div class="tags-list">
                  <span v-for="tag in focusTags" :key="tag" class="tag">
                    {{ tag }}
                  </span>
                </div>
              </div>
              <div
                v-if="weakTopics.length"
                class="profile-tags profile-tags--secondary"
              >
                <span class="item-label">{{
                  t("me.desk.profile.fields.weakTopics")
                }}</span>
                <div class="tags-list">
                  <span
                    v-for="tag in weakTopics"
                    :key="tag"
                    class="tag tag--soft"
                  >
                    {{ tag }}
                  </span>
                </div>
              </div>
              <div v-if="riskFlags.length" class="risk-alert">
                <AlertTriangle :size="20" />
                <span>{{ riskFlags.join(" · ") }}</span>
              </div>
            </div>
            <div
              v-else-if="profileLoaded"
              class="empty-profile empty-profile--guided"
            >
              <TrendingUp :size="20" />
              <strong>{{ t("me.desk.profile.emptyTitle") }}</strong>
              <p>{{ t("me.desk.profile.emptyDescription") }}</p>
              <div v-if="auth.isStudent" class="empty-state-actions">
                <router-link to="/assistant" class="empty-state-link">
                  {{ t("me.desk.profile.emptyAction") }}
                </router-link>
              </div>
            </div>
            <div v-else-if="!loading" class="section-warning">
              <AlertTriangle :size="18" />
              <div class="section-warning__copy">
                <strong>{{
                  t("me.desk.messages.profileUnavailableTitle")
                }}</strong>
                <p>{{ t("me.desk.messages.profileUnavailable") }}</p>
              </div>
              <button
                class="section-warning__action"
                type="button"
                @click="loadData"
              >
                {{ t("common.retry") }}
              </button>
            </div>
          </section>

          <!-- Recent Activity -->
          <section v-if="auth.isStudent" class="section-card system-card">
            <div class="section-header">
              <h2 class="section-title">
                <Clock :size="20" />
                {{ t("me.desk.recentAssignments.title") }}
              </h2>
              <router-link to="/assignments" class="view-all">{{
                t("me.desk.actions.viewAll")
              }}</router-link>
            </div>
            <div v-if="recentAssignments.length" class="activity-list">
              <router-link
                v-for="(item, index) in recentAssignments"
                :key="item.id"
                :to="{
                  path: '/assignments',
                  query: { assignmentId: String(item.id) },
                }"
                class="activity-item"
                :style="{ animationDelay: `${index * 0.08}s` }"
              >
                <div class="activity-status" :class="getStatusClass(item)">
                  <CheckSquare v-if="item.graded" :size="20" />
                  <Check v-else-if="item.submitted" :size="20" />
                  <Pencil v-else :size="20" />
                </div>
                <div class="activity-content">
                  <span class="activity-title">{{ item.title }}</span>
                  <span class="activity-course">{{ item.courseDisplay }}</span>
                </div>
                <div class="activity-meta">
                  <span v-if="item.score !== null" class="score">{{
                    t("me.desk.recentAssignments.score", { score: item.score })
                  }}</span>
                  <span v-else class="deadline">{{
                    formatDate(item.deadline)
                  }}</span>
                </div>
              </router-link>
            </div>
            <div
              v-else-if="assignmentsLoaded"
              class="empty-activity empty-activity--guided"
            >
              <strong>{{ t("me.desk.recentAssignments.emptyTitle") }}</strong>
              <p>{{ t("me.desk.recentAssignments.emptyDescription") }}</p>
              <div class="empty-state-actions">
                <router-link to="/assignments" class="empty-state-link">
                  {{ t("me.desk.recentAssignments.emptyAction") }}
                </router-link>
              </div>
            </div>
            <div v-else-if="!loading" class="section-warning">
              <AlertTriangle :size="18" />
              <div class="section-warning__copy">
                <strong>{{
                  t("me.desk.messages.assignmentsUnavailableTitle")
                }}</strong>
                <p>{{ t("me.desk.messages.assignmentsUnavailable") }}</p>
              </div>
              <button
                class="section-warning__action"
                type="button"
                @click="loadData"
              >
                {{ t("common.retry") }}
              </button>
            </div>
          </section>
        </div>

        <!-- Right Column -->
        <div class="content-sidebar">
          <!-- Study Time Chart -->
          <section v-if="auth.isStudent" class="section-card system-card">
            <div class="section-header">
              <h2 class="section-title">
                <TrendingUp :size="20" />
                {{ t("me.desk.weekly.title") }}
              </h2>
            </div>
            <div v-if="weeklyHasSignal" class="chart-container">
              <div class="chart-bars">
                <div
                  v-for="(day, index) in weeklyData"
                  :key="index"
                  class="chart-bar-wrapper"
                >
                  <div
                    class="chart-bar"
                    :style="{
                      '--chart-scale':
                        day.hours === null ? 0 : day.hours / maxHours,
                    }"
                  ></div>
                  <span class="chart-value">{{
                    displayNumber(day.hours)
                  }}</span>
                  <span class="chart-label">{{ day.label }}</span>
                </div>
              </div>
              <div class="chart-summary">
                <span class="summary-value">{{ totalHours }}</span>
                <span class="summary-label">{{
                  t("me.desk.weekly.summary")
                }}</span>
              </div>
            </div>
            <div
              v-else-if="statsLoaded"
              class="empty-profile empty-profile--compact empty-profile--guided"
            >
              <TrendingUp :size="18" />
              <strong>{{ t("me.desk.weekly.emptyTitle") }}</strong>
              <p>{{ t("me.desk.weekly.emptyDescription") }}</p>
              <div class="empty-state-actions">
                <router-link to="/analytics" class="empty-state-link">
                  {{ t("me.desk.weekly.emptyAction") }}
                </router-link>
              </div>
            </div>
            <div v-else-if="!loading" class="section-warning">
              <AlertTriangle :size="18" />
              <div class="section-warning__copy">
                <strong>{{
                  t("me.desk.messages.weeklyUnavailableTitle")
                }}</strong>
                <p>{{ t("me.desk.messages.weeklyUnavailable") }}</p>
              </div>
              <button
                class="section-warning__action"
                type="button"
                @click="loadData"
              >
                {{ t("common.retry") }}
              </button>
            </div>
          </section>

          <!-- Quick Links -->
          <section class="section-card system-card">
            <div class="section-header">
              <h2 class="section-title">
                <MenuIcon :size="20" />
                {{ t("me.desk.quickLinks.title") }}
              </h2>
            </div>
            <div class="quick-links">
              <router-link
                v-if="auth.isStudent"
                to="/assistant"
                class="quick-link"
              >
                <Bot :size="20" />
                <span>{{ t("me.desk.quickLinks.assistant") }}</span>
              </router-link>
              <router-link to="/notices" class="quick-link">
                <Bell :size="20" />
                <span>{{ t("me.desk.quickLinks.notices") }}</span>
              </router-link>
              <button
                type="button"
                class="quick-link"
                :disabled="loggingOut"
                @click="handleLogout"
              >
                <ToggleLeft :size="20" />
                <span>{{ t("me.desk.quickLinks.logout") }}</span>
              </button>
            </div>
          </section>
        </div>
      </div>
    </div>

    <!-- Settings Dialog -->
    <el-dialog
      v-model="showSettings"
      :title="t('me.desk.settings.title')"
      width="400px"
      class="settings-dialog"
    >
      <div class="settings-content">
        <p class="settings-note">{{ t("me.desk.settings.themeImmediate") }}</p>
        <p class="settings-note">{{ t("me.desk.settings.profileReadOnly") }}</p>
        <div class="setting-item">
          <span class="setting-label">{{
            t("me.desk.settings.darkMode")
          }}</span>
          <el-switch
            :model-value="isDark"
            :aria-label="t('me.desk.settings.darkMode')"
            @change="changeTheme"
          />
        </div>
        <div class="setting-item">
          <span class="setting-label">{{
            t("me.desk.settings.notifications")
          }}</span>
          <router-link to="/notices">{{
            t("me.desk.quickLinks.notices")
          }}</router-link>
        </div>
        <p class="settings-note">
          {{ t("me.desk.settings.notificationsUnavailable") }}
        </p>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import AccountAvatar from "../components/common/AccountAvatar.vue";
import AvatarEditor from "../components/profile/AvatarEditor.vue";
import {
  Calendar,
  Trophy,
  Settings,
  Timer,
  BookOpen,
  FileText,
  TrendingUp,
  BarChart3,
  RefreshCw,
  AlertTriangle,
  Clock,
  CheckSquare,
  Check,
  Pencil,
  Menu as MenuIcon,
  Bot,
  Bell,
  ToggleLeft,
} from "lucide-vue-next";
import { useMeProfile } from "./me/useMeProfile";

const {
  router,
  auth,
  t,
  isDark,
  displayNumber,
  loading,
  refreshError,
  refreshUncertain,
  logoutError,
  loggingOut,
  displayName,
  roleLabel,
  profile,
  refreshing,
  recentAssignments,
  weeklyData,
  profileLoaded,
  statsLoaded,
  assignmentsLoaded,
  showSettings,
  overviewStats,
  stats,
  maxHours,
  totalHours,
  weeklyHasSignal,
  focusTags,
  weakTopics,
  riskFlags,
  learningStyleLabel,
  joinedDaysLabel,
  streakDaysLabel,
  pageWarningVisible,
  formatDate,
  formatRatio,
  getStatusClass,
  changeTheme,
  handleLogout,
  refreshProfile,
  loadData,
} = useMeProfile();
</script>

<style scoped src="./me/Me.part1.scoped.css"></style>

<style scoped src="./me/Me.part2.scoped.css"></style>

<style scoped src="./me/Me.part3.scoped.css"></style>
