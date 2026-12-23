<template>
  <div class="notices-page system-page">
    <section class="system-hero notices-hero">
      <div class="system-hero__grid">
        <div>
          <p class="system-kicker">
            <span>{{ t("noticesPage.hero.desk") }}</span>
            <span>{{
              t("noticesPage.hero.pending", { count: unreadCount ?? "--" })
            }}</span>
          </p>
          <h1 class="system-title">{{ t("noticesPage.hero.title") }}</h1>
          <p class="system-subtitle">{{ t("noticesPage.hero.subtitle") }}</p>
        </div>
      </div>

      <div class="system-stat-grid notices-stat-grid">
        <article
          v-for="stat in summaryCards"
          :key="stat.key"
          class="system-stat-card notices-stat-card"
        >
          <div class="system-stat-icon" :style="{ background: stat.gradient }">
            <component :is="stat.icon" :size="20" />
          </div>
          <div class="system-stat-copy">
            <small>{{ stat.label }}</small>
            <strong>{{ stat.value ?? "--" }}</strong>
            <span>{{ stat.hint }}</span>
          </div>
        </article>
      </div>
    </section>

    <p role="status" class="realtime-status">
      {{
        t(
          connected
            ? "noticesPage.states.realtimeConnected"
            : "noticesPage.states.realtimeOffline",
        )
      }}
    </p>
    <div class="notices-shell">
      <section class="system-card notices-main">
        <header class="notices-toolbar">
          <div>
            <span class="panel-kicker">{{ activeSectionEyebrow }}</span>
            <h2>{{ activeSectionTitle }}</h2>
            <p>{{ activeSectionDescription }}</p>
          </div>

          <div class="notices-toolbar__controls">
            <div class="system-pill-tabs notices-tabs">
              <button
                type="button"
                :class="{ active: activeTab === 'notices' }"
                :aria-pressed="activeTab === 'notices'"
                @focus="revealFocusedTab"
                @click="activeTab = 'notices'"
              >
                <Inbox :size="16" />
                <span>{{ t("noticesPage.tabs.notices") }}</span>
                <span v-if="unreadCount" class="tab-count">{{
                  unreadCount
                }}</span>
              </button>
              <button
                type="button"
                :class="{ active: activeTab === 'announcements' }"
                :aria-pressed="activeTab === 'announcements'"
                @focus="revealFocusedTab"
                @click="activeTab = 'announcements'"
              >
                <Megaphone :size="16" />
                <span>{{ t("noticesPage.tabs.announcements") }}</span>
              </button>
            </div>

            <div
              v-if="activeTab === 'notices' && notifications.length"
              class="toolbar-actions"
            >
              <button
                type="button"
                class="action-link"
                @click="loadNotificationMeta()"
              >
                <RefreshCw :size="16" />
                <span>{{ t("noticesPage.actions.refreshMeta") }}</span>
              </button>
              <button
                type="button"
                class="action-link"
                :disabled="writing"
                @click="markAllAsRead"
              >
                <CheckSquare :size="16" />
                <span>{{ t("noticesPage.actions.markAllRead") }}</span>
              </button>
              <button
                type="button"
                class="action-link danger"
                :disabled="writing"
                @click="clearAll"
              >
                <Trash2 :size="16" />
                <span>{{ t("noticesPage.actions.clearAll") }}</span>
              </button>
            </div>
          </div>
        </header>

        <div v-if="metaError" class="section-error" role="alert">
          <p>{{ t("noticesPage.states.metaFailed") }}</p>
          <button
            type="button"
            class="action-link"
            @click="loadNotificationMeta()"
          >
            {{ t("common.retry") }}
          </button>
        </div>
        <div v-if="activeTab === 'notices'" class="tab-content">
          <div v-if="loading" class="loading-list">
            <div v-for="i in 5" :key="i" class="skeleton-item"></div>
          </div>

          <div v-else-if="notificationError" class="section-error" role="alert">
            <p>{{ notificationError }}</p>
            <button
              type="button"
              class="action-link"
              @click="loadNotifications()"
            >
              {{ t("common.retry") }}
            </button>
          </div>
          <template v-else-if="notifications.length">
            <div v-if="missedNotifications.length" class="missed-panel">
              <div class="missed-header">
                <div>
                  <span class="panel-kicker">{{
                    t("noticesPage.sections.cleanupEyebrow")
                  }}</span>
                  <strong>{{
                    t("noticesPage.hero.missedMeta", {
                      count: missedNotifications.length,
                    })
                  }}</strong>
                </div>
                <button
                  type="button"
                  class="action-link"
                  @click.stop="loadNotificationMeta()"
                >
                  <RefreshCw :size="16" />
                  <span>{{ t("noticesPage.actions.refreshMeta") }}</span>
                </button>
              </div>
              <div class="missed-tags">
                <span
                  v-for="item in missedNotifications.slice(0, 3)"
                  :key="item.id"
                  class="missed-tag"
                >
                  {{ item.title }}
                </span>
              </div>
            </div>

            <div class="notices-list">
              <article
                v-for="(item, index) in notifications"
                :key="item.id"
                role="button"
                tabindex="0"
                :class="['notice-card', { unread: !item.read }]"
                :style="{ animationDelay: `${index * 0.05}s` }"
                @click="handleNotificationClick(item)"
                @keydown.enter.prevent="handleNotificationClick(item)"
                @keydown.space.prevent="handleNotificationClick(item)"
              >
                <div class="notice-icon" :class="getTypeClass(item.type)">
                  <component :is="getTypeIcon(item.type)" :size="18" />
                </div>
                <div class="notice-body">
                  <div class="notice-header">
                    <span class="notice-type">{{
                      getTypeLabel(item.type)
                    }}</span>
                    <span class="notice-time">{{
                      formatTime(item.createdAt)
                    }}</span>
                  </div>
                  <h3 class="notice-title">{{ item.title }}</h3>
                  <p class="notice-content">{{ item.content }}</p>
                </div>
                <span v-if="!item.read" class="notice-indicator"></span>
                <button
                  type="button"
                  class="delete-btn"
                  :aria-label="t('noticesPage.actions.deleteOne')"
                  :disabled="writing"
                  @click.stop="deleteNotification(item.id)"
                  @keydown.enter.stop
                  @keydown.space.stop
                >
                  <X :size="18" />
                </button>
              </article>
            </div>
          </template>

          <div v-else class="empty-state">
            <div class="empty-icon">
              <Inbox :size="20" />
            </div>
            <h3>{{ t("noticesPage.states.emptyNoticesTitle") }}</h3>
            <p>{{ t("noticesPage.states.emptyNoticesDescription") }}</p>
          </div>
        </div>

        <div v-else class="tab-content">
          <div v-if="announcementsLoading" class="loading-list">
            <div v-for="i in 3" :key="i" class="skeleton-item large"></div>
          </div>

          <div v-else-if="announcementError" class="section-error" role="alert">
            <p>{{ announcementError }}</p>
            <button
              type="button"
              class="action-link"
              @click="loadAnnouncements()"
            >
              {{ t("common.retry") }}
            </button>
          </div>
          <div v-else-if="announcements.length" class="announcements-list">
            <button
              v-for="(item, index) in announcements"
              :key="item.id"
              type="button"
              class="announcement-card"
              :style="{ animationDelay: `${index * 0.08}s` }"
              @click="viewAnnouncement(item)"
            >
              <div class="announcement-header">
                <span class="announcement-tag" :class="item.priority">
                  {{
                    item.priority === "HIGH"
                      ? t("noticesPage.priorities.high")
                      : t("noticesPage.priorities.normal")
                  }}
                </span>
                <span class="announcement-date">{{
                  formatDate(item.createdAt)
                }}</span>
              </div>
              <h3 class="announcement-title">{{ item.title }}</h3>
              <p class="announcement-preview">
                {{ limitText(item.content, 132) }}
              </p>
              <div class="announcement-footer">
                <span class="author">
                  <User :size="16" />
                  {{
                    item.creatorName || t("noticesPage.detail.authorFallback")
                  }}
                </span>
                <ArrowRight :size="16" />
              </div>
            </button>
          </div>

          <div v-else class="empty-state">
            <div class="empty-icon">
              <Megaphone :size="20" />
            </div>
            <h3>{{ t("noticesPage.states.emptyAnnouncementsTitle") }}</h3>
            <p>{{ t("noticesPage.states.emptyAnnouncementsDescription") }}</p>
          </div>
        </div>
      </section>

      <aside class="notices-side">
        <section class="system-card notices-side-card">
          <div class="side-card-head">
            <div>
              <span class="panel-kicker">{{
                t("noticesPage.sections.focusEyebrow")
              }}</span>
              <h3>{{ t("noticesPage.sections.focusTitle") }}</h3>
            </div>
          </div>

          <template v-if="latestAnnouncement">
            <strong class="side-card-title">{{
              latestAnnouncement.title
            }}</strong>
            <p class="side-card-desc">
              {{ limitText(latestAnnouncement.content, 120) }}
            </p>
            <div class="side-card-meta">
              <span>{{ formatDate(latestAnnouncement.createdAt) }}</span>
              <span>{{
                latestAnnouncement.creatorName ||
                t("noticesPage.detail.authorFallback")
              }}</span>
            </div>
            <div class="side-card-actions">
              <button
                type="button"
                class="side-btn side-btn--primary"
                @click="viewAnnouncement(latestAnnouncement)"
              >
                {{ t("noticesPage.actions.openAnnouncement") }}
              </button>
              <button
                type="button"
                class="side-btn side-btn--ghost"
                @click="activeTab = 'announcements'"
              >
                {{ t("noticesPage.actions.switchToAnnouncements") }}
              </button>
            </div>
          </template>
          <div v-else class="side-card-empty">
            {{
              announcementError ||
              (announcementsLoading
                ? t("noticesPage.states.loading")
                : t("noticesPage.states.emptyAnnouncementsDescription"))
            }}
          </div>
        </section>

        <section class="system-card notices-side-card">
          <div class="side-card-head">
            <div>
              <span class="panel-kicker">{{
                t("noticesPage.sections.cleanupEyebrow")
              }}</span>
              <h3>{{ t("noticesPage.sections.cleanupTitle") }}</h3>
            </div>
          </div>
          <p class="side-card-desc">
            {{ t("noticesPage.sections.cleanupDescription") }}
          </p>
          <ul class="focus-list">
            <li>
              <span>{{ t("noticesPage.summary.unread") }}</span>
              <strong>{{ unreadCount ?? "--" }}</strong>
            </li>
            <li>
              <span>{{ t("noticesPage.summary.missed") }}</span>
              <strong>{{ missedCount }}</strong>
            </li>
            <li>
              <span>{{ t("noticesPage.summary.important") }}</span>
              <strong>{{ importantCount }}</strong>
            </li>
          </ul>
        </section>
      </aside>
    </div>

    <el-dialog
      v-model="showDetail"
      :title="selectedAnnouncement?.title"
      width="600px"
      class="detail-dialog"
    >
      <div v-if="selectedAnnouncement" class="detail-content">
        <div class="detail-meta">
          <span class="meta-item">
            <User :size="16" />
            {{
              selectedAnnouncement.creatorName ||
              t("noticesPage.detail.authorFallback")
            }}
          </span>
          <span class="meta-item">
            <Calendar :size="16" />
            {{ formatDate(selectedAnnouncement.createdAt) }}
          </span>
        </div>
        <!-- SECURITY-002 FIX: 使用v-safe-html替代v-html -->
        <div
          class="detail-body"
          v-safe-html="formattedAnnouncementContent"
        ></div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Bot,
  Calendar,
  CheckCircle,
  CheckSquare,
  Inbox,
  Info,
  Megaphone,
  RefreshCw,
  Trash2,
  User,
  X,
} from "lucide-vue-next";
import { vSafeHtml } from "@/utils/sanitize";
import { useNoticesPage } from "./notices/useNoticesPage";

const {
  t, locale, auth, authorized, router, activeTab, loading, announcementsLoading,
  notifications, announcements, showDetail, selectedAnnouncement, serverUnreadCount,
  notificationError, announcementError, metaError, metaLoaded, writing, listRequest,
  metaRequest, announcementRequest, missedNotifications, accountEpoch, unreadCount,
  missedCount, importantCount, loadErrorMessage, latestAnnouncement,
  priorityAnnouncementCount, activeSectionEyebrow, activeSectionTitle,
  activeSectionDescription, summaryCards, formattedAnnouncementContent,
  revealFocusedTab, formatTime, formatDate, limitText, getTypeIcon, getTypeLabel,
  getTypeClass, mutateNotifications, handleNotificationClick, markAllAsRead, clearAll,
  deleteNotification, viewAnnouncement, loadNotifications, loadNotificationMeta,
  loadAnnouncements, refreshAccount, connected, notificationRevision,
} = useNoticesPage();
</script>

<style scoped src="./notices/Notices.part1.scoped.css"></style>

<style scoped src="./notices/Notices.part2.scoped.css"></style>
