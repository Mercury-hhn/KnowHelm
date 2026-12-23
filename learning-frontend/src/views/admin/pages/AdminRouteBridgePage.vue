<template>
  <AdminPageShell
    compact
    :kicker="t('admin.integration.hero.kicker')"
    :title="t('admin.integration.hero.title')"
    :description="t('admin.integration.hero.description')"
    :badge="t('admin.integration.hero.badge')"
  >
    <section class="summary-grid summary-strip">
      <article
        v-for="item in summaryCards"
        :key="item.label"
        class="summary-card"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
        <p class="summary-hint">{{ item.hint }}</p>
      </article>
    </section>

    <section class="gateway-card">
      <div class="gateway-copy">
        <span class="section-kicker">{{
          t("admin.integration.overview.kicker")
        }}</span>
        <h2>{{ t("admin.integration.overview.title") }}</h2>
        <p>{{ t("admin.integration.overview.description") }}</p>
      </div>
      <details class="gateway-notes">
        <summary>
          {{ t("admin.integration.overview.notes.trace.title") }}
        </summary>
        <article
          v-for="note in overviewNotes"
          :key="note.title"
          class="gateway-note"
        >
          <strong>{{ note.title }}</strong>
          <p>{{ note.text }}</p>
        </article>
      </details>
    </section>

    <section class="group-grid">
      <article
        v-for="module in governanceModules"
        :key="module.title"
        class="group-card"
      >
        <div class="section-head">
          <div>
            <span class="section-kicker">{{
              t("admin.integration.groups.kicker")
            }}</span>
            <h3>{{ module.title }}</h3>
            <p>{{ module.description }}</p>
          </div>
          <span class="group-count">{{ module.count }}</span>
        </div>

        <div class="module-links">
          <router-link
            v-for="link in module.links"
            :key="link.to"
            :to="link.to"
            class="module-link"
          >
            <div class="module-link__copy">
              <strong>{{ link.label }}</strong>
              <span>{{ link.caption }}</span>
            </div>
            <span class="module-link__arrow" aria-hidden="true">
              <ChevronRight :size="18" />
            </span>
          </router-link>
        </div>
      </article>
    </section>

    <section class="ops-grid">
      <article class="ops-card">
        <span class="section-kicker">{{
          t("admin.integration.form.registry.kicker")
        }}</span>
        <h2>{{ t("admin.integration.form.registry.title") }}</h2>
        <p>{{ t("admin.integration.form.registry.description") }}</p>
        <ul class="ops-list">
          <li v-for="item in workstreamList" :key="item">{{ item }}</li>
        </ul>
      </article>

      <article class="ops-card">
        <span class="section-kicker">{{
          t("admin.integration.summary.logs.label")
        }}</span>
        <h2>{{ t("admin.integration.summary.logs.hint") }}</h2>
        <p>{{ t("admin.integration.overview.notes.trace.text") }}</p>
        <div class="ops-actions">
          <router-link
            to="/admin/dashboard"
            class="hero-link hero-link--primary"
          >
            {{ t("legacyBridge.admin.primary") }}
          </router-link>
          <router-link to="/admin/settings" class="hero-link">
            {{ t("admin.settingsPage.hero.title") }}
          </router-link>
        </div>
      </article>
    </section>
  </AdminPageShell>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { ChevronRight } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";

const { t } = useI18n();

const governanceModules = computed(() => [
  {
    title: t("admin.integration.groups.audit.title"),
    description: t("admin.integration.groups.audit.description"),
    count: "2",
    links: [
      {
        to: "/admin/audit",
        label: t("admin.integration.groups.audit.title"),
        caption: t("admin.integration.overview.notes.trace.title"),
      },
      {
        to: "/admin/logs",
        label: t("admin.logs.hero.title"),
        caption: t("admin.logs.hero.description"),
      },
    ],
  },
  {
    title: t("admin.integration.groups.grading.title"),
    description: t("admin.integration.groups.grading.description"),
    count: "2",
    links: [
      {
        to: "/admin/assignments",
        label: t("teach.assignmentBoard.hero.adminTitle"),
        caption: t("teach.assignmentBoard.hero.adminSubtitle"),
      },
      {
        to: "/admin/cms",
        label: t("admin.cmsPage.hero.title"),
        caption: t("admin.cmsPage.hero.description"),
      },
    ],
  },
  {
    title: t("admin.integration.groups.courseAi.title"),
    description: t("admin.integration.groups.courseAi.description"),
    count: "3",
    links: [
      {
        to: "/admin/courses",
        label: t("admin.coursesPage.hero.title"),
        caption: t("admin.coursesPage.hero.description"),
      },
      {
        to: "/admin/resources",
        label: t("admin.resources.hero.title"),
        caption: t("admin.resources.hero.description"),
      },
      {
        to: "/admin/questions",
        label: t("admin.questionStudio.hero.title"),
        caption: t("admin.questionStudio.hero.description"),
      },
    ],
  },
  {
    title: t("admin.integration.groups.rag.title"),
    description: t("admin.integration.groups.rag.description"),
    count: "2",
    links: [
      {
        to: "/admin/rag",
        label: t("admin.rag.hero.title"),
        caption: t("admin.rag.hero.description"),
      },
      {
        to: "/admin/knowledge-graph",
        label: t("admin.knowledgeGraph.hero.title"),
        caption: t("admin.knowledgeGraph.hero.description"),
      },
    ],
  },
  {
    title: t("admin.integration.groups.stats.title"),
    description: t("admin.integration.groups.stats.description"),
    count: "2",
    links: [
      {
        to: "/admin/dashboard",
        label: t("admin.dashboard.hero.title"),
        caption: t("admin.dashboard.hero.description"),
      },
      {
        to: "/admin/profile",
        label: t("admin.profile.hero.title"),
        caption: t("admin.profile.hero.description"),
      },
    ],
  },
  {
    title: t("admin.integration.groups.learners.title"),
    description: t("admin.integration.groups.learners.description"),
    count: "3",
    links: [
      {
        to: "/admin/users",
        label: t("admin.users.pages.users.title"),
        caption: t("admin.users.pages.users.subtitle"),
      },
      {
        to: "/admin/classes",
        label: t("teach.classroomPage.hero.title"),
        caption: t("teach.classroomPage.hero.adminSubtitle"),
      },
      {
        to: "/admin/notices",
        label: t("admin.notices.hero.title"),
        caption: t("admin.notices.hero.description"),
      },
    ],
  },
]);

const overviewNotes = computed(() => [
  {
    title: t("admin.integration.overview.notes.route.title"),
    text: t("admin.integration.overview.notes.route.text"),
  },
  {
    title: t("admin.integration.overview.notes.context.title"),
    text: t("admin.integration.overview.notes.context.text"),
  },
  {
    title: t("admin.integration.overview.notes.trace.title"),
    text: t("admin.integration.overview.notes.trace.text"),
  },
]);

const summaryCards = computed(() => [
  {
    label: t("admin.integration.summary.groups.label"),
    value: governanceModules.value.length,
    hint: t("admin.integration.summary.groups.hint"),
  },
  {
    label: t("admin.integration.summary.endpoints.label"),
    value: governanceModules.value.reduce(
      (total, module) => total + module.links.length,
      0,
    ),
    hint: t("admin.integration.summary.endpoints.hint"),
  },
  {
    label: t("admin.integration.summary.logs.label"),
    value: overviewNotes.value.length,
    hint: t("admin.integration.summary.logs.hint"),
  },
  {
    label: t("admin.integration.summary.targets.label"),
    value: workstreamList.value.length,
    hint: t("admin.integration.summary.targets.hint"),
  },
]);

const workstreamList = computed(() => [
  t("admin.integration.groups.audit.description"),
  t("admin.integration.groups.grading.description"),
  t("admin.integration.groups.courseAi.description"),
  t("admin.integration.groups.rag.description"),
]);
</script>

<style scoped>
.summary-grid,
.group-grid,
.ops-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.summary-grid {
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.ops-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.summary-card,
.group-card,
.ops-card {
  padding: 12px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.summary-card {
  min-height: 74px;
  padding: 12px 16px;
}

.summary-label,
.section-kicker,
.summary-hint,
.section-head p,
.ops-card p,
.module-link__copy span {
  color: var(--color-text-secondary);
}

.summary-label,
.section-kicker {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.16em;
  text-transform: uppercase;
}

.summary-value {
  display: block;
  margin-top: 6px;
  font-family: var(--font-heading);
  font-size: 1.375rem;
  color: var(--color-text);
}

.summary-hint,
.section-head p,
.ops-card p {
  margin: 6px 0 0;
  line-height: 1.38;
  font-size: 12px;
}

.gateway-card {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 16px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-1);
}

.gateway-copy h2,
.section-head h3,
.ops-card h2 {
  margin: 5px 0 0;
  font-family: var(--font-heading);
  color: var(--color-text);
  font-size: 1.15rem;
  line-height: 1.22;
}

.ops-card h2 {
  font-size: 1.35rem;
}

.gateway-notes {
  display: grid;
  width: min(390px, 42%);
  gap: 8px;
  color: var(--color-text-secondary);
}

.gateway-notes summary {
  min-height: 44px;
  cursor: pointer;
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 700;
}

.gateway-note,
.module-link {
  padding: 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  background: var(--surface-2);
}

.gateway-note strong,
.module-link__copy strong {
  display: block;
  color: var(--color-text);
}

.gateway-note p {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.5;
  font-size: 13px;
}

.section-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}

.group-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 12px;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
  background: rgba(36, 65, 91, 0.08);
  color: var(--color-primary);
}

.module-links {
  display: grid;
  gap: 8px;
  margin-top: 10px;
}

.module-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 44px;
  text-decoration: none;
}

.module-link__copy span {
  display: block;
  margin-top: 3px;
  line-height: 1.35;
  font-size: 12px;
}

.module-link__arrow {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
  font-weight: 700;
}

.ops-list {
  margin: 8px 0 0;
  padding-left: 20px;
  color: var(--color-text);
  line-height: 1.45;
  font-size: 13px;
}

.ops-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 18px;
}

.hero-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 16px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-2);
  color: var(--color-text);
  font-weight: 700;
  text-decoration: none;
}

.hero-link--primary {
  background: var(--color-primary);
  border-color: transparent;
  color: #fff;
}

[data-theme="dark"] .summary-card,
[data-theme="dark"] .group-card,
[data-theme="dark"] .ops-card,
[data-theme="dark"] .gateway-note,
[data-theme="dark"] .module-link {
  background: rgba(28, 34, 41, 0.96);
  border-color: rgba(132, 169, 224, 0.12);
}

[data-theme="dark"] .summary-label,
[data-theme="dark"] .section-kicker,
[data-theme="dark"] .summary-hint,
[data-theme="dark"] .section-head p,
[data-theme="dark"] .ops-card p,
[data-theme="dark"] .module-link__copy span,
[data-theme="dark"] .gateway-note p {
  color: rgba(201, 217, 235, 0.74);
}

@media (max-width: 1200px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .group-grid,
  .ops-grid {
    grid-template-columns: 1fr;
  }

  .gateway-card {
    flex-direction: column;
  }

  .gateway-notes {
    width: 100%;
  }
}

@media (max-width: 768px) {
  .summary-grid,
  .gateway-notes,
  .group-grid,
  .ops-grid {
    grid-template-columns: 1fr;
  }

  .section-head,
  .module-link,
  .ops-actions {
    flex-direction: column;
    align-items: stretch;
  }
}

@media (forced-colors: active) {
  .summary-card,
  .group-card,
  .ops-card,
  .gateway-card,
  .gateway-note,
  .module-link,
  .hero-link,
  .module-link__arrow {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }
}
</style>
