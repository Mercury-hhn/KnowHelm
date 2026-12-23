<template>
  <div class="podcasts-page">
    <section class="workspace-header">
      <StudentCourseContext
        :eyebrow="t('studentCourseContext.eyebrow')"
        :title="t('podcastsPage.hero.title')"
        :description="t('podcastsPage.hero.subtitle')"
        :course-label="t('common.currentCourse')"
        :course-name="currentCourseName"
        :course-hint="currentCourseHint"
        :primary-label="t('common.returnCourse')"
        :primary-to="currentCourseDetailTo"
        :secondary-label="t('common.viewPath')"
        :secondary-to="currentCoursePathTo"
        compact
      />

      <div class="workspace-overview">
        <StudentMetricRail :items="metricRailItems" compact />

        <div class="workspace-overview__actions">
          <div v-if="scopedCourseTitle" class="focus-card">
            <div class="focus-card__copy">
              <span class="focus-card__label">{{
                t("podcastsPage.focus.label")
              }}</span>
              <strong>{{
                t("podcastsPage.focus.title", { course: scopedCourseTitle })
              }}</strong>
            </div>
            <el-button
              class="focus-card__btn workspace-action--primary"
              type="primary"
              @click="generateVisible = true"
            >
              {{ t("podcastsPage.actions.generateForCourse") }}
            </el-button>
          </div>
          <el-button
            v-else
            class="workspace-action workspace-action--primary"
            type="primary"
            @click="generateVisible = true"
          >
            {{ t("podcastsPage.actions.generate") }}
          </el-button>
        </div>
      </div>
    </section>

    <section class="content-panel">
      <div v-if="loadError" class="content-error" role="alert">
        <strong>{{ t("podcastsPage.messages.listLoadFailed") }}</strong>
        <p>{{ t("podcastsPage.messages.listLoadRetryHint") }}</p>
        <el-button type="primary" plain @click="loadPodcasts">
          {{ t("common.retry") }}
        </el-button>
      </div>

      <div v-if="loading" class="loading-list">
        <div v-for="i in 4" :key="i" class="skeleton-card"></div>
      </div>

      <div v-else-if="!loadError && podcasts.length" class="podcasts-grid">
        <article
          v-for="(podcast, index) in podcasts"
          :key="podcast.id"
          class="podcast-card"
        >
          <div class="podcast-body">
            <div class="podcast-head">
              <div
                class="podcast-card__badge"
                :class="`podcast-card__badge--tone-${index % 3}`"
                aria-hidden="true"
              >
                <Headphones :size="18" />
              </div>
              <div class="podcast-head__copy">
                <h3 class="podcast-title">{{ podcast.title }}</h3>
                <div class="podcast-status-row">
                  <el-tag size="small" :type="getPodcastTagType(podcast)">{{
                    formatPodcastStatus(podcast)
                  }}</el-tag>
                  <span class="podcast-meta tabular-nums">{{
                    formatDurationLabel(
                      podcast.durationSeconds || podcast.duration_seconds,
                    )
                  }}</span>
                  <span class="podcast-meta tabular-nums">{{
                    formatDate(podcast.createdAt || podcast.created_at)
                  }}</span>
                </div>
              </div>
            </div>
            <p class="podcast-summary">{{ getPodcastSummary(podcast) }}</p>
            <div
              class="podcast-player-shell"
              :class="{
                'podcast-player-shell--empty': !resolvePodcastAudioUrl(podcast),
              }"
            >
              <ProtectedAudio
                v-if="
                  resolvePodcastAudioUrl(podcast) &&
                  activeAudioId === podcast.id &&
                  !detailVisible
                "
                class="podcast-audio"
                preload="none"
                :src="resolvePodcastAudioUrl(podcast)"
                @load-error="audioLoadError(podcast.id)"
              />
              <p v-if="audioErrorId === podcast.id" role="alert">
                {{ t("podcastsPage.messages.noAudio") }}
              </p>
              <button
                v-if="
                  resolvePodcastAudioUrl(podcast) &&
                  activeAudioId !== podcast.id
                "
                class="listen-btn"
                type="button"
                @click="playPodcast(podcast)"
              >
                <Play :size="15" aria-hidden="true" />
                <span>{{
                  t(
                    audioErrorId === podcast.id
                      ? "common.retry"
                      : "podcastsPage.actions.listen",
                  )
                }}</span>
              </button>
              <div
                v-if="!resolvePodcastAudioUrl(podcast)"
                class="podcast-player-empty"
              >
                <strong>{{ formatPodcastStatus(podcast) }}</strong>
                <p>{{ getPodcastStateDescription(podcast) }}</p>
              </div>
            </div>
            <div class="podcast-actions">
              <button
                class="detail-btn"
                type="button"
                @click="openPodcastDetail(podcast, 'script')"
              >
                {{ t("podcastsPage.actions.review") }}
              </button>
              <button
                class="play-btn"
                type="button"
                @click="openPodcastDetail(podcast, 'overview')"
              >
                <Play :size="14" aria-hidden="true" />
                <span>{{ t("podcastsPage.actions.detail") }}</span>
              </button>
              <button
                class="detail-btn detail-btn--danger"
                type="button"
                @click="removePodcastCard(podcast)"
              >
                {{ t("podcastsPage.actions.delete") }}
              </button>
            </div>
          </div>
        </article>
      </div>

      <div v-else-if="!loadError" class="empty-state">
        <Headphones :size="20" />
        <h3>{{ t("podcastsPage.empty.title") }}</h3>
        <p>{{ t("podcastsPage.empty.description") }}</p>
        <button
          type="button"
          class="empty-state__action"
          @click="generateVisible = true"
        >
          {{ t("podcastsPage.actions.generate") }}
        </button>
      </div>
    </section>

    <el-dialog
      v-model="detailVisible"
      width="680px"
      class="podcasts-detail-dialog"
      :title="t('podcastsPage.detail.title')"
      destroy-on-close
    >
      <div v-if="detailLoading" class="detail-loading">
        {{ t("podcastsPage.detail.loading") }}
      </div>
      <div v-else-if="detailError" class="content-error" role="alert">
        <strong>{{ t("podcastsPage.messages.detailLoadFailed") }}</strong
        ><el-button @click="openPodcastDetail(detailTarget, detailFocus)">{{
          t("common.retry")
        }}</el-button>
      </div>
      <div v-else-if="podcastDetail" class="detail-body">
        <h3 class="detail-title">{{ podcastDetail.title || "-" }}</h3>
        <div class="detail-meta">
          <el-tag size="small" :type="getPodcastTagType(podcastDetail)">{{
            formatPodcastStatus(podcastDetail)
          }}</el-tag>
          <span>{{
            formatDurationLabel(
              podcastDetail.durationSeconds || podcastDetail.duration_seconds,
            )
          }}</span>
          <span>{{
            formatDate(podcastDetail.createdAt || podcastDetail.created_at)
          }}</span>
        </div>
        <p class="detail-hint">
          {{
            detailFocus === "script"
              ? t("podcastsPage.detail.scriptHint")
              : t("podcastsPage.detail.metaHint")
          }}
        </p>
        <div
          class="detail-audio-shell"
          :class="{
            'detail-audio-shell--empty': !resolvePodcastAudioUrl(podcastDetail),
          }"
        >
          <ProtectedAudio
            v-if="
              resolvePodcastAudioUrl(podcastDetail) &&
              activeAudioId === podcastDetail.id
            "
            class="podcast-audio"
            preload="none"
            :src="resolvePodcastAudioUrl(podcastDetail)"
            @load-error="audioLoadError(podcastDetail.id)"
          />
          <p v-if="audioErrorId === podcastDetail.id" role="alert">
            {{ t("podcastsPage.messages.noAudio") }}
          </p>
          <div
            v-if="!resolvePodcastAudioUrl(podcastDetail)"
            class="podcast-player-empty"
          >
            <strong>{{ t("podcastsPage.detail.audioPendingTitle") }}</strong>
            <p>{{ getPodcastStateDescription(podcastDetail) }}</p>
          </div>
        </div>
        <div class="detail-script">
          {{
            podcastDetail.script ||
            podcastDetail.scriptPreview ||
            t("podcastsPage.detail.emptyScript")
          }}
        </div>
        <EvidenceCards
          :items="podcastEvidence"
          :title="t('podcastsPage.detail.evidenceTitle')"
          :fallback-title="t('podcastsPage.detail.evidenceFallbackTitle')"
          :fallback-snippet="t('podcastsPage.detail.evidenceFallbackSnippet')"
          :empty-title="t('podcastsPage.detail.evidenceEmptyTitle')"
          :empty-description="t('podcastsPage.detail.evidenceEmptyDescription')"
          @open="openEvidence"
        />
      </div>
      <div v-else class="detail-loading">
        {{ t("podcastsPage.detail.empty") }}
      </div>
      <template #footer>
        <div class="podcasts-detail-footer">
          <el-button
            class="podcasts-detail-footer__cancel"
            @click="detailVisible = false"
            >{{ t("podcastsPage.actions.close") }}</el-button
          >
          <el-button
            class="podcasts-detail-footer__delete"
            type="danger"
            :loading="deleting"
            :disabled="!podcastDetail?.id"
            @click="removePodcast"
          >
            {{ t("podcastsPage.actions.delete") }}
          </el-button>
          <el-button
            class="podcasts-detail-footer__play"
            type="primary"
            :disabled="!resolvePodcastAudioUrl(podcastDetail)"
            @click="playPodcast(podcastDetail)"
          >
            {{ t("podcastsPage.actions.play") }}
          </el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="generateVisible"
      width="620px"
      class="podcasts-generate-dialog"
      :title="t('podcastsPage.generate.title')"
      :before-close="closeGenerate"
    >
      <div class="podcasts-generate-shell">
        <div class="podcasts-generate-lead">
          <div class="podcasts-generate-lead__icon">
            <Headphones :size="18" />
          </div>
          <div class="podcasts-generate-lead__copy">
            <span class="podcasts-generate-lead__eyebrow">{{
              t("podcastsPage.generate.kicker")
            }}</span>
            <p class="podcasts-generate-lead__desc">
              {{ t("podcastsPage.note.description") }}
            </p>
          </div>
        </div>
        <p v-if="writeUncertain" role="alert">
          {{ t("podcastsPage.messages.writeUncertain") }}
        </p>
        <el-form
          class="podcasts-generate-form"
          label-position="top"
          :disabled="generating || drafting"
        >
          <div class="podcasts-generate-form__grid">
            <el-form-item
              class="podcasts-generate-form__item"
              :label="t('podcastsPage.generate.courseLabel')"
            >
              <el-select
                v-model="generateForm.courseId"
                class="podcasts-generate-form__control"
                :placeholder="t('podcastsPage.generate.coursePlaceholder')"
                :disabled="!courseOptions.length"
              >
                <el-option
                  v-for="item in courseOptions"
                  :key="item.id"
                  :label="item.title"
                  :value="item.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item
              class="podcasts-generate-form__item"
              :label="t('podcastsPage.generate.sectionLabel')"
            >
              <el-input
                v-model.number="generateForm.sectionId"
                class="podcasts-generate-form__control"
                type="number"
                :placeholder="t('podcastsPage.generate.sectionPlaceholder')"
              />
            </el-form-item>
            <el-form-item
              class="podcasts-generate-form__item podcasts-generate-form__item--full"
              :label="t('podcastsPage.generate.podcastTitleLabel')"
            >
              <el-input
                v-model="generateForm.title"
                class="podcasts-generate-form__control"
                :placeholder="t('podcastsPage.generate.podcastTitleLabel')"
                maxlength="100"
                show-word-limit
              />
            </el-form-item>
            <el-form-item
              class="podcasts-generate-form__item podcasts-generate-form__item--full"
              :label="t('podcastsPage.generate.contentLabel')"
            >
              <el-input
                v-model="generateForm.content"
                class="podcasts-generate-form__control"
                :placeholder="t('podcastsPage.generate.contentLabel')"
                type="textarea"
                :rows="7"
                maxlength="5000"
                show-word-limit
              />
              <div class="podcasts-generate-form__hint-row">
                <span class="podcasts-generate-form__hint">
                  {{
                    draftLoaded
                      ? t("podcastsPage.generate.draftReady")
                      : t("podcastsPage.generate.draftHint")
                  }}
                </span>
                <el-button
                  class="podcasts-generate-form__draft"
                  plain
                  :loading="drafting"
                  :disabled="generating || drafting || writeUncertain"
                  @click="generateDraft"
                >
                  {{ t("podcastsPage.actions.aiDraft") }}
                </el-button>
              </div>
            </el-form-item>
          </div>
        </el-form>
        <p class="podcasts-generate-hint">
          {{ t("podcastsPage.generate.contentHint") }}
        </p>
      </div>
      <template #footer>
        <div class="podcasts-generate-footer">
          <el-button
            class="podcasts-generate-footer__cancel"
            @click="closeGenerate()"
            >{{ t("common.cancel") }}</el-button
          >
          <el-button
            class="podcasts-generate-footer__submit"
            type="primary"
            :loading="generating"
            :disabled="generating || drafting || writeUncertain"
            @click="generatePodcast"
          >
            {{ t("podcastsPage.actions.startGenerate") }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import StudentCourseContext from "@/components/student/StudentCourseContext.vue";
import StudentMetricRail from "@/components/student/StudentMetricRail.vue";
import EvidenceCards from "@/components/ui/EvidenceCards.vue";
import ProtectedAudio from "@/components/ProtectedAudio.vue";
import { Headphones, Play } from "lucide-vue-next";
import { usePodcastsPage } from "./podcasts/usePodcastsPage";

const {
  resolvePodcastAudioUrl,
  t,
  audioErrorId,
  activeAudioId,
  detailError,
  detailTarget,
  writeUncertain,
  loading,
  podcasts,
  detailVisible,
  detailLoading,
  podcastDetail,
  detailFocus,
  deleting,
  loadError,
  generateVisible,
  generating,
  drafting,
  draftLoaded,
  courseOptions,
  generateForm,
  currentCourseName,
  podcastEvidence,
  scopedCourseTitle,
  currentCourseDetailTo,
  currentCoursePathTo,
  currentCourseHint,
  metricRailItems,
  getGradient,
  formatDate,
  formatDurationLabel,
  formatPodcastStatus,
  getPodcastTagType,
  getPodcastStateDescription,
  getPodcastSummary,
  playPodcast,
  audioLoadError,
  openPodcastDetail,
  openEvidence,
  removePodcastCard,
  removePodcast,
  generatePodcast,
  generateDraft,
  loadPodcasts,
  closeGenerate,
} = usePodcastsPage();
</script>

<style scoped src="./podcasts/PodcastsPage.part1.scoped.css"></style>

<style scoped src="./podcasts/PodcastsPage.part2.scoped.css"></style>

<style scoped src="./podcasts/PodcastsPage.part3.scoped.css"></style>
