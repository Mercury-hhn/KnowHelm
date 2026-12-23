<template>
      <section class="roster-grid">
        <div class="priority-grid">
          <article class="panel-card panel-card--risk">
            <header class="panel-head">
              <div>
                <h2>{{ t("teachAnalyticsDashboard.roster.risk.title") }}</h2>
                <p>
                  {{ t("teachAnalyticsDashboard.roster.risk.description") }}
                </p>
              </div>
            </header>

            <div v-if="!sourceKnown.report" class="empty-state" role="status">
              {{ t("teachAnalyticsDashboard.contract.unavailable") }}
            </div>
            <div v-else-if="riskRows.length" class="roster-list">
              <article
                v-for="row in riskRows"
                :key="row.name"
                class="roster-item"
              >
                <div class="roster-item__head">
                  <strong>{{ row.name }}</strong>
                  <span class="roster-status roster-status--risk">{{
                    t("teachAnalyticsDashboard.roster.risk.tag")
                  }}</span>
                </div>
                <span class="roster-meta">
                  {{ row.studyHours }} ·
                  {{
                    t("teachAnalyticsDashboard.roster.risk.lastActive", {
                      value: row.lastActive,
                    })
                  }}
                </span>
                <div v-if="known(row.progress)" class="roster-progress">
                  <div class="roster-progress__track">
                    <span :style="{ width: `${row.progress}%` }"></span>
                  </div>
                  <small>{{ row.progress }}%</small>
                </div>
              </article>
            </div>
            <div v-else class="empty-state">
              {{ t("teachAnalyticsDashboard.roster.risk.empty") }}
            </div>
          </article>

          <article class="panel-card panel-card--sections">
            <header class="panel-head">
              <div>
                <h2>
                  {{ t("teachAnalyticsDashboard.roster.sections.title") }}
                </h2>
                <p>
                  {{ t("teachAnalyticsDashboard.roster.sections.description") }}
                </p>
              </div>
            </header>

            <div v-if="!sourceKnown.sections" class="empty-state" role="status">
              {{ t("teachAnalyticsDashboard.contract.unavailable") }}
            </div>
            <div v-else-if="difficultSections.length" class="section-list">
              <article
                v-for="item in difficultSections"
                :key="item.sectionName"
                class="section-item"
              >
                <div class="section-item__head">
                  <strong>{{ item.sectionName }}</strong>
                  <span>{{ difficultyLabel(item.difficulty) }}</span>
                </div>
                <div class="section-item__meter">
                  <span
                    :style="{ width: `${difficultyPercent(item.difficulty)}%` }"
                  ></span>
                </div>
                <small>{{
                  t("teachAnalyticsDashboard.roster.sections.difficulty", {
                    value: known(item.difficulty)
                      ? item.difficulty.toFixed(1)
                      : "—",
                  })
                }}</small>
              </article>
            </div>
            <div v-else class="empty-state">
              {{ t("teachAnalyticsDashboard.roster.sections.empty") }}
            </div>
          </article>
        </div>

        <article class="panel-card panel-card--copilot">
          <header class="panel-head">
            <div>
              <h2>{{ t("teachAnalyticsDashboard.copilot.title") }}</h2>
              <p>{{ t("teachAnalyticsDashboard.copilot.description") }}</p>
            </div>
          </header>

          <div v-if="copilotItems.length" class="copilot-list">
            <article
              v-for="item in copilotItems"
              :key="item.userId"
              class="copilot-item"
            >
              <div class="copilot-item__head">
                <div>
                  <strong>{{ item.nickname }}</strong>
                  <span class="copilot-item__course">{{
                    item.courseTitle
                  }}</span>
                </div>
                <span class="roster-status roster-status--risk">{{
                  t("teachAnalyticsDashboard.copilot.tag")
                }}</span>
              </div>
              <div class="copilot-block">
                <span class="copilot-block__label">{{
                  t("teachAnalyticsDashboard.copilot.reasons")
                }}</span>
                <ul class="copilot-chip-list">
                  <li
                    v-for="reason in item.riskReasons"
                    :key="reason"
                    class="copilot-chip"
                  >
                    {{ reason }}
                  </li>
                </ul>
              </div>
              <div v-if="item.weakPoints?.length" class="copilot-block">
                <span class="copilot-block__label">{{
                  t("teachAnalyticsDashboard.copilot.weakPoints")
                }}</span>
                <ul class="copilot-chip-list">
                  <li
                    v-for="point in item.weakPoints"
                    :key="point"
                    class="copilot-chip copilot-chip--soft"
                  >
                    {{ point }}
                  </li>
                </ul>
              </div>
              <div class="copilot-block">
                <span class="copilot-block__label">{{
                  t("teachAnalyticsDashboard.copilot.actions")
                }}</span>
                <ul class="copilot-action-list">
                  <li v-for="action in item.actions" :key="action">
                    {{ action }}
                  </li>
                </ul>
              </div>
              <div class="copilot-message">
                <span class="copilot-block__label">{{
                  t("teachAnalyticsDashboard.copilot.messageTemplate")
                }}</span>
                <p>{{ item.messageTemplate }}</p>
              </div>
              <div v-if="item.evidence?.length" class="copilot-evidence">
                <span class="copilot-block__label">{{
                  t("teachAnalyticsDashboard.copilot.evidence")
                }}</span>
                <div class="copilot-evidence__list">
                  <button
                    v-for="evidence in item.evidence"
                    :key="`${evidence.type || 'evidence'}-${evidence.sourceId || evidence.title}`"
                    type="button"
                    class="copilot-evidence__item"
                    @click="openEvidence(evidence)"
                  >
                    <strong>{{ evidence.title || evidence.source }}</strong>
                    <small>{{
                      evidence.snippet ||
                      t("teachAnalyticsDashboard.copilot.evidenceFallback")
                    }}</small>
                  </button>
                </div>
              </div>
            </article>
          </div>
          <div
            v-else-if="!sourceKnown.copilot"
            class="empty-state"
            role="status"
          >
            {{ t("teachAnalyticsDashboard.contract.unavailable") }}
          </div>
          <div v-else class="empty-state">
            {{ t("teachAnalyticsDashboard.copilot.empty") }}
          </div>
        </article>
      </section>
</template>

<script setup>
import { inject } from "vue";
import { TEACHANALYTICSDASHBOARD_CONTEXT_KEY } from "./useTeachAnalyticsDashboard";

const ctx = inject(TEACHANALYTICSDASHBOARD_CONTEXT_KEY);
const {
  t, known, sourceKnown, copilotItems, riskRows, difficultSections, openEvidence,
  difficultyLabel, difficultyPercent,
} = ctx;
</script>

<style scoped src="./TeachAnalyticsDashboard.part1.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part2.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part3.scoped.css"></style>
