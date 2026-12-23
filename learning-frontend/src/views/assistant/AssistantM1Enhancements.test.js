import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import { createApp, h, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";

const apiMocks = vi.hoisted(() => ({
  listAssistantReferenceCandidates: vi.fn(),
  sendAssistantChat: vi.fn(),
}));

vi.mock("@/api/assistantApi", () => ({
  listAssistantReferenceCandidates: apiMocks.listAssistantReferenceCandidates,
  sendAssistantChat: apiMocks.sendAssistantChat,
}));

import AssistantReferencePicker from "./AssistantReferencePicker.vue";
import ResourceCompanionDrawer from "../resourceStudy/ResourceCompanionDrawer.vue";

const i18n = createI18n({
  legacy: false,
  locale: "zh-CN",
  messages: { "zh-CN": zhCN },
});

const mountedApps = [];

function mountComponent(component, props = {}) {
  const container = document.createElement("div");
  document.body.appendChild(container);
  const app = createApp({
    render() {
      return h(component, props);
    },
  });
  app.use(i18n);
  app.component("el-dialog", { template: "<div><slot /></div>" });
  app.mount(container);
  mountedApps.push({ app, container });
  return container;
}

describe("M1 AssistantReferencePicker & ResourceCompanionDrawer", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    while (mountedApps.length) {
      const { app, container } = mountedApps.pop();
      app.unmount();
      container.remove();
    }
  });

  it("renders pinned and per-turn chips and emits toggle-pin/remove", async () => {
    const onTogglePin = vi.fn();
    const onRemove = vi.fn();
    const root = mountComponent(AssistantReferencePicker, {
      courseId: 101,
      pinnedRefs: [{ type: "RESOURCE", refId: 12, title: "lecture03.pdf", pinned: true }],
      turnRefs: [{ type: "WRONG_QUESTION", refId: 55, title: "快排最坏复杂度", pinned: false }],
      onTogglePin,
      onRemove,
    });
    await nextTick();

    const chips = root.querySelectorAll(".ref-chip");
    expect(chips).toHaveLength(2);
    expect(chips[0].classList.contains("is-pinned")).toBe(true);
    expect(chips[1].classList.contains("is-pinned")).toBe(false);

    const buttons = chips[1].querySelectorAll("button");
    buttons[0].click();
    await nextTick();
    expect(onTogglePin).toHaveBeenCalledWith(expect.objectContaining({ refId: 55 }));

    buttons[1].click();
    await nextTick();
    expect(onRemove).toHaveBeenCalledWith(expect.objectContaining({ refId: 55 }));
  });

  it("sends readingContext with pageNumber and selectedText and emits jump-anchor on citation click", async () => {
    apiMocks.sendAssistantChat.mockResolvedValue({
      data: {
        data: {
          answer: "分治法将问题划分为子问题递归求解。",
          evidence: [
            { title: "lecture03.pdf", pageNumber: 7, resourceId: 12 },
          ],
        },
      },
    });
    const onJumpAnchor = vi.fn();
    const root = mountComponent(ResourceCompanionDrawer, {
      open: true,
      courseId: 101,
      resourceId: 12,
      resourceType: "PDF",
      pageNumber: 7,
      selectedText: "分治法核心思想",
      onJumpAnchor,
    });
    await nextTick();

    const input = root.querySelector(".companion-input");
    input.value = "什么是分治法？";
    input.dispatchEvent(new Event("input"));
    await nextTick();

    root.querySelector(".companion-send-btn").click();
    await new Promise((resolve) => setTimeout(resolve, 20));
    await nextTick();

    expect(apiMocks.sendAssistantChat).toHaveBeenCalledWith(
      expect.objectContaining({
        courseId: 101,
        message: "什么是分治法？",
        readingContext: expect.objectContaining({
          resourceId: 12,
          resourceType: "PDF",
          pageNumber: 7,
          selectedText: "分治法核心思想",
        }),
      }),
    );

    const citation = root.querySelector(".companion-citation-chip");
    expect(citation).not.toBeNull();
    expect(citation.textContent).toContain("P7");
    citation.click();
    await nextTick();
    expect(onJumpAnchor).toHaveBeenCalledWith({
      pageNumber: 7,
      timestampSeconds: undefined,
    });
  });
});
