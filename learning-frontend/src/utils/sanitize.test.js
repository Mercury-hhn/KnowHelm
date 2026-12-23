import { describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import { ElSkeleton } from "element-plus";
import GuidedLearningPanel from "@/components/GuidedLearningPanel.vue";
const get = vi.fn(),
  post = vi.fn();
vi.mock("@/api/http", () => ({
  default: { get: (...a) => get(...a), post: (...a) => post(...a) },
}));
import { sanitizeHtml } from "./sanitize";
describe("HTML sanitizer inert parsing", () => {
  it("keeps safe formatting and relative citation links", () => {
    expect(
      sanitizeHtml(
        '<p class="answer"><strong>Evidence</strong><a href="/course/501" title="source">Read</a></p>',
      ),
    ).toBe(
      '<p class="answer"><strong>Evidence</strong><a href="/course/501" title="source">Read</a></p>',
    );
  });
  it("removes executable elements, handlers and unsafe protocols", () => {
    const div = document.createElement("div");
    div.innerHTML = sanitizeHtml(
      '<img src=x onerror="window.__unsafe=true"><p onclick="alert(1)">Text <a href="javascript:alert(1)">bad</a></p><svg onload="alert(2)"></svg>',
    );
    expect(
      div.querySelector("img,svg,[onerror],[onclick],[onload],[href]"),
    ).toBeNull();
    expect(div.textContent).toBe("Text bad");
  });
});

it("GuidedLearningPanel keeps allowed explanation markup through the shared sanitizer", async () => {
  get.mockResolvedValue({
    data: { data: { points: [{ name: "Observed point" }] } },
  });
  post.mockResolvedValue({
    data: {
      data: {
        content:
          '<h4>Evidence</h4><p><em>Recorded text</em><a href="/course/501">Source</a><img src=x onerror="alert(1)"></p>',
      },
    },
  });
  const host = document.createElement("div");
  document.body.append(host);
  const panelProps = { sectionId: 41, visible: true };
  const app = createApp(GuidedLearningPanel, panelProps);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      missingWarn: false,
      messages: { en: {} },
    }),
  );
  app.component("ElSkeleton", ElSkeleton);
  try {
    app.mount(host);
    for (let i = 0; i < 8; i++) {
      await Promise.resolve();
      await nextTick();
    }
    host.querySelector(".kp-card").click();
    for (let i = 0; i < 8; i++) {
      await Promise.resolve();
      await nextTick();
    }
    expect(host.querySelector(".explanation-content em").textContent).toBe(
      "Recorded text",
    );
    expect(
      host.querySelector(".explanation-content a").getAttribute("href"),
    ).toBe("/course/501");
    expect(host.querySelector(".explanation-content img")).toBeNull();
  } finally {
    app.unmount();
    host.remove();
  }
});
