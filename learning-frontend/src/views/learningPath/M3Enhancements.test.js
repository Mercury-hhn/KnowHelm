import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";

const httpGet = vi.fn();
const httpPost = vi.fn();

vi.mock("@/api/http", () => ({
  API_BASE: "/api",
  default: {
    get: (...args) => httpGet(...args),
    post: (...args) => httpPost(...args),
  },
}));

vi.mock("element-plus", () => ({
  ElMessage: {
    success: vi.fn(),
    error: vi.fn(),
    warning: vi.fn(),
    info: vi.fn(),
  },
}));

const ElTagStub = {
  props: ["type", "size"],
  template: '<span class="el-tag-stub" :data-type="type"><slot /></span>',
};

const ElDrawerStub = {
  props: ["modelValue", "title", "size"],
  emits: ["close"],
  template: '<div v-if="modelValue" class="el-drawer-stub"><h2>{{ title }}</h2><slot /></div>',
};

function createTestI18n() {
  return createI18n({
    legacy: false,
    locale: "zh-CN",
    messages: { "zh-CN": zhCN },
  });
}

async function flushPromises() {
  await nextTick();
  await Promise.resolve();
  await Promise.resolve();
  await nextTick();
}

describe("M3 Enhancements UI components", () => {
  let host;

  beforeEach(() => {
    vi.clearAllMocks();
    host = document.createElement("div");
    document.body.appendChild(host);
  });

  afterEach(() => {
    host.remove();
  });

  it("AdminReadinessCard fetches /admin/readiness and renders statuses", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: {
          overallStatus: "MOCK",
          checkedAtEpochMs: 1700000000000,
          checks: [
            { key: "database", label: "主数据库", status: "READY", latencyMs: 12, summary: "PostgreSQL SELECT 1 正常", suggestion: null },
            { key: "chat", label: "对话模型", status: "MOCK", latencyMs: 0, summary: "Mock 模式已启用", suggestion: "配置生产模型" },
          ],
        },
      },
    });

    const { default: AdminReadinessCard } = await import("@/views/admin/components/AdminReadinessCard.vue");
    const app = createApp({ render: () => h(AdminReadinessCard) });
    app.use(createTestI18n());
    app.mount(host);
    await flushPromises();

    expect(httpGet).toHaveBeenCalledWith("/admin/readiness", { silentHttpError: true });
    expect(host.textContent).toContain("主数据库");
    expect(host.textContent).toContain("READY");
    expect(host.textContent).toContain("对话模型");
    expect(host.textContent).toContain("MOCK");
    expect(host.textContent).toContain("12 ms");
    app.unmount();
  });

  it("AdminRagIndexCell shows PARTIAL checkpoint progress and STALE drift warning", async () => {
    const { default: AdminRagIndexCell } = await import("@/views/admin/components/AdminRagIndexCell.vue");

    const partialApp = createApp({
      render: () =>
        h(AdminRagIndexCell, {
          row: {
            status: "PARTIAL",
            indexStatus: "PARTIAL",
            indexVersion: 2,
            lastIndexedChunkIndex: 15,
            chunkCount: 20,
            embeddingModel: "text-embedding-v4",
            stale: false,
          },
        }),
    });
    partialApp.use(createTestI18n());
    partialApp.component("ElTag", ElTagStub);
    partialApp.mount(host);
    await flushPromises();

    expect(host.textContent).toContain("PARTIAL");
    expect(host.textContent).toContain("v2");
    expect(host.textContent).toContain("16/20");
    partialApp.unmount();

    const staleApp = createApp({
      render: () =>
        h(AdminRagIndexCell, {
          row: {
            status: "READY",
            indexStatus: "STALE",
            indexVersion: 1,
            embeddingModel: "text-embedding-v2",
            stale: true,
          },
        }),
    });
    staleApp.use(createTestI18n());
    staleApp.component("ElTag", ElTagStub);
    staleApp.mount(host);
    await flushPromises();

    expect(host.textContent).toContain("STALE");
    expect(host.textContent).toContain(zhCN.admin.rag.documents.staleHint);
    staleApp.unmount();
  });

  it("LearningPathDiffDrawer loads PROPOSED diff, applies selected ops, and surfaces 409 conflict", async () => {
    httpGet.mockResolvedValue({
      data: {
        data: [
          {
            id: 77,
            status: "PROPOSED",
            baseVersion: 3,
            summary: "推荐优先巩固薄弱章节",
            diffs: [
              { opId: "op-1", action: "BOOST_PRIORITY", title: "优先：二叉树遍历", reason: "掌握度 42%" },
              { opId: "op-2", action: "ADD_REMEDIAL_REVIEW", title: "加入错题复盘", reason: "近 7 天错题 4 道" },
            ],
          },
        ],
      },
    });
    httpPost.mockResolvedValue({ data: { data: { appliedCount: 1 } } });

    const { default: LearningPathDiffDrawer } = await import("@/views/learningPath/LearningPathDiffDrawer.vue");
    const onApplied = vi.fn();
    const onClose = vi.fn();
    const app = createApp({
      render: () =>
        h(LearningPathDiffDrawer, {
          open: true,
          courseId: 100,
          onApplied,
          onClose,
        }),
    });
    app.use(createTestI18n());
    app.component("ElDrawer", ElDrawerStub);
    app.mount(host);
    // trigger watch by remounting with open toggled false -> true
    app.unmount();

    const wrapperApp = createApp({
      data() {
        return { open: false };
      },
      mounted() {
        this.open = true;
      },
      render() {
        return h(LearningPathDiffDrawer, {
          open: this.open,
          courseId: 100,
          onApplied,
          onClose,
        });
      },
    });
    wrapperApp.use(createTestI18n());
    wrapperApp.component("ElDrawer", ElDrawerStub);
    wrapperApp.mount(host);
    await flushPromises();

    expect(httpGet).toHaveBeenCalledWith("/learning-paths/proposals", {
      params: { courseId: 100 },
      silentHttpError: true,
    });
    expect(host.textContent).toContain("推荐优先巩固薄弱章节");
    expect(host.textContent).toContain("PROPOSED");

    const checkboxes = host.querySelectorAll('input[type="checkbox"]');
    expect(checkboxes.length).toBe(2);
    // Uncheck second op
    checkboxes[1].click();
    await flushPromises();

    // Click apply button
    const applyBtn = Array.from(host.querySelectorAll("button")).find((btn) =>
      btn.textContent.includes(zhCN.learningPathPage.proposal.applySelected),
    );
    expect(applyBtn).toBeTruthy();
    applyBtn.click();
    await flushPromises();

    expect(httpPost).toHaveBeenCalledWith("/learning-paths/proposals/77/apply", {
      selectedOpIds: ["op-1"],
    });
    expect(onApplied).toHaveBeenCalledTimes(1);

    // Verify 409 conflict banner renders
    httpPost.mockRejectedValueOnce({ response: { status: 409 } });
    applyBtn.click();
    await flushPromises();
    expect(host.querySelector(".diff-conflict")).not.toBeNull();
    expect(host.textContent).toContain(zhCN.learningPathPage.proposal.conflictHint);

    wrapperApp.unmount();
  });
});
