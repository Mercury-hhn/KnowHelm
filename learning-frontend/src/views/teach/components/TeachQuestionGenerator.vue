<template>
  <div class="question-generator">
    <section class="studio-hero">
      <div class="hero-copy">
        <h1>{{ t("teach.questionGenerator.workspace.title") }}</h1>
        <p>{{ t("teach.questionGenerator.workspace.subtitle") }}</p>
      </div>
      <div
        class="hero-metrics"
        :aria-label="t('teach.questionGenerator.workspace.statusAria')"
      >
        <div class="metric-card">
          <span>{{ t("teach.questionGenerator.workspace.scopeLabel") }}</span>
          <strong>{{
            sectionsLoading || sectionsError ? "—" : sections.length
          }}</strong>
        </div>
      </div>
    </section>

    <p v-if="sectionsLoading" role="status">{{ t("common.loading") }}</p>
    <div
      v-else-if="sectionsError || coursesError"
      class="scope-error"
      role="alert"
    >
      <p>{{ t("teach.questionGenerator.contract.scopeFailed") }}</p>
      <el-button
        @click="
          loadSections();
          loadCourses();
        "
        >{{ t("common.retry") }}</el-button
      >
    </div>
    <div v-if="generationError" role="alert" class="scope-error">
      {{ generationError }}
    </div>
    <el-button
      v-if="generating || mimicking"
      class="stop-generation"
      @click="stopGeneration"
      >{{ t("teach.questionGenerator.contract.stop") }}</el-button
    >
    <div class="studio-grid">
      <main class="config-panel">
        <div
          class="mode-tabs"
          role="tablist"
          :aria-label="t('teach.questionGenerator.workspace.modeLabel')"
        >
          <button
            type="button"
            role="tab"
            :aria-selected="activeTab === 'generate'"
            class="mode-tab"
            :class="{ 'is-active': activeTab === 'generate' }"
            :disabled="busy || uncertainDraft"
            @click="activeTab = 'generate'"
          >
            <Sparkles :size="16" />
            <span>{{
              t("teach.questionGenerator.workspace.generateModeTitle")
            }}</span>
          </button>
          <button
            type="button"
            role="tab"
            :aria-selected="activeTab === 'mimic'"
            class="mode-tab"
            :class="{ 'is-active': activeTab === 'mimic' }"
            :disabled="busy || uncertainDraft"
            @click="activeTab = 'mimic'"
          >
            <FileText :size="16" />
            <span>{{
              t("teach.questionGenerator.workspace.mimicModeTitle")
            }}</span>
          </button>
        </div>

        <el-form
          v-if="activeTab === 'generate'"
          label-position="top"
          class="generator-form"
          :disabled="busy || uncertainDraft"
        >
          <el-form-item
            :label="t('teach.questionGenerator.fields.section')"
            class="form-field form-field--wide form-field--section"
          >
            <el-select
              v-model="sectionId"
              :placeholder="
                t('teach.questionGenerator.fields.sectionPlaceholder')
              "
              class="section-select"
              fit-input-width
              popper-class="question-scope-popper"
              filterable
            >
              <el-option
                v-for="s in sections"
                :key="s.id"
                :label="s.title"
                :value="s.id"
              />
            </el-select>
            <p class="scope-note">
              {{ t("teach.questionGenerator.contract.scopeLimit") }}
            </p>
          </el-form-item>
          <div class="form-inline-pair">
            <el-form-item
              :label="t('teach.questionGenerator.fields.count')"
              class="form-field form-field--count"
            >
              <el-input-number
                v-model="questionCount"
                :aria-label="t('teach.questionGenerator.fields.count')"
                :min="1"
                :max="20"
                class="count-input"
              />
            </el-form-item>
            <el-form-item
              :label="t('teach.questionGenerator.fields.difficulty')"
              class="form-field form-field--difficulty"
            >
              <el-radio-group v-model="difficulty" class="segmented-control">
                <el-radio-button value="easy">{{
                  t("teach.questionGenerator.difficulty.easy")
                }}</el-radio-button>
                <el-radio-button value="medium">{{
                  t("teach.questionGenerator.difficulty.medium")
                }}</el-radio-button>
                <el-radio-button value="hard">{{
                  t("teach.questionGenerator.difficulty.hard")
                }}</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </div>
          <el-form-item
            :label="t('teach.questionGenerator.fields.types')"
            class="form-field form-field--wide"
          >
            <el-checkbox-group v-model="questionTypes" class="choice-group">
              <el-checkbox-button value="choice">{{
                t("teach.questionGenerator.types.choice")
              }}</el-checkbox-button>
              <el-checkbox-button value="truefalse">{{
                t("teach.questionGenerator.types.truefalse")
              }}</el-checkbox-button>
              <el-checkbox-button value="blank">{{
                t("teach.questionGenerator.types.blank")
              }}</el-checkbox-button>
              <el-checkbox-button value="short">{{
                t("teach.questionGenerator.types.short")
              }}</el-checkbox-button>
            </el-checkbox-group>
          </el-form-item>
          <div class="switch-list form-field--wide">
            <button
              type="button"
              class="validate-switch"
              :class="{ 'is-on': autoValidate }"
              role="switch"
              :disabled="busy || uncertainDraft"
              :aria-checked="autoValidate"
              @click="autoValidate = !autoValidate"
            >
              <span class="validate-switch__label">
                <ShieldCheck :size="16" />
                <span>{{
                  t("teach.questionGenerator.fields.autoValidate")
                }}</span>
              </span>
              <span class="switch-track" aria-hidden="true">
                <span class="switch-thumb" />
              </span>
            </button>
            <button
              type="button"
              class="validate-switch"
              :class="{ 'is-on': includeFigures }"
              role="switch"
              :disabled="busy || uncertainDraft"
              :aria-checked="includeFigures"
              @click="includeFigures = !includeFigures"
            >
              <span class="validate-switch__label">
                <ImageIcon :size="16" />
                <span>{{
                  t("teach.questionGenerator.fields.includeFigures")
                }}</span>
              </span>
              <span class="switch-track" aria-hidden="true">
                <span class="switch-thumb" />
              </span>
            </button>
          </div>
          <div class="form-footer">
            <el-button
              class="primary-action"
              type="primary"
              :loading="generating"
              :disabled="busy || uncertainDraft"
              @click="generate"
            >
              <Wand2 :size="16" />
              {{ t("teach.questionGenerator.actions.generate") }}
            </el-button>
          </div>
        </el-form>

        <div v-else class="mimic-workspace">
          <div class="upload-area">
            <el-upload
              ref="uploadRef"
              :auto-upload="false"
              :show-file-list="true"
              :limit="1"
              accept=".pdf"
              :on-change="handleFileChange"
              :disabled="busy || uncertainDraft"
            >
              <template #trigger>
                <div class="upload-trigger">
                  <Upload :size="20" />
                  <p>{{ t("teach.questionGenerator.workspace.uploadCta") }}</p>
                  <span>{{ t("teach.questionGenerator.upload.hint") }}</span>
                </div>
              </template>
            </el-upload>
          </div>
          <el-form
            label-position="top"
            class="generator-form mimic-form"
            :disabled="busy || uncertainDraft"
          >
            <el-form-item
              :label="t('teach.questionGenerator.fields.mimicCount')"
              class="form-field form-field--wide"
            >
              <el-input-number
                v-model="mimicCount"
                :aria-label="t('teach.questionGenerator.fields.mimicCount')"
                :min="1"
                :max="20"
                controls-position="right"
                class="count-input"
              />
            </el-form-item>
            <div class="form-footer">
              <span class="footer-hint">
                {{
                  selectedFile
                    ? t(
                        "teach.questionGenerator.workspace.selectedFileWithName",
                        { name: selectedFile.name },
                      )
                    : t("teach.questionGenerator.upload.hint")
                }}
              </span>
              <el-button
                class="primary-action"
                type="primary"
                :loading="mimicking"
                :disabled="!selectedFile || busy"
                @click="mimicExam"
              >
                <FileText :size="16" />
                {{ t("teach.questionGenerator.actions.mimic") }}
              </el-button>
            </div>
          </el-form>
        </div>
      </main>

      <TeachQuestionReviewPanel />
    </div>
  </div>
</template>

<script setup>
import { provide } from "vue";
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import {
  CheckCircle2,
  ClipboardCheck,
  FileText,
  Image as ImageIcon,
  ShieldCheck,
  Sparkles,
  Upload,
  Wand2,
} from "lucide-vue-next";
import TeachQuestionReviewPanel from "./questionGenerator/TeachQuestionReviewPanel.vue";
import { useTeachQuestionGenerator, TEACHQUESTIONGENERATOR_CONTEXT_KEY } from "./questionGenerator/useTeachQuestionGenerator";

const ctx = useTeachQuestionGenerator();
provide(TEACHQUESTIONGENERATOR_CONTEXT_KEY, ctx);
const {
  activeTab, sections, sectionId, questionCount, questionTypes, difficulty,
  autoValidate, includeFigures, generating, questions, stats, selectedFile, mimicCount, mimicking,
  quizEvidence, t, router, auth, accountEpoch, scopeEpoch, generationEpoch,
  generationController, sectionsLoading, sectionsError, generationError,
  uncertainDraft, checkingDraft, draftChecked, pendingDraft, authorized, current,
  courses, coursesError, draftCourseId, draftTitle, draftDuration, draftError,
  savingDraft, savedDraft, sourceSection, unverifiedGeneration, busy, disposed,
  protectUnload, stopGeneration, resetDraft, loadCourses, openSavedDraft, parseJson,
  matchesDraft, checkDraft, discardUncertainDraft, saveDraft, selectedSectionTitle,
  selectedTypesLabel, autoValidateLabel, qualityChecks, getTypeTagType, getTypeLabel,
  getDifficultyLabel, formatAnswer, questionEvidence, normalizeQuestion,
  normalizeQuestions, formatPassRate, getReviewStateLabel, getReviewStateClass,
  generate, handleFileChange, mimicExam, openEvidence, validateSingle, loadSections,
  resetAccount,
} = ctx;
</script>

<style scoped src="./questionGenerator/TeachQuestionGenerator.part1.scoped.css"></style>

<style scoped src="./questionGenerator/TeachQuestionGenerator.part2.scoped.css"></style>

<style scoped src="./questionGenerator/TeachQuestionGenerator.part3.scoped.css"></style>

<style scoped src="./questionGenerator/TeachQuestionGenerator.part4.scoped.css"></style>
