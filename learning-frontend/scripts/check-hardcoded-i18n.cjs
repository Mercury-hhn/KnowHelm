const fs = require("fs");
const path = require("path");
const { globSync } = require("glob");

const root = process.cwd();
const defaultPatterns = [
  "src/views/admin/pages/AdminUsersPage.vue",
  "src/views/admin/pages/AdminNoticesPage.vue",
  "src/views/admin/pages/AdminSettings.vue",
  "src/views/admin/pages/AdminProfilePage.vue",
  "src/views/admin/pages/AdminRouteBridgePage.vue",
  "src/views/admin/pages/AdminResourcesPage.vue",
  "src/views/admin/pages/AdminKnowledgeGraphPage.vue",
  "src/views/admin/pages/AdminQuestionStudioPage.vue",
  "src/views/Login.vue",
  "src/views/teach/pages/TeachKnowledgeGraphPage.vue",
  "src/components/CourseCard.vue",
  "src/components/ChartCard.vue",
  "src/components/PwaInstallPrompt.vue",
  "src/components/ResourceItem.vue",
  "src/components/VideoPlayer.vue",
  "src/components/LearningProgress.vue",
  "src/components/LearningHeatmap.vue",
  "src/components/DiscussionThread.vue",
  "src/components/LearningPath.vue",
];

const patterns = process.argv.slice(2);
const files = (patterns.length ? patterns : defaultPatterns)
  .flatMap((pattern) => globSync(pattern, { cwd: root, nodir: true }))
  .map((file) => path.resolve(root, file));

const seen = new Set();
const chinesePattern = /[\u4e00-\u9fff]/;
const offenders = [];

for (const file of files) {
  if (seen.has(file) || !fs.existsSync(file)) {
    continue;
  }
  seen.add(file);
  const lines = fs.readFileSync(file, "utf8").split(/\r?\n/);
  lines.forEach((line, index) => {
    const trimmed = line.trim();
    if (
      trimmed.startsWith("//") ||
      trimmed.startsWith("/*") ||
      trimmed.startsWith("*") ||
      trimmed.startsWith("*/") ||
      trimmed.startsWith("<!--")
    ) {
      return;
    }
    if (chinesePattern.test(line)) {
      offenders.push(
        `${path.relative(root, file)}:${index + 1}: ${line.trim()}`,
      );
    }
  });
}

if (offenders.length > 0) {
  console.error("Hardcoded Chinese copy detected:");
  offenders.forEach((item) => console.error(item));
  process.exit(1);
}

console.log(`I18n scan passed for ${seen.size} files.`);
