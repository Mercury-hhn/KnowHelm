<template>
    <section class="review-panel" :class="{ 'is-empty': !questions.length }">
      <div class="results-header">
        <div>
          <h2>{{ t("teach.questionGenerator.results.title") }}</h2>
        </div>
        <div v-if="stats" class="results-stats">
          <el-tag type="success">{{
            t("teach.questionGenerator.results.generated", {
              generated: stats.generated,
              requested: stats.requested,
            })
          }}</el-tag>
          <el-tag v-if="stats.validated" type="info">{{
            t("teach.questionGenerator.results.validated", {
              rate: stats.passRate,
            })
          }}</el-tag>
          <el-tag type="warning">{{
            t("teach.questionGenerator.results.duration", {
              duration: stats.durationMs,
            })
          }}</el-tag>
        </div>
      </div>
      <div v-if="!questions.length" class="empty-review">
        <div class="empty-review__hero">
          <div class="empty-review__icon">
            <ClipboardCheck :size="24" />
          </div>
          <div class="empty-review__copy">
            <strong>{{
              t("teach.questionGenerator.workspace.outputEmptyTitle")
            }}</strong>
            <span>{{
              t("teach.questionGenerator.workspace.outputEmptyDesc")
            }}</span>
          </div>
        </div>

        <div class="review-plan-strip">
          <div class="review-plan-item">
            <span>{{
              t("teach.questionGenerator.workspace.selectedSection")
            }}</span>
            <strong>{{ selectedSectionTitle }}</strong>
          </div>
          <div class="review-plan-item">
            <span>{{
              t("teach.questionGenerator.workspace.questionPlan")
            }}</span>
            <strong
              >{{ questionCount }} · {{ selectedTypesLabel }} ·
              {{ getDifficultyLabel(difficulty) }}</strong
            >
          </div>
        </div>

        <div v-if="sections?.length" class="review-section-pool">
          <div class="review-section-pool__head">
            <h3>
              {{
                t("admin.questionStudio.manager.reviewPanel.sectionPoolTitle")
              }}
            </h3>
            <p>
              {{
                t("admin.questionStudio.manager.reviewPanel.sectionPoolHint")
              }}
            </p>
          </div>
          <div class="section-pool-grid">
            <button
              v-for="sec in sections.slice(0, 6)"
              :key="sec.id"
              type="button"
              class="section-pool-item"
              :class="{ 'is-selected': sectionId === sec.id }"
              @click="
                sectionId = sec.id;
                activeTab = 'generate';
              "
            >
              <strong>{{ sec.title }}</strong>
              <span>#{{ sec.id }}</span>
            </button>
          </div>
        </div>

        <ol class="review-workflow">
          <li>{{ t("teach.questionGenerator.workspace.workflowStep1") }}</li>
          <li>{{ t("teach.questionGenerator.workspace.workflowStep2") }}</li>
          <li>{{ t("teach.questionGenerator.workspace.workflowStep3") }}</li>
        </ol>
      </div>
      <template v-else>
        <section
          class="draft-handoff"
          :aria-label="t('teach.questionGenerator.draft.title')"
        >
          <div class="draft-handoff__heading">
            <div>
              <h4>{{ t("teach.questionGenerator.draft.title") }}</h4>
              <p>{{ t("teach.questionGenerator.draft.hint") }}</p>
            </div>
            <el-button v-if="savedDraft" type="primary" @click="openSavedDraft">
              {{ t("teach.questionGenerator.draft.open") }}
            </el-button>
          </div>
          <p v-if="savedDraft" class="draft-handoff__saved" role="status">
            {{
              t("teach.questionGenerator.draft.saved", {
                title: savedDraft.title,
              })
            }}
          </p>
          <p
            v-if="unverifiedGeneration"
            class="draft-handoff__error"
            role="status"
          >
            {{ t("teach.questionGenerator.draft.previewOnly") }}
          </p>
          <el-form
            v-if="!savedDraft"
            label-position="top"
            :disabled="busy || uncertainDraft"
            class="draft-handoff__form"
          >
            <el-form-item
              :label="t('teach.questionGenerator.draft.course')"
              required
            >
              <el-select
                v-model="draftCourseId"
                :placeholder="t('teach.questionGenerator.draft.selectCourse')"
                fit-input-width
                popper-class="question-scope-popper"
              >
                <el-option
                  v-for="course in courses"
                  :key="course.id"
                  :label="course.title"
                  :value="course.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item
              :label="t('teach.questionGenerator.draft.name')"
              required
            >
              <el-input
                v-model="draftTitle"
                maxlength="255"
                :placeholder="
                  t('teach.questionGenerator.draft.namePlaceholder')
                "
              />
            </el-form-item>
            <el-form-item
              :label="t('teach.questionGenerator.draft.duration')"
              required
            >
              <el-input-number
                v-model="draftDuration"
                :min="1"
                :max="1440"
                :aria-label="t('teach.questionGenerator.draft.duration')"
              />
            </el-form-item>
            <el-button
              type="primary"
              :loading="savingDraft"
              :disabled="
                busy ||
                uncertainDraft ||
                checkingDraft ||
                !courses.length ||
                unverifiedGeneration
              "
              @click="saveDraft"
            >
              {{ t("teach.questionGenerator.draft.save") }}
            </el-button>
          </el-form>
          <div v-if="uncertainDraft" class="draft-recovery" role="status">
            <p>{{ t("teach.questionGenerator.contract.unknownSave") }}</p>
            <el-button
              :disabled="checkingDraft || savingDraft"
              @click="checkDraft"
              >{{ t("common.refresh") }}</el-button
            >
            <el-button
              v-if="draftChecked"
              :disabled="checkingDraft || savingDraft"
              @click="discardUncertainDraft"
              >{{
                t("teach.questionGenerator.contract.checkedDiscard")
              }}</el-button
            >
          </div>
          <p v-if="draftError" class="draft-handoff__error" role="alert">
            {{ draftError }}
          </p>
          <el-button
            v-if="coursesError"
            :disabled="busy || uncertainDraft"
            @click="loadCourses"
          >
            {{ t("common.retry") }}
          </el-button>
        </section>
        <EvidenceCards
          v-if="quizEvidence.length"
          :items="quizEvidence"
          :title="t('teach.questionGenerator.results.evidenceTitle')"
          :fallback-title="
            t('teach.questionGenerator.results.evidenceFallbackTitle')
          "
          :fallback-snippet="
            t('teach.questionGenerator.results.evidenceFallbackSnippet')
          "
          :invalid-label="t('teach.questionGenerator.results.evidenceInvalid')"
          :show-empty="false"
          @open="openEvidence"
        />
        <div v-for="(q, i) in questions" :key="i" class="question-item">
          <div class="question-header">
            <span class="q-num">{{ i + 1 }}</span>
            <el-tag size="small" :type="getTypeTagType(q.type)">{{
              getTypeLabel(q.type)
            }}</el-tag>
            <el-tag v-if="q.difficulty" size="small">{{
              getDifficultyLabel(q.difficulty)
            }}</el-tag>
          </div>
          <div class="q-content">
            <p class="q-text">{{ q.text || q.question }}</p>
            <div v-if="q.figureUrl" class="q-figure-preview">
              <ProtectedFigureThumb
                :src="q.figureUrl"
                :caption="q.figureCaption"
                :page-number="q.figurePage"
              />
            </div>
            <div v-if="q.options" class="q-options">
              <div
                v-for="(opt, oi) in q.options"
                :key="oi"
                class="option-item"
                :class="{ correct: q.answer === oi || q.answer === opt }"
              >
                {{ String.fromCharCode(65 + oi) }}. {{ opt }}
              </div>
            </div>
            <EvidenceCards
              :items="questionEvidence(q)"
              :title="t('teach.questionGenerator.results.evidenceTitle')"
              :fallback-title="
                t('teach.questionGenerator.results.evidenceFallbackTitle')
              "
              :fallback-snippet="
                t('teach.questionGenerator.results.evidenceFallbackSnippet')
              "
              :invalid-label="
                t('teach.questionGenerator.results.evidenceInvalid')
              "
              :empty-title="
                t('teach.questionGenerator.results.evidenceEmptyTitle')
              "
              :empty-description="
                t('teach.questionGenerator.results.evidenceEmpty')
              "
              variant="compact"
              @open="openEvidence"
            />
            <div class="question-trust">
              <div class="question-trust__status">
                <span>{{
                  t("teach.questionGenerator.results.reviewState")
                }}</span>
                <strong :class="getReviewStateClass(q)">{{
                  getReviewStateLabel(q)
                }}</strong>
              </div>
              <p v-if="q.validationNote" class="question-trust__note">
                {{ q.validationNote }}
              </p>
            </div>
            <div class="q-answer">
              <strong>{{ t("teach.questionGenerator.results.answer") }}</strong>
              {{ formatAnswer(q) }}
            </div>
          </div>
          <div class="question-actions">
            <el-button
              size="small"
              :loading="q.validating"
              :disabled="busy || q.validating"
              @click="validateSingle(q)"
            >
              {{ t("teach.questionGenerator.actions.validate") }}
            </el-button>
            <el-tag
              v-if="q.validated !== undefined"
              :type="q.validated ? 'success' : 'danger'"
              size="small"
            >
              {{
                q.validated
                  ? t("teach.questionGenerator.results.correct")
                  : t("teach.questionGenerator.results.issue")
              }}
            </el-tag>
          </div>
        </div>
      </template>
    </section>
</template>

<script setup>
import { inject } from "vue";
import EvidenceCards from "@/components/ui/EvidenceCards.vue";
import ProtectedFigureThumb from "@/components/ui/ProtectedFigureThumb.vue";
import {
  CheckCircle2,
  ClipboardCheck,
  FileText,
  ShieldCheck,
  Sparkles,
  Upload,
  Wand2,
} from "lucide-vue-next";
import { TEACHQUESTIONGENERATOR_CONTEXT_KEY } from "./useTeachQuestionGenerator";

const ctx = inject(TEACHQUESTIONGENERATOR_CONTEXT_KEY);
const {
  activeTab, sections, sectionId,
  questionCount, selectedSectionTitle, selectedTypesLabel,
  difficulty, questions, stats, quizEvidence, t, uncertainDraft, checkingDraft,
  draftChecked, courses, coursesError, draftCourseId, draftTitle, draftDuration,
  draftError, savingDraft, savedDraft, unverifiedGeneration, busy, loadCourses,
  openSavedDraft, checkDraft, discardUncertainDraft, saveDraft, getTypeTagType,
  getTypeLabel, getDifficultyLabel, formatAnswer, questionEvidence,
  getReviewStateLabel, getReviewStateClass, openEvidence, validateSingle,
} = ctx;
</script>

<style scoped src="./TeachQuestionGenerator.part1.scoped.css"></style>
<style scoped src="./TeachQuestionGenerator.part2.scoped.css"></style>
<style scoped src="./TeachQuestionGenerator.part3.scoped.css"></style>
<style scoped src="./TeachQuestionGenerator.part4.scoped.css"></style>
