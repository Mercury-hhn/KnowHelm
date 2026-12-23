<template>
      <section class="evaluation-grid">
        <article class="panel-card panel-card--evaluation">
          <header class="panel-head">
            <div>
              <h2>{{ t("teachAnalyticsDashboard.evaluation.title") }}</h2>
              <p>{{ t("teachAnalyticsDashboard.evaluation.description") }}</p>
            </div>
          </header>

          <div class="evaluation-summary">
            <article class="evaluation-summary__item">
              <span>{{
                t("teachAnalyticsDashboard.evaluation.summary.totalEvents")
              }}</span>
              <strong>{{ evaluationSummary.totalEvents ?? "—" }}</strong>
            </article>
            <article class="evaluation-summary__item">
              <span>{{
                t("teachAnalyticsDashboard.evaluation.summary.adoptionRate")
              }}</span>
              <strong>{{
                formatPercent(evaluationSummary.adoptionRate)
              }}</strong>
            </article>
            <article class="evaluation-summary__item">
              <span>{{
                t("teachAnalyticsDashboard.evaluation.summary.activeUsers")
              }}</span>
              <strong
                >{{ evaluationSummary.activeUsers ?? "—" }}/{{
                  evaluationSummary.totalStudents ?? "—"
                }}</strong
              >
            </article>
            <article class="evaluation-summary__item">
              <span>{{
                t("teachAnalyticsDashboard.evaluation.summary.mastery")
              }}</span>
              <strong>{{
                formatPercent(evaluationSummary.averageMasteryScore)
              }}</strong>
            </article>
          </div>

          <div class="evaluation-cohorts">
            <article class="evaluation-cohort">
              <span class="evaluation-cohort__title">{{
                t("teachAnalyticsDashboard.evaluation.cohorts.active")
              }}</span>
              <strong>{{ evaluationComparison.activeUsers ?? "—" }}</strong>
              <small>
                {{
                  t("teachAnalyticsDashboard.evaluation.cohorts.metrics", {
                    completion: formatPercent(
                      evaluationComparison.activeCompletionRate,
                    ),
                    study: formatHours(evaluationComparison.activeStudyHours),
                    score: formatPercent(
                      evaluationComparison.activeAverageScore,
                    ),
                    mastery: formatPercent(
                      evaluationComparison.activeMasteryScore,
                    ),
                  })
                }}
              </small>
            </article>
            <article class="evaluation-cohort">
              <span class="evaluation-cohort__title">{{
                t("teachAnalyticsDashboard.evaluation.cohorts.baseline")
              }}</span>
              <strong>{{ evaluationComparison.baselineUsers ?? "—" }}</strong>
              <small>
                {{
                  t("teachAnalyticsDashboard.evaluation.cohorts.metrics", {
                    completion: formatPercent(
                      evaluationComparison.baselineCompletionRate,
                    ),
                    study: formatHours(evaluationComparison.baselineStudyHours),
                    score: formatPercent(
                      evaluationComparison.baselineAverageScore,
                    ),
                    mastery: formatPercent(
                      evaluationComparison.baselineMasteryScore,
                    ),
                  })
                }}
              </small>
            </article>
            <article class="evaluation-cohort evaluation-cohort--lift">
              <span class="evaluation-cohort__title">{{
                t("teachAnalyticsDashboard.evaluation.cohorts.lift")
              }}</span>
              <ul class="evaluation-lift-list">
                <li>
                  {{
                    t(
                      "teachAnalyticsDashboard.evaluation.cohorts.completionLift",
                      {
                        value: formatSigned(
                          evaluationComparison.completionLift,
                        ),
                      },
                    )
                  }}
                </li>
                <li>
                  {{
                    t("teachAnalyticsDashboard.evaluation.cohorts.studyLift", {
                      value: formatSigned(evaluationComparison.studyLift),
                    })
                  }}
                </li>
                <li>
                  {{
                    t("teachAnalyticsDashboard.evaluation.cohorts.scoreLift", {
                      value: formatSigned(evaluationComparison.scoreLift),
                    })
                  }}
                </li>
                <li>
                  {{
                    t(
                      "teachAnalyticsDashboard.evaluation.cohorts.masteryLift",
                      {
                        value: formatSigned(evaluationComparison.masteryLift),
                      },
                    )
                  }}
                </li>
              </ul>
            </article>
          </div>

          <div class="evaluation-feature-list">
            <article
              v-for="item in evaluationFeatures"
              :key="`${item.featureKey}-${item.eventType}`"
              class="evaluation-feature"
            >
              <div class="evaluation-feature__head">
                <strong>{{ featureLabel(item.featureKey) }}</strong>
                <span
                  >{{ item.eventCount ?? "—" }}
                  {{
                    t("teachAnalyticsDashboard.evaluation.feature.events")
                  }}</span
                >
              </div>
              <small>{{ eventLabel(item.eventType) }}</small>
              <div class="evaluation-feature__metrics">
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.feature.users", {
                    value: item.activeUsers ?? "—",
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.feature.courses", {
                    value: item.activeCourses ?? "—",
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.feature.completion", {
                    value: formatPercent(item.averageCompletionRate),
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.feature.study", {
                    value: formatHours(item.averageStudyHours),
                  })
                }}</span>
              </div>
            </article>
          </div>

          <div v-if="evaluationCourses.length" class="evaluation-course-list">
            <article
              v-for="item in evaluationCourses"
              :key="item.courseId"
              class="evaluation-course"
            >
              <div class="evaluation-course__head">
                <strong>{{ item.courseTitle }}</strong>
                <span
                  >{{ item.eventCount ?? "—" }}
                  {{
                    t("teachAnalyticsDashboard.evaluation.course.events")
                  }}</span
                >
              </div>
              <small>{{
                t("teachAnalyticsDashboard.evaluation.course.users", {
                  value: item.activeUsers ?? "—",
                })
              }}</small>
              <div class="evaluation-course__metrics">
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.course.completion", {
                    value: formatPercent(item.averageCompletionRate),
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.course.study", {
                    value: formatHours(item.averageStudyHours),
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.course.score", {
                    value: formatPercent(item.averageScore),
                  })
                }}</span>
                <span>{{
                  t("teachAnalyticsDashboard.evaluation.course.mastery", {
                    value: formatPercent(item.averageMasteryScore),
                  })
                }}</span>
              </div>
            </article>
          </div>
          <div v-else class="empty-state">
            {{ t("teachAnalyticsDashboard.evaluation.empty") }}
          </div>
        </article>
      </section>
</template>

<script setup>
import { inject } from "vue";
import { TEACHANALYTICSDASHBOARD_CONTEXT_KEY } from "./useTeachAnalyticsDashboard";

const ctx = inject(TEACHANALYTICSDASHBOARD_CONTEXT_KEY);
const {
  t, evaluationSummary, evaluationComparison, evaluationFeatures, evaluationCourses,
  formatPercent, formatHours, formatSigned, featureLabel, eventLabel,
} = ctx;
</script>

<style scoped src="./TeachAnalyticsDashboard.part1.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part2.scoped.css"></style>
<style scoped src="./TeachAnalyticsDashboard.part3.scoped.css"></style>
