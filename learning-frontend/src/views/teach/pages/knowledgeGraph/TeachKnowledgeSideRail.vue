<template>
    <aside class="graph-side-rail">
      <section class="node-detail-card">
        <div class="side-card-header">
          <span class="qa-kicker">{{
            t("teach.knowledgeGraphPage.detail.kicker")
          }}</span>
          <h3>{{ t("teach.knowledgeGraphPage.detail.title") }}</h3>
        </div>
        <div v-if="selectedNode" class="node-detail-body">
          <div class="node-detail-title">
            <strong>{{ selectedNode.name }}</strong>
            <el-tag :type="getTypeTagType(selectedNode.type)" size="small">
              {{
                selectedNode.type ||
                t("teach.knowledgeGraphPage.detail.unknownType")
              }}
            </el-tag>
          </div>
          <p class="node-detail-desc">
            {{
              selectedNode.description ||
              t("teach.knowledgeGraphPage.detail.emptyDescription")
            }}
          </p>
          <div class="node-source-grid">
            <span>{{ t("teach.knowledgeGraphPage.detail.section") }}</span>
            <strong>{{ resolvedSectionLabel }}</strong>
            <span>{{ t("teach.knowledgeGraphPage.detail.resource") }}</span>
            <strong>{{ resolvedResourceLabel }}</strong>
          </div>
          <div v-if="selectedNodeRelations.length" class="node-relations">
            <span class="node-relations__label">{{
              t("teach.knowledgeGraphPage.detail.relations")
            }}</span>
            <div
              v-for="item in selectedNodeRelations"
              :key="`${item.label}-${item.name}`"
              class="node-relation"
            >
              <span>{{
                item.label || t("teach.knowledgeGraphPage.detail.relation")
              }}</span>
              <strong>{{ item.name }}</strong>
            </div>
          </div>
        </div>
        <div v-else class="node-detail-empty">
          <Ticket :size="22" />
          <p>{{ t("teach.knowledgeGraphPage.detail.empty") }}</p>
        </div>
      </section>

      <section class="qa-card">
        <div class="qa-header">
          <span class="qa-kicker">{{
            t("teach.knowledgeGraphPage.qa.kicker")
          }}</span>
          <h3>{{ t("teach.knowledgeGraphPage.qa.title") }}</h3>
        </div>
        <div class="qa-chat">
          <div ref="qaHistoryRef" class="qa-history">
            <div
              v-for="(msg, idx) in qaHistory"
              :key="`qa-${idx}-${msg.role}`"
              class="qa-message"
              :class="msg.role"
            >
              <div class="qa-bubble">
                <template v-if="msg.role === 'answer' && msg.entities?.length">
                  <p>{{ msg.text }}</p>
                  <div class="qa-entities">
                    <button
                      v-for="e in msg.entities"
                      :key="e.id"
                      type="button"
                      class="qa-entity-tag"
                      @click="focusNode(e.id)"
                    >
                      {{ e.name }}
                    </button>
                  </div>
                </template>
                <template v-else>{{ msg.text }}</template>
              </div>
            </div>
            <div v-if="qaAsking" class="qa-message answer">
              <div class="qa-bubble qa-bubble--typing">
                {{ t("teach.knowledgeGraphPage.qa.thinking") }}
              </div>
            </div>
          </div>
          <div class="qa-input-row">
            <el-input
              v-model="qaInput"
              :placeholder="t('teach.knowledgeGraphPage.qa.placeholder')"
              :disabled="!selectedCourseId || qaAsking"
              :aria-label="t('teach.knowledgeGraphPage.qa.placeholder')"
              @keydown.enter.exact.prevent="askQuestion"
            />
            <el-button
              type="primary"
              :loading="qaAsking"
              :disabled="!selectedCourseId || !qaInput.trim()"
              @click="askQuestion"
            >
              {{ t("teach.knowledgeGraphPage.qa.ask") }}
            </el-button>
            <el-button v-if="qaAsking" @click="stopQa">{{
              t("teach.knowledgeGraphPage.contract.stop")
            }}</el-button>
          </div>
          <p v-if="!selectedCourseId" class="qa-hint">
            {{ t("teach.knowledgeGraphPage.qa.selectCourseHint") }}
          </p>
        </div>
      </section>
    </aside>
</template>

<script setup>
import { inject } from "vue";
import { ref, onMounted, onUnmounted, watch, nextTick, computed } from "vue";
import {
  Share2,
  Search,
  Plus,
  Loader2,
  LayoutDashboard,
  FilePlus,
  Ticket,
} from "lucide-vue-next";
import { TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY } from "./useTeachKnowledgeGraph";

const ctx = inject(TEACHKNOWLEDGEGRAPHPAGE_CONTEXT_KEY);
const {
  t, loading, selectedCourseId, qaInput, qaAsking, qaHistory, qaHistoryRef,
  selectedNode, selectedNodeRelations, getTypeTagType, stopQa, askQuestion,
  sectionOptions, resourceOptions, getResourceLabel, focusNode,
} = ctx;

const resolvedSectionLabel = computed(() => {
  const sid = selectedNode.value?.sectionId;
  if (!sid) return t("teach.knowledgeGraphPage.detail.unbound");
  const match = (sectionOptions.value || []).find(
    (item) => String(item?.id) === String(sid),
  );
  return match?.title || String(sid);
});

const resolvedResourceLabel = computed(() => {
  const rid = selectedNode.value?.resourceId;
  if (!rid) return t("teach.knowledgeGraphPage.detail.unbound");
  const match = (resourceOptions.value || []).find(
    (item) => String(item?.id) === String(rid),
  );
  return match ? getResourceLabel(match) : String(rid);
});
</script>

<style scoped src="./TeachKnowledgeGraphPage.part1.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part2.scoped.css"></style>
<style scoped src="./TeachKnowledgeGraphPage.part3.scoped.css"></style>
