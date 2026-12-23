import { afterEach, expect, it, vi } from "vitest";
import { createApp, h, nextTick, ref } from "vue";
import { createPinia, disposePinia } from "pinia";
import { createMemoryHistory, createRouter } from "vue-router";
import i18n from "@/i18n";
import { useAuthStore } from "@/store/auth";
import { loadProtectedAsset } from "@/utils/protectedAsset";
import RecentCourses from "./RecentCourses.vue";

vi.mock("@/utils/protectedAsset", () => ({ loadProtectedAsset: vi.fn() }));
let app, host, pinia;
afterEach(() => {
  app?.unmount();
  if (pinia) disposePinia(pinia);
  host?.remove();
  vi.resetAllMocks();
});
const flush = async () => {
  await Promise.resolve();
  await nextTick();
};

it("cancels old account covers, discards late blobs and releases current covers on unmount", async () => {
  pinia = createPinia();
  const auth = useAuthStore(pinia);
  auth.applySession({
    accessToken: "fixture-a",
    profile: { id: 1, role: "STUDENT" },
  });
  let finishA;
  const revokeA = vi.fn(),
    revokeB = vi.fn();
  loadProtectedAsset
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finishA = resolve;
        }),
    )
    .mockResolvedValueOnce({ url: "blob:cover-b", revoke: revokeB });
  const courses = ref([
    { id: 7, name: "课程A", coverUrl: "/files/a.png", progress: 20 },
  ]);
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: "/", component: { render: () => null } },
      { path: "/courses", component: { render: () => null } },
      { path: "/course/:id", component: { render: () => null } },
    ],
  });
  await router.push("/");
  host = document.createElement("div");
  app = createApp({
    render: () => h(RecentCourses, { courses: courses.value }),
  });
  app.use(pinia).use(router).use(i18n).mount(host);
  const signalA = loadProtectedAsset.mock.calls[0][1].signal;
  auth.applySession({
    accessToken: "fixture-b",
    profile: { id: 2, role: "STUDENT" },
  });
  expect(signalA.aborted).toBe(true);
  expect(loadProtectedAsset).toHaveBeenCalledTimes(1);
  courses.value = [
    { id: 7, name: "课程B", coverUrl: "/files/b.png", progress: 30 },
  ];
  await nextTick();
  await flush();
  expect(host.querySelector(".course-cover img").getAttribute("src")).toBe(
    "blob:cover-b",
  );
  expect(host.querySelector("a.course-card").getAttribute("href")).toBe(
    "/course/7",
  );
  expect(host.querySelector("a.course-card button")).toBeNull();
  finishA({ url: "blob:cover-a", revoke: revokeA });
  await flush();
  expect(revokeA).toHaveBeenCalledOnce();
  expect(host.querySelector(".course-cover img").getAttribute("src")).toBe(
    "blob:cover-b",
  );
  const signalB = loadProtectedAsset.mock.calls[1][1].signal;
  app.unmount();
  app = null;
  expect(signalB.aborted).toBe(true);
  expect(revokeB).toHaveBeenCalledOnce();
});
