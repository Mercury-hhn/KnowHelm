import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h } from "vue";
import App from "./App.vue";

const observed = [];
vi.mock("./components/AppLayout.vue", () => ({
  default: defineComponent({
    setup() {
      observed.push(document.documentElement.dataset.theme);
      return () => null;
    },
  }),
}));
vi.mock("./components/PwaInstallPrompt.vue", () => ({
  default: { render: () => null },
}));

let app;
afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
  document.documentElement.removeAttribute("data-theme");
  document.documentElement.classList.remove("dark");
  localStorage.removeItem("app-theme");
  observed.length = 0;
  vi.unstubAllGlobals();
});

describe("root theme lifecycle", () => {
  it.each([
    ["dark", false],
    [null, true],
  ])(
    "initializes saved %s / systemDark %s before child layout setup",
    (saved, systemDark) => {
      if (saved) localStorage.setItem("app-theme", saved);
      const media = {
        matches: systemDark,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
      };
      vi.stubGlobal("matchMedia", () => media);
      const host = document.createElement("div");
      document.body.appendChild(host);
      app = createApp(App);
      app.component("ElConfigProvider", {
        props: { locale: Object },
        setup:
          (_, { slots }) =>
          () =>
            h("div", slots.default?.()),
      });
      app.mount(host);
      expect(observed).toEqual(["dark"]);
      expect(document.documentElement.classList.contains("dark")).toBe(true);
      app.unmount();
      app = undefined;
      expect(media.removeEventListener).toHaveBeenCalledTimes(1);
    },
  );
});
