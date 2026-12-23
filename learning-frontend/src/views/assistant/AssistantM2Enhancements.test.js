import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";
import AssistantMemoryPanel from "@/components/assistant/AssistantMemoryPanel.vue";

const i18n = createI18n({
  legacy: false,
  locale: "zh-CN",
  messages: { "zh-CN": zhCN },
});

const mountedApps = [];

function mountComponent(component, props = {}) {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const state = reactive(props);
  const app = createApp({
    render: () => h(component, state),
  });
  app.use(i18n);
  app.mount(host);
  mountedApps.push({ app, host });
  return { app, host, state };
}

describe("M2 Three-Layer Memory & Evidence Traceability", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    while (mountedApps.length) {
      const { app, host } = mountedApps.pop();
      app.unmount();
      host.remove();
    }
  });

  it("renders L2/L3/L1 tabs, expandable evidence drawer, and emits synthesize and trace jump", async () => {
    const onSynthesize = vi.fn();
    const onRefreshTraces = vi.fn();
    const onJumpEvidence = vi.fn();

    const { host } = mountComponent(AssistantMemoryPanel, {
      activeCourseId: 7,
      scope: "COURSE",
      status: "ALL",
      memories: [
        {
          id: "m2",
          content: "递归优先从边界条件切入讲解",
          status: "ACTIVE",
          scopeType: "COURSE",
          memoryLayer: "L2",
          sourceSessionId: 11,
          sourceTurnId: "t-1",
          evidenceIds: [{ type: "SESSION_TURN", sessionId: 11, turnId: "t-1" }],
          createdAt: "2026-12-01T10:00:00Z",
          useCount: 2,
        },
        {
          id: "m3",
          content: "【课程学习画像】先讲例题与递归边界",
          status: "SUGGESTION",
          scopeType: "COURSE",
          memoryLayer: "L3",
          evidenceIds: [{ type: "L2_MEMORY", memoryId: "m2", sessionId: 11 }],
          createdAt: "2026-12-01T11:00:00Z",
          useCount: 0,
        },
      ],
      l1Traces: [
        {
          traceId: "WQ:1",
          traceType: "WRONG_QUESTION",
          courseId: 7,
          title: "快速排序最坏复杂度",
          snippet: "O(n^2)",
          refId: 1,
          createdAt: "2026-12-01T09:00:00Z",
        },
      ],
      onSynthesize,
      onRefreshTraces,
      onJumpEvidence,
    });
    await nextTick();

    // L2 tab active initially
    expect(host.textContent).toContain("递归优先从边界条件切入讲解");
    expect(host.textContent).not.toContain("【课程学习画像】");

    // Expand evidence drawer on L2 card
    const toggle = host.querySelector(".memory-evidence-toggle");
    expect(toggle).not.toBeNull();
    toggle.click();
    await nextTick();
    const jumpBtn = host.querySelector(".memory-evidence-jump");
    expect(jumpBtn).not.toBeNull();
    jumpBtn.click();
    await nextTick();
    expect(onJumpEvidence).toHaveBeenCalledWith(
      expect.objectContaining({ sessionId: 11 }),
    );

    // Switch to L3 tab and trigger synthesis
    const tabs = Array.from(host.querySelectorAll(".assistant-memory-panel__tab"));
    tabs[1].click();
    await nextTick();
    expect(host.textContent).toContain("【课程学习画像】先讲例题与递归边界");
    const synthBtn = Array.from(host.querySelectorAll("button")).find((b) =>
      b.textContent.includes("生成课程画像建议"),
    );
    expect(synthBtn).toBeTruthy();
    synthBtn.click();
    expect(onSynthesize).toHaveBeenCalledTimes(1);

    // Switch to L1 tab and click jump on wrong question trace
    tabs[2].click();
    await nextTick();
    expect(onRefreshTraces).toHaveBeenCalledTimes(1);
    expect(host.textContent).toContain("快速排序最坏复杂度");
    host.querySelector(".memory-trace-jump").click();
    expect(onJumpEvidence).toHaveBeenLastCalledWith(
      expect.objectContaining({ traceType: "WRONG_QUESTION" }),
    );
  });
});
