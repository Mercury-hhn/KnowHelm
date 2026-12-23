<template>
  <div class="messages-page system-page">
    <section class="messages-hero system-card">
      <div class="hero-copy">
        <span class="hero-eyebrow">{{ t("messagesPage.hero.kicker") }}</span>
        <h1 class="hero-title">{{ t("messagesPage.hero.title") }}</h1>
        <p class="hero-sub">{{ t("messagesPage.hero.subtitle") }}</p>
      </div>
      <div
        class="message-metrics"
        :aria-label="t('messagesPage.metrics.statusAria')"
      >
        <div class="message-metric">
          <span>{{ conversationsReady ? conversations.length : "--" }}</span>
          <small>{{ t("messagesPage.metrics.conversations") }}</small>
        </div>
        <div class="message-metric">
          <span>{{ unreadTotal }}</span>
          <small>{{ t("messagesPage.metrics.unread") }}</small>
        </div>
      </div>
    </section>

    <div class="messages-layout">
      <aside class="conversations-panel system-card">
        <div class="conv-header">
          <h3>{{ t("messagesPage.conversations.title") }}</h3>
          <button
            type="button"
            class="new-chat-btn"
            @click="showNewChat = true"
          >
            {{ t("messagesPage.actions.newChat") }}
          </button>
        </div>
        <div v-if="loadingConvs" class="state-tip">
          {{ t("messagesPage.states.loading") }}
        </div>
        <div
          v-else-if="conversationsLoadError && !conversations.length"
          class="state-panel state-panel--error"
          role="alert"
        >
          <strong>{{
            t("messagesPage.messages.loadConversationsFailed")
          }}</strong>
          <p>{{ t("common.error") }}</p>
          <button
            type="button"
            class="state-action"
            @click="loadConversations()"
          >
            {{ t("common.retry") }}
          </button>
        </div>
        <div v-else>
          <div
            v-if="conversationsLoadError"
            class="state-inline state-inline--error"
            role="alert"
          >
            <span>{{
              t("messagesPage.messages.loadConversationsFailed")
            }}</span>
            <button
              type="button"
              class="state-link"
              @click="loadConversations()"
            >
              {{ t("common.retry") }}
            </button>
          </div>
          <div v-if="!conversations.length" class="state-tip">
            {{ t("messagesPage.conversations.empty") }}
          </div>
          <ul v-else class="conv-list">
            <li v-for="conv in conversations" :key="conv.peerId">
              <button
                type="button"
                class="conv-item"
                :class="{ active: activePeerId === conv.peerId }"
                @click="openConversation(conv)"
              >
                <div class="conv-avatar">
                  {{ (conv.peerName || "U").charAt(0).toUpperCase() }}
                </div>
                <div class="conv-info">
                  <div class="conv-name">{{ conv.peerName }}</div>
                  <div class="conv-preview">
                    {{
                      conv.lastMessage ||
                      t("messagesPage.conversations.noMessage")
                    }}
                  </div>
                </div>
                <span v-if="conv.unread" class="unread-badge">{{
                  conv.unread
                }}</span>
              </button>
            </li>
          </ul>
        </div>
      </aside>

      <section class="chat-panel system-card">
        <div v-if="!activePeerId" class="chat-empty">
          <MessageSquare :size="48" />
          <p>{{ t("messagesPage.chat.empty") }}</p>
        </div>
        <template v-else>
          <div class="chat-header">
            <div class="chat-peer-name">{{ activePeerName }}</div>
            <div v-if="readReceiptError" class="state-inline" role="alert">
              <span>{{ t("messagesPage.messages.readUnconfirmed") }}</span>
              <button
                type="button"
                class="state-link"
                :disabled="loadingMessages"
                @click="retryActiveConversation"
              >
                {{ t("common.retry") }}
              </button>
            </div>
            <button
              v-if="hasEarlier"
              type="button"
              class="state-link"
              :disabled="loadingEarlier || loadingMessages"
              @click="loadEarlier"
            >
              {{ t("messagesPage.actions.earlier") }}
            </button>
            <span v-if="earlierError" role="alert">{{
              t("messagesPage.messages.loadMessagesFailed")
            }}</span>
          </div>
          <div class="chat-messages" ref="chatMessagesRef">
            <div v-if="loadingMessages" class="state-tip">
              {{ t("messagesPage.states.loading") }}
            </div>
            <div
              v-else-if="messagesLoadError"
              class="state-panel state-panel--error"
              role="alert"
            >
              <strong>{{
                t("messagesPage.messages.loadMessagesFailed")
              }}</strong>
              <p>{{ t("common.error") }}</p>
              <button
                type="button"
                class="state-action"
                @click="retryActiveConversation"
              >
                {{ t("common.retry") }}
              </button>
            </div>
            <template v-else>
              <div
                v-for="msg in messages"
                :key="msg.id"
                class="chat-msg"
                :class="msg.senderId === currentUserId ? 'self' : 'other'"
              >
                <div class="chat-bubble">{{ msg.content }}</div>
                <div class="chat-time">{{ formatTime(msg.createdAt) }}</div>
              </div>
            </template>
          </div>
          <div class="chat-input-area">
            <el-input
              v-model="inputContent"
              class="chat-input"
              type="textarea"
              :rows="2"
              :placeholder="t('messagesPage.chat.inputPlaceholder')"
              :disabled="sending || sendUncertain"
              @keydown.enter.exact.prevent="sendMessage"
            />
            <button
              type="button"
              class="send-btn"
              :disabled="
                !inputContent.trim() ||
                sending ||
                sendUncertain ||
                loadingMessages ||
                messagesLoadError
              "
              @click="sendMessage"
            >
              {{
                sending
                  ? t("messagesPage.actions.sending")
                  : t("messagesPage.actions.send")
              }}
            </button>
          </div>
          <div
            v-if="sendUncertain"
            class="state-inline state-inline--error"
            role="alert"
          >
            <span>{{ t("messagesPage.messages.sendUncertain") }}</span>
            <button
              type="button"
              class="state-link"
              :disabled="loadingMessages"
              @click="retryActiveConversation"
            >
              {{ t("common.refresh") }}
            </button>
            <button
              type="button"
              class="state-link"
              :disabled="loadingMessages || messagesLoadError"
              @click="finishDeliveryCheck"
            >
              {{ t("messagesPage.actions.finishCheck") }}
            </button>
          </div>
        </template>
      </section>
    </div>

    <el-dialog
      v-model="showNewChat"
      class="messages-new-chat-dialog"
      :title="t('messagesPage.newChatTitle')"
      width="min(460px, 92vw)"
      @open="loadContacts()"
    >
      <el-form label-position="top">
        <el-form-item label="搜索联系人（同班同学 / 授课教师）">
          <div class="contact-search-row">
            <el-input
              v-model="contactKeyword"
              clearable
              placeholder="输入姓名、用户名或用户 ID 搜索"
              @input="loadContacts"
            />
          </div>
          <div v-if="loadingContacts" class="contact-list-hint">加载联系人中...</div>
          <div v-else-if="contacts.length" class="contact-pick-list">
            <button
              v-for="contact in contacts"
              :key="contact.id"
              type="button"
              class="contact-pick-item"
              :class="{ active: Number(newChatUserId) === Number(contact.id) }"
              @click="selectContact(contact)"
            >
              <strong>{{ contact.nickname || contact.username }}</strong>
              <span>{{ contact.role === "TEACHER" ? "教师" : contact.role === "ADMIN" ? "管理员" : "学生" }} · #{{ contact.id }}</span>
            </button>
          </div>
          <div v-else class="contact-list-hint">暂无匹配联系人，也可直接输入下方用户 ID</div>
        </el-form-item>
        <el-form-item :label="t('messagesPage.dialog.userId')">
          <el-input
            v-model.number="newChatUserId"
            type="number"
            :placeholder="t('messagesPage.dialog.userIdPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showNewChat = false">{{
          t("messagesPage.actions.cancel")
        }}</el-button>
        <el-button type="primary" @click="startNewChat">{{
          t("messagesPage.actions.startChat")
        }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import { useWebSocket } from "@/hooks/useWebSocket";
import { onBeforeRouteLeave } from "vue-router";
import { MessageSquare } from "lucide-vue-next";
import { ElMessage, ElMessageBox } from "element-plus";
import http from "@/api/http";
import dayjs from "dayjs";

const auth = useAuthStore();
const { t } = useI18n();
const currentUserId = computed(() => auth.profile?.id || auth.user?.id);
const unreadTotal = computed(() =>
  conversationsReady.value &&
  conversations.value.every(
    (item) => Number.isInteger(item.unread) && item.unread >= 0,
  )
    ? conversations.value.reduce((total, item) => total + item.unread, 0)
    : "--",
);

const conversations = ref([]);
const messages = ref([]);
const activePeerId = ref(null);
const activePeerName = ref("");
const activeConversation = ref(null);
const inputContent = ref("");
const loadingConvs = ref(false);
const conversationsLoadError = ref(false);
const conversationsReady = ref(false);
const loadingMessages = ref(false);
const messagesLoadError = ref(false);
const readReceiptError = ref(false);
const hasEarlier = ref(false),
  loadingEarlier = ref(false),
  earlierError = ref(false);
let historyPage = 1;
const sending = ref(false);
const pendingSend = ref(null);
const sendUncertain = computed(() => !!pendingSend.value && !sending.value);
const showNewChat = ref(false);
const newChatUserId = ref(null);
const newChatPeerName = ref("");
const contactKeyword = ref("");
const contacts = ref([]);
const loadingContacts = ref(false);
const chatMessagesRef = ref(null);
let accountEpoch = 0;
let conversationEpoch = 0;
let listEpoch = 0;
let selectionEpoch = 0;
const authorized = () =>
  Boolean(
    auth.token &&
      currentUserId.value &&
      ["STUDENT", "TEACHER", "ADMIN"].includes(auth.profile?.role),
  );
const validId = (value) => Number.isInteger(value) && value > 0;
const chronological = (a, b) => {
  const delta = Date.parse(a.createdAt) - Date.parse(b.createdAt);
  return Number.isFinite(delta) && delta !== 0 ? delta : a.id - b.id;
};
const listData = (response) => {
  if (response.data?.code != null && response.data.code !== 0)
    throw new Error("Business request rejected");
  if (!Array.isArray(response.data?.data))
    throw new Error("Invalid message list");
  return response.data.data;
};

const formatTime = (value) => (value ? dayjs(value).format("MM-DD HH:mm") : "");

const loadConversations = async (scope = accountEpoch) => {
  if (!authorized() || scope !== accountEpoch) return;
  const request = ++listEpoch;
  loadingConvs.value = true;
  conversationsReady.value = false;
  conversationsLoadError.value = false;
  try {
    const response = await http.get("/api/messages/conversations", {
      silentHttpError: true,
    });
    if (scope !== accountEpoch || request !== listEpoch) return;
    const rows = listData(response);
    if (!rows.every((row) => validId(row.peerId)))
      throw new Error("Invalid conversation");
    conversations.value = rows;
    conversationsReady.value = true;
  } catch (error) {
    if (scope !== accountEpoch || request !== listEpoch) return;
    conversationsLoadError.value = true;
    console.warn("[Messages] conversations load failed", error);
  } finally {
    if (scope === accountEpoch && request === listEpoch)
      loadingConvs.value = false;
  }
};

const openConversation = async (conv) => {
  if (!authorized() || !validId(conv.peerId)) return;
  if (sending.value) return;
  if (
    conv.peerId !== activePeerId.value &&
    (sending.value || pendingSend.value)
  )
    return;
  const initialScope = accountEpoch;
  const selection = ++selectionEpoch;
  if (conv.peerId !== activePeerId.value && inputContent.value.trim()) {
    try {
      await ElMessageBox.confirm(t("messagesPage.messages.discardDraft"));
    } catch {
      return;
    }
    if (
      initialScope !== accountEpoch ||
      selection !== selectionEpoch ||
      sending.value ||
      pendingSend.value
    )
      return;
  }
  if (conv.peerId !== activePeerId.value) inputContent.value = "";
  const requestEpoch = ++conversationEpoch;
  const scope = accountEpoch;
  activePeerId.value = conv.peerId;
  activePeerName.value = conv.peerName;
  activeConversation.value = conv;
  messages.value = [];
  historyPage = 1;
  hasEarlier.value = false;
  loadingEarlier.value = false;
  earlierError.value = false;
  loadingMessages.value = true;
  messagesLoadError.value = false;
  readReceiptError.value = false;
  try {
    const response = await http.get(
      `/api/messages/conversation/${conv.peerId}`,
      { params: { page: 1, size: 50, order: "desc" } },
    );
    if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
    const rows = listData(response);
    if (
      !rows.every(
        (row) =>
          validId(row.id) &&
          ((row.senderId === currentUserId.value &&
            row.receiverId === conv.peerId) ||
            (row.receiverId === currentUserId.value &&
              row.senderId === conv.peerId)),
      )
    )
      throw new Error("Invalid conversation messages");
    messages.value = [...rows].sort(chronological);
    hasEarlier.value = rows.length === 50;
    try {
      const receipt = await http.put(`/api/messages/read/${conv.peerId}`);
      if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
      if (receipt.data?.code != null && receipt.data.code !== 0)
        throw new Error("Read receipt rejected");
      await loadConversations(scope);
    } catch {
      if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
      readReceiptError.value = true;
    }
    await nextTick();
    scrollToBottom();
  } catch {
    if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
    messagesLoadError.value = true;
    messages.value = [];
    ElMessage.error(t("messagesPage.messages.loadMessagesFailed"));
  } finally {
    if (scope === accountEpoch && requestEpoch === conversationEpoch)
      loadingMessages.value = false;
  }
};

const retryActiveConversation = () => {
  if (!activeConversation.value) return;
  return openConversation(activeConversation.value);
};

const loadEarlier = async () => {
  if (
    !authorized() ||
    loadingEarlier.value ||
    loadingMessages.value ||
    !hasEarlier.value
  )
    return;
  const scope = accountEpoch,
    version = conversationEpoch,
    peer = activePeerId.value;
  loadingEarlier.value = true;
  earlierError.value = false;
  try {
    const response = await http.get(`/api/messages/conversation/${peer}`, {
      params: { page: historyPage + 1, size: 50, order: "desc" },
    });
    if (scope !== accountEpoch || version !== conversationEpoch) return;
    const rows = listData(response);
    if (
      !rows.every(
        (row) =>
          validId(row.id) &&
          ((row.senderId === currentUserId.value && row.receiverId === peer) ||
            (row.receiverId === currentUserId.value && row.senderId === peer)),
      )
    )
      throw new Error("Invalid conversation messages");
    messages.value = [
      ...new Map(
        [...rows, ...messages.value].map((row) => [row.id, row]),
      ).values(),
    ].sort(chronological);
    ++historyPage;
    hasEarlier.value = rows.length === 50;
  } catch {
    if (scope === accountEpoch && version === conversationEpoch)
      earlierError.value = true;
  } finally {
    if (scope === accountEpoch && version === conversationEpoch)
      loadingEarlier.value = false;
  }
};

const finishDeliveryCheck = async () => {
  const pending = pendingSend.value,
    scope = accountEpoch,
    peer = activePeerId.value;
  if (!pending || loadingMessages.value || messagesLoadError.value) return;
  try {
    await ElMessageBox.confirm(t("messagesPage.messages.finishCheckConfirm"));
  } catch {
    return;
  }
  if (
    scope !== accountEpoch ||
    peer !== activePeerId.value ||
    pending !== pendingSend.value
  )
    return;
  pendingSend.value = null;
  inputContent.value = "";
};

const scrollToBottom = () => {
  if (chatMessagesRef.value) {
    chatMessagesRef.value.scrollTop = chatMessagesRef.value.scrollHeight;
  }
};

const sendMessage = async () => {
  const content = inputContent.value.trim();
  if (
    !authorized() ||
    !content ||
    !validId(activePeerId.value) ||
    sending.value ||
    pendingSend.value ||
    loadingMessages.value ||
    messagesLoadError.value
  )
    return;
  const scope = accountEpoch;
  const requestEpoch = conversationEpoch;
  const peerId = activePeerId.value;
  const pending = {
    peerId,
    content,
  };
  pendingSend.value = pending;
  sending.value = true;
  try {
    const { data } = await http.post("/api/messages", {
      receiverId: peerId,
      content,
    });
    if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
    const saved = data?.data;
    if (
      (data?.code != null && data.code !== 0) ||
      !validId(saved?.id) ||
      saved.senderId !== currentUserId.value ||
      saved.receiverId !== peerId ||
      saved.content !== content
    )
      throw new Error("Unconfirmed message write");
    messages.value.push(saved);
    pendingSend.value = null;
    inputContent.value = "";
    await nextTick();
    scrollToBottom();
    await loadConversations(scope);
  } catch (e) {
    if (scope !== accountEpoch || requestEpoch !== conversationEpoch) return;
    const status = Number(e?.response?.status),
      code = Number(e?.response?.data?.code);
    if (
      !(status >= 500 || code >= 500) &&
      ((status >= 400 && status < 500) || (code >= 400 && code < 500))
    )
      pendingSend.value = null;
    ElMessage.error(
      e?.response?.data?.msg || t("messagesPage.messages.sendFailed"),
    );
  } finally {
    if (scope === accountEpoch && requestEpoch === conversationEpoch) {
      sending.value = false;
      if (pendingSend.value) await retryActiveConversation();
    }
  }
};

const loadContacts = async () => {
  if (!authorized()) return;
  const scope = accountEpoch;
  loadingContacts.value = true;
  try {
    const res = await http.get("/api/messages/contacts", {
      params: contactKeyword.value.trim()
        ? { keyword: contactKeyword.value.trim() }
        : undefined,
      silentHttpError: true,
    });
    if (scope !== accountEpoch) return;
    contacts.value = Array.isArray(res?.data?.data) ? res.data.data : [];
  } catch {
    if (scope === accountEpoch) contacts.value = [];
  } finally {
    if (scope === accountEpoch) loadingContacts.value = false;
  }
};

const selectContact = (contact) => {
  newChatUserId.value = Number(contact.id);
  newChatPeerName.value = contact.nickname || contact.username || "";
};

const startNewChat = () => {
  if (!validId(newChatUserId.value)) return;
  const matched = contacts.value.find(
    (c) => Number(c.id) === Number(newChatUserId.value),
  );
  const resolvedName =
    matched?.nickname ||
    matched?.username ||
    newChatPeerName.value ||
    t("messagesPage.fallbacks.user", { id: newChatUserId.value });
  showNewChat.value = false;
  openConversation({
    peerId: newChatUserId.value,
    peerName: resolvedName,
  });
  newChatUserId.value = null;
  newChatPeerName.value = "";
};

const refreshAccount = async () => {
  const scope = ++accountEpoch;
  ++conversationEpoch;
  ++listEpoch;
  ++selectionEpoch;
  conversations.value = [];
  messages.value = [];
  activePeerId.value = null;
  activePeerName.value = "";
  activeConversation.value = null;
  inputContent.value = "";
  sending.value = false;
  pendingSend.value = null;
  showNewChat.value = false;
  hasEarlier.value = false;
  loadingEarlier.value = false;
  earlierError.value = false;
  newChatUserId.value = null;
  conversationsReady.value = false;
  loadingConvs.value = false;
  loadingMessages.value = false;
  conversationsLoadError.value = false;
  messagesLoadError.value = false;
  readReceiptError.value = false;
  if (authorized()) await loadConversations(scope);
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  (next, previous) => {
    if (!previous || next.join(":") === previous.join(":")) return;
    void refreshAccount();
  },
  { flush: "sync" },
);

const { notificationRevision } = useWebSocket({ owner: false });
let realtimeRequest = 0;
watch(notificationRevision, async () => {
  if (!authorized()) return;
  const scope = accountEpoch;
  const version = conversationEpoch;
  const peer = activePeerId.value;
  const request = ++realtimeRequest;
  void loadConversations(scope);
  // Realtime refresh never acknowledges reads or resolves an uncertain send.
  if (
    !validId(peer) ||
    loadingMessages.value ||
    sending.value ||
    pendingSend.value
  )
    return;
  try {
    const response = await http.get(`/api/messages/conversation/${peer}`, {
      params: { page: 1, size: 50, order: "desc" },
      silentHttpError: true,
    });
    if (
      scope !== accountEpoch ||
      version !== conversationEpoch ||
      request !== realtimeRequest ||
      sending.value ||
      pendingSend.value
    )
      return;
    const rows = listData(response);
    if (
      !rows.every(
        (row) =>
          validId(row.id) &&
          ((row.senderId === currentUserId.value && row.receiverId === peer) ||
            (row.receiverId === currentUserId.value && row.senderId === peer)),
      )
    )
      throw new Error("Invalid conversation messages");
    messages.value = [
      ...new Map(
        [...messages.value, ...rows].map((row) => [row.id, row]),
      ).values(),
    ].sort(chronological);
    messagesLoadError.value = false;
  } catch {
    if (
      scope === accountEpoch &&
      version === conversationEpoch &&
      request === realtimeRequest &&
      !sending.value &&
      !pendingSend.value
    )
      messagesLoadError.value = true;
  }
});
const protectDraft = (event) => {
  if (!inputContent.value.trim() && !pendingSend.value) return;
  event.preventDefault();
  event.returnValue = "";
};
onBeforeRouteLeave(async () => {
  const scope = accountEpoch;
  if (!inputContent.value.trim() && !pendingSend.value) return true;
  try {
    await ElMessageBox.confirm(t("messagesPage.messages.discardDraft"));
    return scope === accountEpoch;
  } catch {
    return false;
  }
});
onMounted(() => {
  window.addEventListener("beforeunload", protectDraft);
  return refreshAccount();
});
onBeforeUnmount(() => {
  window.removeEventListener("beforeunload", protectDraft);
  ++accountEpoch;
  ++conversationEpoch;
});
</script>

<style scoped>
.messages-page {
  --color-text: var(--text-primary);
  --color-text-primary: var(--text-primary);
  --color-text-secondary: var(--text-secondary);
  --color-text-muted: var(--text-secondary);
  --color-surface: var(--surface-1);
  font-size: 1rem;
}
.messages-page button {
  min-height: 44px;
}
.messages-page button:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 3px;
}
.messages-layout > *,
.chat-input-area > * {
  min-width: 0;
}
.messages-page .new-chat-btn,
.messages-page .chat-msg.other .chat-bubble,
.messages-page .chat-input {
  background: var(--surface-1);
  color: var(--text-primary);
}
.messages-page .send-btn,
.messages-page .chat-msg.self .chat-bubble,
.messages-page .state-action {
  background: #195d92;
  color: #fff;
}
.messages-page .chat-input :deep(.el-textarea__inner) {
  background: var(--surface-1);
  color: var(--text-primary);
}
:global(.messages-new-chat-dialog .el-form-item__label) {
  font-size: 0.75rem !important;
  height: auto;
  line-height: 1.5;
}
:global(.messages-new-chat-dialog .el-button) {
  font-size: 0.875rem;
  height: auto;
  min-height: 44px;
  white-space: normal;
  line-height: 1.5;
}
@media (prefers-reduced-motion: reduce) {
  .messages-page *,
  .messages-page *::before,
  .messages-page *::after {
    transition: none !important;
    animation: none !important;
    transform: none !important;
  }
}
.messages-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.messages-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 24px 32px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--color-surface);
}
.hero-eyebrow {
  display: block;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
  color: var(--primary);
  margin-bottom: 6px;
}
.hero-title {
  margin: 0;
  font-size: 1.7rem;
  color: var(--color-text);
}
.hero-sub {
  margin: 4px 0 0;
  color: var(--color-text-secondary);
  font-size: 0.9rem;
}

.message-metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(96px, 1fr));
  gap: 12px;
  min-width: 216px;
}

.message-metric {
  display: grid;
  gap: 4px;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.message-metric span {
  display: block;
  padding: 0;
  background: transparent;
  border-radius: 0;
  color: var(--text-primary);
  font-size: 1.25rem;
  font-weight: 700;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.message-metric small {
  display: block;
  margin-top: 0;
  padding: 0;
  background: transparent;
  border-radius: 0;
  color: var(--text-secondary);
  font-size: 0.75rem;
}

.messages-layout {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 16px;
  min-height: 440px;
}

.conversations-panel {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 0;
}
.conv-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.conv-header h3 {
  margin: 0;
  font-size: 0.9375rem;
}
.new-chat-btn {
  border: var(--glass-border);
  background: rgba(248, 250, 252, 0.9);
  color: var(--color-primary);
  padding: 4px 12px;
  border-radius: 10px;
  font-size: 0.8125rem;
  cursor: pointer;
}

.conv-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.conv-list li {
  margin: 0;
}
.conv-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  border: 0;
  border-radius: 14px;
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    background 0.2s,
    transform 0.2s;
}
.conv-item:hover,
.conv-item:focus-visible,
.conv-item.active {
  background: rgba(var(--color-primary-rgb), 0.08);
  outline: 2px solid transparent;
}
.conv-item:hover,
.conv-item:focus-visible {
  transform: translateX(2px);
}
.conv-avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: var(--gradient-primary);
  color: #fff;
  display: grid;
  place-items: center;
  font-weight: 700;
  flex-shrink: 0;
}
.conv-info {
  flex: 1;
  min-width: 0;
}
.conv-name {
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--color-text);
}
.conv-preview {
  font-size: 0.75rem;
  color: var(--color-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.unread-badge {
  background: var(--gradient-primary);
  color: #fff;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
  padding: 2px 8px;
  flex-shrink: 0;
}

.chat-panel {
  padding: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.chat-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--color-text-muted);
  padding: 40px;
}
.chat-header {
  padding: 16px 20px;
  border-bottom: 1px solid rgba(148, 163, 184, 0.15);
}
.chat-peer-name {
  font-size: 1rem;
  font-weight: 700;
  color: var(--color-text);
}
.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 300px;
  max-height: 400px;
}

.chat-msg {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.chat-msg.self {
  align-items: flex-end;
}
.chat-msg.other {
  align-items: flex-start;
}
.chat-bubble {
  max-width: 70%;
  padding: 8px 16px;
  border-radius: 14px;
  font-size: 0.875rem;
  line-height: 1.6;
  word-break: break-word;
}
.chat-msg.self .chat-bubble {
  background: var(--gradient-primary);
  color: #fff;
  border-bottom-right-radius: 4px;
}
.chat-msg.other .chat-bubble {
  background: rgba(248, 250, 252, 0.96);
  border: var(--glass-border);
  border-bottom-left-radius: 4px;
}
.chat-time {
  font-size: 0.75rem;
  color: var(--color-text-muted);
}

.chat-input-area {
  display: flex;
  gap: 12px;
  padding: 16px 20px;
  border-top: 1px solid var(--border-subtle);
}
.chat-input {
  flex: 1;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  padding: 8px 12px;
  background: var(--surface-2);
  color: var(--text-primary);
  font-size: 0.875rem;
  resize: none;
  outline: 2px solid transparent;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast);
}
.chat-input:focus {
  border-color: var(--color-primary);
  background: var(--surface-elevated);
  box-shadow: var(--focus-ring);
}
.send-btn {
  min-height: 40px;
  padding: 0 20px;
  border: 1px solid var(--color-primary);
  border-radius: var(--radius-md);
  background: var(--color-primary);
  color: var(--text-inverse);
  font-weight: 600;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    opacity var(--transition-fast),
    transform 120ms var(--ease-standard);
  flex-shrink: 0;
}
.send-btn:hover:not(:disabled) {
  background: var(--color-primary-hover);
}
.send-btn:active:not(:disabled) {
  transform: scale(0.96);
}
.send-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.state-tip {
  padding: 16px;
  color: var(--color-text-muted);
  text-align: center;
  font-size: 0.875rem;
}

.state-panel {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 28px 20px;
  color: var(--color-text-secondary);
  text-align: center;
}

.state-panel strong {
  color: var(--color-text-primary);
  font-size: 0.875rem;
}

.state-panel p {
  max-width: 28ch;
  margin: 0;
  color: var(--color-text-muted);
  font-size: 0.8125rem;
  line-height: 1.5;
}

.state-panel--error strong {
  color: var(--color-danger, #b42318);
}

.state-action,
.state-link {
  min-height: 44px;
  border: 0;
  border-radius: 10px;
  cursor: pointer;
  font: inherit;
  font-weight: 650;
}

.state-action {
  padding: 0 16px;
  background: var(--color-primary);
  color: var(--color-on-primary, #fff);
}

.state-inline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  font-size: 0.8125rem;
}

.state-inline--error {
  background: color-mix(in srgb, var(--color-danger, #b42318) 10%, transparent);
  color: var(--color-danger, #b42318);
}

.state-link {
  min-height: 36px;
  padding: 0 10px;
  background: transparent;
  color: inherit;
  text-decoration: underline;
  text-underline-offset: 3px;
}

@media (prefers-reduced-motion: reduce) {
  .state-action,
  .state-link {
    transition: none;
  }
}

@media (max-width: 768px) {
  .messages-layout {
    grid-template-columns: 1fr;
  }
  .messages-hero {
    align-items: flex-start;
    flex-direction: column;
    padding: 20px;
  }
  .message-metrics {
    width: 100%;
  }
}

/* ——— Dark mode ——— */
[data-theme="dark"] .messages-page {
  background: var(--color-bg-base, #0f172a);
}
[data-theme="dark"] .messages-hero {
  background: var(--color-bg-surface, #1e293b);
  border-color: rgba(148, 163, 184, 0.16);
}
[data-theme="dark"] .conversations-panel,
[data-theme="dark"] .chat-panel {
  background: var(--color-bg-surface, #1e293b);
  border-color: rgba(148, 163, 184, 0.12);
}
[data-theme="dark"] .new-chat-btn {
  background: rgba(30, 41, 59, 0.9);
  border-color: rgba(148, 163, 184, 0.18);
  color: #93c5fd;
}
[data-theme="dark"] .conv-item:hover,
[data-theme="dark"] .conv-item.active {
  background: rgba(59, 130, 246, 0.1);
}
[data-theme="dark"] .chat-header {
  border-color: rgba(148, 163, 184, 0.1);
}
[data-theme="dark"] .chat-input-area {
  border-color: rgba(148, 163, 184, 0.1);
}
[data-theme="dark"] .chat-input {
  background: rgba(15, 23, 42, 0.8);
  border-color: rgba(148, 163, 184, 0.18);
  color: #f1f5f9;
}
[data-theme="dark"] .chat-input:focus {
  border-color: #3b82f6;
  background: rgba(15, 23, 42, 0.95);
}
[data-theme="dark"] .chat-msg.other .chat-bubble {
  background: rgba(30, 41, 59, 0.9);
  border-color: rgba(148, 163, 184, 0.14);
  color: #f1f5f9;
}
.contact-pick-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 180px;
  overflow-y: auto;
  margin-top: 8px;
}

.contact-pick-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--color-border, #dce3ed);
  background: var(--color-bg-surface, #fff);
  color: var(--color-text, #0f172a);
  font-size: 13px;
  cursor: pointer;
  text-align: left;
}

.contact-pick-item.active,
.contact-pick-item:hover {
  border-color: var(--color-primary, #1c5a8f);
  background: rgba(28, 90, 143, 0.08);
}

.contact-list-hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--color-text-secondary, #64748b);
}
</style>
