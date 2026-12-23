import { createApp, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import PwaInstallPrompt from "./PwaInstallPrompt.vue";

const messages = {
  zh: {
    sharedComponents: {
      pwa: {
        title: "安装知航学苑",
        description: "添加到主屏幕，获得更好体验",
        install: "安装",
        later: "稍后",
      },
    },
  },
};

const render = () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(PwaInstallPrompt);
  app.use(createI18n({ legacy: false, locale: "zh", messages }));
  app.mount(host);
  return { host, app };
};

describe("PwaInstallPrompt", () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    document.body.innerHTML = "";
  });

  it("shows after beforeinstallprompt and hides after dismissal", async () => {
    const { host, app } = render();
    const promptEvent = new window.Event("beforeinstallprompt");
    const userChoice = Promise.resolve({ outcome: "accepted" });
    Object.defineProperty(promptEvent, "preventDefault", {
      value: () => {},
    });
    Object.defineProperty(promptEvent, "prompt", {
      value: () => {},
    });
    Object.defineProperty(promptEvent, "userChoice", {
      value: userChoice,
    });

    window.dispatchEvent(promptEvent);
    await vi.advanceTimersByTimeAsync(3100);
    await nextTick();

    expect(host.textContent).toContain("安装知航学苑");
    expect(host.textContent).toContain("添加到主屏幕，获得更好体验");

    host
      .querySelector(".btn-dismiss")
      ?.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
    await vi.advanceTimersByTimeAsync(300);
    await nextTick();

    expect(host.querySelector(".pwa-install-prompt")).toBeNull();

    app.unmount();
  });
});
