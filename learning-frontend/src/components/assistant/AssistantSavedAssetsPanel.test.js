import { createApp } from "vue";
import { createI18n } from "vue-i18n";
import { afterEach, describe, expect, it } from "vitest";
import AssistantSavedAssetsPanel from "./AssistantSavedAssetsPanel.vue";

const messages = {
  zh: {
    assistant: {
      workspace: {
        savedAssets: {
          eyebrow: "保存资产",
          title: "已保存内容",
          description: "只保存服务端已持久化的最新回答。",
          refresh: "刷新",
          loading: "加载中",
          emptyTitle: "暂无保存内容",
          emptyDescription: "回答完成后可保存。",
          error: "加载失败",
          kind: {
            notebook: "笔记",
            question_bank_draft: "题库草稿",
          },
          status: {
            saved: "已保存",
            draft: "草稿",
          },
          sourceRequest: "请求 {requestId}",
          sourceTurn: "轮次 {turnId}",
          sourceUnknown: "来源待确认",
        },
      },
    },
  },
};

const render = (props = {}) => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(AssistantSavedAssetsPanel, props);
  app.use(createI18n({ legacy: false, locale: "zh", messages }));
  app.mount(host);
  return { host, unmount: () => app.unmount() };
};

describe("AssistantSavedAssetsPanel", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("renders an empty state", () => {
    const { host, unmount } = render({ assets: [] });

    expect(host.textContent).toContain("暂无保存内容");
    expect(host.textContent).toContain("回答完成后可保存。");

    unmount();
  });

  it("renders an error state", () => {
    const { host, unmount } = render({ error: "load" });

    expect(host.textContent).toContain("加载失败");
    expect(host.querySelector("[role='alert']")).toBeTruthy();

    unmount();
  });

  it("renders saved notebook and question-bank entries", () => {
    const { host, unmount } = render({
      assets: [
        {
          id: "1",
          kind: "NOTEBOOK",
          status: "SAVED",
          title: "Notebook",
          selectedText: "trusted answer",
          sourceRequestId: "turn-1",
          createdAt: "2026-08-16T10:00:00Z",
        },
        {
          id: "2",
          kind: "QUESTION_BANK_DRAFT",
          status: "DRAFT",
          title: "Draft",
          sourceTurnId: 92,
        },
      ],
    });

    expect(host.textContent).toContain("Notebook");
    expect(host.textContent).toContain("trusted answer");
    expect(host.textContent).toContain("请求 turn-1");
    expect(host.textContent).toContain("题库草稿");
    expect(host.textContent).toContain("轮次 92");

    unmount();
  });
});
