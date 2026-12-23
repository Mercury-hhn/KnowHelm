import { createApp, defineComponent, h } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import UiCard from "./UiCard.vue";

const mounted = [];

const mountCard = (onCardClick) => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(
    defineComponent({
      setup() {
        return () =>
          h(
            UiCard,
            { interactive: true, onClick: onCardClick },
            {
              default: () =>
                h("button", { type: "button", class: "nested-action" }, "收藏"),
            },
          );
      },
    }),
  );
  app.mount(host);
  mounted.push({ app, host });
  return host;
};

afterEach(() => {
  while (mounted.length) {
    const { app, host } = mounted.pop();
    app.unmount();
    host.remove();
  }
});

describe("UiCard keyboard interaction", () => {
  it("ignores Enter and Space events bubbling from nested controls", () => {
    const onCardClick = vi.fn();
    const host = mountCard(onCardClick);
    const card = host.querySelector(".ui-card");
    const nestedAction = host.querySelector(".nested-action");

    nestedAction.dispatchEvent(
      new window.KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
    );
    nestedAction.dispatchEvent(
      new window.KeyboardEvent("keydown", { key: " ", bubbles: true }),
    );

    expect(onCardClick).not.toHaveBeenCalled();

    card.dispatchEvent(
      new window.KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
    );
    expect(onCardClick).toHaveBeenCalledTimes(1);
  });
});
