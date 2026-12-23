import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { join } from "node:path";

const readStudentView = (name) =>
  readFileSync(join(process.cwd(), "src", "views", "student", name), "utf8");

describe("student peer review route contracts", () => {
  it("lists reviewer assignments from the canonical singular endpoint and routes with submission scope", () => {
    const source = readStudentView("PeerReviewTasksPage.vue");

    expect(source).toMatch(/http\.get\(["']\/api\/peer-review\/my-tasks["']\)/);
    expect(source).toContain("params: { id: task.taskId }");
    expect(source).toContain("query: { submissionId: task.submissionId }");
    expect(source).toContain("暂无待互评任务");
    expect(source).toContain("studentPeerReview.tasks.finishedEmpty");
    expect(source).toContain('data-testid="peer-review-empty-pending"');
    expect(source).toContain(
      ".peer-empty__icon {\n  width: 44px;\n  height: 44px;",
    );
    expect(source).toContain("overflow-x: clip;");
    expect(source).toContain(
      ".card-header {\n  display: flex;\n  flex-wrap: wrap;",
    );
    expect(source).toContain(
      ".task-title {\n  font-weight: 600;\n  font-size: 1rem;\n  color: var(--text-primary);\n  flex: 1 1 0;",
    );
    expect(source).toContain(
      "grid-template-columns: repeat(auto-fill, minmax(min(100%, 350px), 1fr));",
    );
    expect(source).toContain(
      ".task-card :deep(.el-card__header),\n.task-card :deep(.ep-card__header),",
    );
    expect(source).toContain('class="task-card task-card--interactive"');
    expect(source).toContain('role="link"');
    expect(source).toContain('tabindex="0"');
    expect(source).toContain('@keydown.enter.prevent="goToSubmit(task)"');
    expect(source).toContain(".task-card--interactive:focus-visible {");
    expect(source).not.toContain('@click.stop="goToSubmit(task)"');
    expect(source).toContain(
      ".info-row .label {\n  color: var(--text-tertiary);\n  min-width: 0;\n  flex: 0 0 5.5em;",
    );
    expect(source).toContain(".task-action-label {\n    width: 100%;");
    expect(source).toContain('class="peer-review-backtop"');
    expect(source).toContain('aria-label="返回页面顶部"');
    expect(source).toContain('@keydown.space.prevent="scrollToTop"');
    expect(source).toContain(
      ":global(.peer-review-backtop) {\n  position: fixed !important;",
    );
    expect(source).toContain(
      "bottom: calc(128px + env(safe-area-inset-bottom)) !important;",
    );
    expect(source).not.toContain("<el-empty");
    expect(source).not.toContain("/api/peer-reviews/");
  });

  it("reloads authorized reviewer tasks before submit and posts the existing canonical submit contract", () => {
    const source = readStudentView("PeerReviewSubmitPage.vue");

    expect(source).toMatch(/http\.get\(["']\/api\/peer-review\/my-tasks["']\)/);
    expect(source).toContain("{{ assignment.assignmentTitle }}");
    expect(source).toContain("String(task.taskId) === String(taskId)");
    expect(source).toContain(
      "String(task.submissionId) === String(submissionId)",
    );
    expect(source).toContain("`/api/peer-review/${taskId}/submit`");
    expect(source).toContain("studentPeerReview.submit.unknown");
    expect(source).toContain("submissionId: Number(snapshot.submissionId)");
    expect(source).toContain("未找到可提交的互评任务");
    expect(source).toContain('data-testid="peer-review-submit-empty"');
    expect(source).toContain(
      ".peer-empty__icon {\n  width: 44px;\n  height: 44px;",
    );
    expect(source).toContain("overflow-x: clip;");
    expect(source).toContain(
      ".info-grid {\n  display: grid;\n  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));",
    );
    expect(source).toContain(
      ".info-item {\n  display: flex;\n  flex-wrap: wrap;",
    );
    expect(source).toContain('type="range"');
    expect(source).toContain('v-model.number="reviewForm.score"');
    expect(source).toContain(
      ':aria-describedby="`${scoreInfoId} ${scoreHintId}`"',
    );
    expect(source).toContain("score-control__output");
    expect(source).toContain("quick-score-grid");
    expect(source).toContain("quick-score-btn");
    expect(source).toContain('role="group"');
    expect(source).toContain(".score-control {\n  display: grid;");
    expect(source).toContain(
      ".score-control__range {\n  width: 100%;\n  min-height: 44px;",
    );
    expect(source).toContain(
      ".quick-score-grid {\n  display: grid;\n  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));",
    );
    expect(source).toContain(".quick-score-btn {\n  min-height: 44px;");
    expect(source).toContain(".quick-score-btn:focus-visible {");
    expect(source).toContain(
      ".quick-score-btn__value {\n  flex: 0 0 auto;\n  white-space: nowrap;",
    );
    expect(source).toContain(".review-form :deep(.el-form-item__content),");
    expect(source).toContain(".review-form :deep(.ep-form-item__content) {");
    expect(source).toContain(".review-form :deep(.el-input),");
    expect(source).toContain(".review-form :deep(.ep-input),");
    expect(source).toContain(".review-form :deep(.el-textarea),");
    expect(source).toContain(".review-form :deep(.ep-textarea) {");
    expect(source).toContain(".review-form :deep(.el-input__wrapper),");
    expect(source).toContain(".review-form :deep(.ep-input__wrapper),");
    expect(source).toContain(".review-form :deep(.el-textarea__inner),");
    expect(source).toContain(".review-form :deep(.ep-textarea__inner) {");
    expect(source).toContain("width: 100%;\n  max-width: 100%;");
    expect(source).toContain("min-height: 180px;");
    expect(source).toContain("resize: vertical;");
    expect(source).toContain("flex-wrap: wrap;");
    expect(source).toContain(
      ".score-control__header {\n    display: grid;\n    grid-template-columns: 1fr;",
    );
    expect(source).toContain(
      "@media (max-width: 560px) {\n  .peer-review-submit-page {\n    padding: 12px;",
    );
    expect(source).toContain(
      ".quick-score-grid {\n    grid-template-columns: 1fr;",
    );
    expect(source).toContain(
      ".review-form :deep(.el-form-item:last-child .el-button),\n  .review-form :deep(.ep-form-item:last-child .ep-button) {\n    width: 100%;",
    );
    expect(source).not.toContain("<el-slider");
    expect(source).not.toContain("<el-empty");
    expect(source).not.toContain("{{ assignment.title }}");
    expect(source).not.toContain("/api/peer-reviews/");
    expect(source).not.toContain("/api/peer-reviews/results");
  });
});
