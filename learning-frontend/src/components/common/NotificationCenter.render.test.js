import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createRouter, createMemoryHistory } from "vue-router";
import NotificationCenter from "./NotificationCenter.vue";
let app, host;
const flush = async () => {
  for (let i = 0; i < 20; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
async function mount() {
  const props = reactive({
    notifications: [
      { id: 1, type: "system", title: "System notice", read: false },
      {
        id: 2,
        type: "assignment",
        title: "Assignment notice",
        read: true,
        link: "/tasks",
      },
      { id: 3, type: "discussion", title: "Discussion notice", read: false },
      { id: 4, type: "unknown", title: "Unknown notice", read: true },
    ],
    onMarkRead: vi.fn(),
    onMarkAllRead: vi.fn(),
    onViewAll: vi.fn(),
  });
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ["/", "/tasks", "/notices"].map((path) => ({
      path,
      component: { render: () => null },
    })),
  });
  await router.push("/");
  await router.isReady();
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(NotificationCenter, props);
  app.use(router);
  app.mount(host);
  await flush();
  return { props, router };
}
afterEach(() => {
  app?.unmount();
  host?.remove();
  // Vue Transition can retain teleported leaving nodes until the next frame.
  document
    .querySelectorAll(".notification-panel")
    .forEach((panel) => panel.remove());
});
describe("NotificationCenter native Vue rendering", () => {
  it("renders all notification icon types including the unknown fallback and filters tabs", async () => {
    await mount();
    host.querySelector(".notification-trigger").click();
    await flush();
    const icons = [...document.querySelectorAll(".notification-icon svg")];
    expect(icons).toHaveLength(4);
    expect(icons[0].querySelectorAll("circle")).toHaveLength(2);
    expect(icons[1].querySelector("polyline")).not.toBeNull();
    expect(icons[2].querySelector("path")).not.toBeNull();
    expect(icons[3].querySelectorAll("circle")).toHaveLength(2);
    for (const icon of icons) {
      expect(icon.getAttribute("width")).toBe("20");
      expect(
        [...icon.children].every(
          (el) => el.namespaceURI === "http://www.w3.org/2000/svg",
        ),
      ).toBe(true);
    }
    document.querySelectorAll(".tab-btn")[2].click();
    await flush();
    expect(document.querySelectorAll(".notification-item")).toHaveLength(1);
    expect(document.querySelector(".notification-message").textContent).toBe(
      "Assignment notice",
    );
  });
  it("emits read intents, navigates and closes while preserving caller-owned read state", async () => {
    const { props, router } = await mount();
    expect(host.querySelector(".notification-badge").textContent.trim()).toBe(
      "2",
    );
    host.querySelector(".notification-trigger").click();
    await flush();
    document.querySelector(".notification-item").click();
    await flush();
    expect(props.onMarkRead).toHaveBeenCalledWith(1);
    expect(props.notifications[0].read).toBe(false);
    document.querySelector('[aria-label="全部已读"]').click();
    await flush();
    expect(props.onMarkAllRead).toHaveBeenCalledOnce();
    document.querySelectorAll(".notification-item")[1].click();
    await flush();
    expect(router.currentRoute.value.path).toBe("/tasks");
    expect(document.querySelector(".notification-backdrop")).toBeNull();
  });
  it("view-all emits and navigates, outside clicks close the reopened panel", async () => {
    const { props, router } = await mount();
    host.querySelector(".notification-trigger").click();
    await flush();
    document.querySelector(".view-all-btn").click();
    await flush();
    expect(props.onViewAll).toHaveBeenCalledOnce();
    expect(router.currentRoute.value.path).toBe("/notices");
    host.querySelector(".notification-trigger").click();
    await flush();
    document.body.dispatchEvent(
      new window.MouseEvent("click", { bubbles: true }),
    );
    await flush();
    expect(document.querySelector(".notification-backdrop")).toBeNull();
  });
});
