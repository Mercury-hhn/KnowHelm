import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";

const loadProtectedAsset = vi.fn();

vi.mock("@/utils/protectedAsset", () => ({
  loadProtectedAsset: (...args) => loadProtectedAsset(...args),
}));

const ElDialogStub = {
  props: ["modelValue", "title", "width"],
  template: '<div v-if="modelValue" class="el-dialog-stub"><slot /></div>',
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

describe("M4 PDF figure UI components", () => {
  let host;

  beforeEach(() => {
    vi.clearAllMocks();
    host = document.createElement("div");
    document.body.appendChild(host);
  });

  afterEach(() => {
    host.remove();
  });

  it("ProtectedFigureThumb loads protected blob URL, renders img-frame, and revokes on unmount", async () => {
    const revoke = vi.fn();
    loadProtectedAsset.mockResolvedValue({ url: "blob:mock-fig-1", revoke });

    const { default: ProtectedFigureThumb } = await import("@/components/ui/ProtectedFigureThumb.vue");
    const app = createApp({
      render: () =>
        h(ProtectedFigureThumb, {
          src: "/api/rag/figures/42/image",
          caption: "图 1 二叉树遍历示意图",
          pageNumber: 3,
          compact: true,
        }),
    });
    app.use(createTestI18n());
    app.component("ElDialog", ElDialogStub);
    app.mount(host);
    await flushPromises();

    expect(loadProtectedAsset).toHaveBeenCalledWith("/api/rag/figures/42/image");
    const img = host.querySelector("img");
    expect(img).not.toBeNull();
    expect(img.getAttribute("src")).toBe("blob:mock-fig-1");
    expect(host.textContent).toContain("3");

    app.unmount();
    expect(revoke).toHaveBeenCalledTimes(1);
  });

  it("ProtectedFigureThumb displays fallback state when asset fetch fails", async () => {
    loadProtectedAsset.mockRejectedValue(new Error("403 forbidden"));

    const { default: ProtectedFigureThumb } = await import("@/components/ui/ProtectedFigureThumb.vue");
    const app = createApp({
      render: () =>
        h(ProtectedFigureThumb, {
          src: "/api/rag/figures/99/image",
          caption: "未授权配图",
        }),
    });
    app.use(createTestI18n());
    app.component("ElDialog", ElDialogStub);
    app.mount(host);
    await flushPromises();

    expect(host.querySelector("img")).toBeNull();
    expect(host.textContent).toContain(zhCN.common.figure.unavailable);
    app.unmount();
  });

  it("EvidenceCards renders figure thumbs without triggering card open click when clicking thumbnail", async () => {
    loadProtectedAsset.mockResolvedValue({ url: "blob:mock-fig-2", revoke: vi.fn() });

    const { default: EvidenceCards } = await import("@/components/ui/EvidenceCards.vue");
    const onOpen = vi.fn();
    const app = createApp({
      render: () =>
        h(EvidenceCards, {
          items: [
            {
              type: "rag_chunk",
              sourceId: 12,
              title: "算法导论.pdf",
              snippet: "红黑树旋转过程如图所示",
              documentId: 5,
              pageNumber: 7,
              figures: [
                {
                  id: 71,
                  pageNumber: 7,
                  caption: "图 7-1 左旋",
                  imageUrl: "/api/rag/figures/71/image",
                },
              ],
            },
          ],
          onOpen,
        }),
    });
    app.use(createTestI18n());
    app.component("ElDialog", ElDialogStub);
    app.mount(host);
    await flushPromises();

    const thumbBtn = host.querySelector(".figure-thumb");
    expect(thumbBtn).not.toBeNull();
    thumbBtn.click();
    await flushPromises();
    expect(onOpen).not.toHaveBeenCalled();

    const cardBtn = host.querySelector(".evidence-cards__item");
    cardBtn.click();
    expect(onOpen).toHaveBeenCalledTimes(1);
    app.unmount();
  });
});
