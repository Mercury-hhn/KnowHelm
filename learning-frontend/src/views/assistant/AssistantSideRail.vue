<template>
  <aside class="assistant-side">
    <section
      class="system-card assistant-inspector"
      :aria-label="t('assistant.workspace.inspector.label')"
    >
      <div
        class="inspector-tabs"
        role="tablist"
        :aria-label="t('assistant.workspace.inspector.label')"
      >
        <button
          type="button"
          role="tab"
          class="inspector-tab"
          :class="{ 'is-active': activeTab === 'sessions' }"
          :aria-selected="activeTab === 'sessions'"
          @click="activeTab = 'sessions'"
        >
          <span>{{ t("assistant.workspace.inspector.tabs.sessions") }}</span>
          <small class="inspector-tab__count tabular-nums">{{
            sessionCount
          }}</small>
        </button>
        <button
          type="button"
          role="tab"
          class="inspector-tab"
          :class="{ 'is-active': activeTab === 'memory' }"
          :aria-selected="activeTab === 'memory'"
          @click="activeTab = 'memory'"
        >
          <span>{{ t("assistant.workspace.inspector.tabs.memory") }}</span>
          <small class="inspector-tab__count tabular-nums">{{
            memoryCount
          }}</small>
        </button>
        <button
          type="button"
          role="tab"
          class="inspector-tab"
          :class="{ 'is-active': activeTab === 'saved' }"
          :aria-selected="activeTab === 'saved'"
          @click="activeTab = 'saved'"
        >
          <span>{{ t("assistant.workspace.inspector.tabs.saved") }}</span>
          <small class="inspector-tab__count tabular-nums">{{
            savedCount
          }}</small>
        </button>
      </div>

      <div
        v-show="activeTab === 'sessions'"
        class="inspector-pane"
        role="tabpanel"
      >
        <div class="session-header-controls">
          <button
            v-if="sessionViewMode !== 'trash'"
            type="button"
            class="assistant-side-btn"
            :disabled="creatingSession || coursesUnavailable"
            @click="startNewSession"
          >
            <Plus :size="15" />
            <span>{{ t("assistant.workspace.sessions.newChat") }}</span>
          </button>
          <button
            type="button"
            class="assistant-side-trash-btn"
            :class="{ 'is-active': sessionViewMode === 'trash' }"
            :aria-pressed="sessionViewMode === 'trash'"
            @click="
              switchSessionViewMode(
                sessionViewMode === 'trash' ? 'active' : 'trash',
              )
            "
          >
            <RotateCcw v-if="sessionViewMode === 'trash'" :size="14" />
            <Trash2 v-else :size="14" />
            <span>{{
              sessionViewMode === "trash"
                ? t("assistant.workspace.recycleBin.backToActive")
                : t("assistant.workspace.recycleBin.title")
            }}</span>
          </button>
        </div>

        <div v-if="sessionViewMode === 'trash'" class="session-list">
          <div v-if="trashedSessionsLoading" class="assistant-side-empty">
            <span>{{ t("common.loading") }}</span>
          </div>
          <div v-else-if="!trashedSessions.length" class="assistant-side-empty">
            <strong>{{ t("assistant.workspace.recycleBin.empty") }}</strong>
          </div>
          <article
            v-for="session in trashedSessions"
            v-else
            :key="`trash-${session.id}`"
            class="session-item"
          >
            <div class="session-item__main">
              <strong>{{
                session.title || t("assistant.workspace.sessions.newSession")
              }}</strong>
              <span>{{ formatDate(session.deletedAt || session.updatedAt) }}</span>
            </div>
            <div class="session-item__actions">
              <button
                type="button"
                class="session-item__action"
                :title="t('assistant.workspace.recycleBin.restore')"
                :aria-label="t('assistant.workspace.recycleBin.restore')"
                @click.stop="restoreTrashedSession(session)"
              >
                <RotateCcw :size="14" />
              </button>
              <button
                type="button"
                class="session-item__action is-danger"
                :title="t('assistant.workspace.recycleBin.permanentDelete')"
                :aria-label="
                  t('assistant.workspace.recycleBin.permanentDelete')
                "
                @click.stop="permanentlyDeleteTrashedSession(session)"
              >
                <Trash2 :size="14" />
              </button>
            </div>
          </article>
        </div>

        <div v-else-if="sessions.length" class="session-list">
          <article
            v-for="session in sessions"
            :key="session.id"
            class="session-item"
            :class="{ active: session.id === activeSessionId }"
          >
            <button
              type="button"
              class="session-item__main"
              :aria-current="session.id === activeSessionId ? 'true' : null"
              @click="loadSession(session.id)"
            >
              <strong>{{
                session.title || t("assistant.workspace.sessions.newSession")
              }}</strong>
              <span>{{ formatDate(session.createdAt) }}</span>
            </button>
            <div class="session-item__actions">
              <button
                type="button"
                class="session-item__action"
                :aria-label="
                  t('assistant.workspace.sessions.renameAria', {
                    title:
                      session.title ||
                      t('assistant.workspace.sessions.newSession'),
                  })
                "
                @click.stop="renameSession(session)"
              >
                <Pencil :size="13" />
              </button>
              <button
                type="button"
                class="session-item__action is-danger"
                :aria-label="
                  t('assistant.workspace.sessions.deleteAria', {
                    title:
                      session.title ||
                      t('assistant.workspace.sessions.newSession'),
                  })
                "
                @click.stop="deleteSession(session)"
              >
                <Trash2 :size="13" />
              </button>
            </div>
          </article>
        </div>

        <div
          v-else
          class="assistant-side-empty"
          :class="{ 'is-warning': sessionsUnavailable }"
        >
          <strong>{{
            sessionsUnavailable
              ? t("assistant.workspace.sessions.unavailable")
              : t("assistant.workspace.sessions.empty")
          }}</strong>
          <span v-if="sessionsUnavailable">{{
            t("assistant.workspace.sessions.unavailableHint")
          }}</span>
        </div>
      </div>

      <div
        v-show="activeTab === 'memory'"
        class="inspector-pane"
        role="tabpanel"
      >
        <AssistantMemoryPanel
          :active-course-id="selectedCourseId"
          :clear-busy="memoryClearBusy"
          :error="memoryError"
          :item-busy="memoryItemBusy"
          :item-errors="memoryItemErrors"
          :loading="memoryLoading"
          :l1-loading="l1TracesLoading"
          :l1-traces="l1Traces"
          :synthesize-busy="synthesizeBusy"
          :memories="assistantMemories"
          :scope="memoryScope"
          :status="memoryStatus"
          :success-message="memorySuccess"
          @refresh="loadMemories"
          @refresh-traces="loadL1Traces"
          @synthesize="synthesizeL3Memory"
          @jump-evidence="jumpToMemoryEvidence"
          @filter-change="handleMemoryFilterChange"
          @confirm="confirmMemory"
          @disable="disableMemory"
          @enable="enableMemory"
          @delete="deleteMemory"
          @edit="editMemory"
          @clear="clearMemories"
        />
      </div>

      <div
        v-show="activeTab === 'saved'"
        class="inspector-pane"
        role="tabpanel"
      >
        <AssistantSavedAssetsPanel
          :assets="
            savedAssetViewMode === 'trash'
              ? trashedSavedAssets
              : assistantSavedAssets
          "
          :error="savedAssetError"
          :loading="
            savedAssetViewMode === 'trash'
              ? trashedSavedAssetsLoading
              : savedAssetLoading
          "
          :success-message="savedAssetSuccess"
          :trash-mode="savedAssetViewMode === 'trash'"
          @refresh="
            savedAssetViewMode === 'trash'
              ? switchSavedAssetViewMode('trash')
              : loadSavedAssets()
          "
          @toggle-trash="
            switchSavedAssetViewMode(
              savedAssetViewMode === 'trash' ? 'active' : 'trash',
            )
          "
          @soft-delete="softDeleteSavedAssetItem"
          @restore="restoreSavedAssetItem"
          @permanent-delete="permanentlyDeleteSavedAssetItem"
        />
      </div>
    </section>
  </aside>
</template>

<script setup>
import { computed, inject, ref } from "vue";
import AssistantMemoryPanel from "@/components/assistant/AssistantMemoryPanel.vue";
import AssistantSavedAssetsPanel from "@/components/assistant/AssistantSavedAssetsPanel.vue";
import { Pencil, Plus, RotateCcw, Trash2 } from "lucide-vue-next";
import { ASSISTANT_CONTEXT_KEY } from "./useAssistantWorkspace";

const activeTab = ref("sessions");

const ctx = inject(ASSISTANT_CONTEXT_KEY);
const {
  t,
  sessions,
  sessionsUnavailable,
  activeSessionId,
  selectedCourseId,
  memoryLoading,
  memoryError,
  memorySuccess,
  memoryScope,
  memoryStatus,
  memoryClearBusy,
  memoryItemBusy,
  memoryItemErrors,
  savedAssetLoading,
  savedAssetError,
  savedAssetSuccess,
  assistantMemories,
  assistantSavedAssets,
  l1Traces,
  l1TracesLoading,
  synthesizeBusy,
  loadL1Traces,
  synthesizeL3Memory,
  jumpToMemoryEvidence,
  formatDate,
  loadSavedAssets,
  loadMemories,
  handleMemoryFilterChange,
  confirmMemory,
  disableMemory,
  enableMemory,
  editMemory,
  deleteMemory,
  clearMemories,
  renameSession,
  deleteSession,
  sessionViewMode,
  trashedSessions,
  trashedSessionsLoading,
  switchSessionViewMode,
  restoreTrashedSession,
  permanentlyDeleteTrashedSession,
  savedAssetViewMode,
  trashedSavedAssets,
  trashedSavedAssetsLoading,
  switchSavedAssetViewMode,
  softDeleteSavedAssetItem,
  restoreSavedAssetItem,
  permanentlyDeleteSavedAssetItem,
  creatingSession,
  startNewSession,
  loadSession,
  coursesUnavailable,
} = ctx;

const sessionCount = computed(() =>
  Array.isArray(sessions.value) ? sessions.value.length : 0,
);
const memoryCount = computed(() =>
  Array.isArray(assistantMemories.value) ? assistantMemories.value.length : 0,
);
const savedCount = computed(() =>
  Array.isArray(assistantSavedAssets.value)
    ? assistantSavedAssets.value.length
    : 0,
);
</script>

<style scoped src="./Assistant.part1.scoped.css"></style>
<style scoped src="./Assistant.part2.scoped.css"></style>
<style scoped src="./Assistant.part3.scoped.css"></style>
