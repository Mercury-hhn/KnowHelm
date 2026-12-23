import { beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";

vi.mock("nprogress", () => ({
  default: {
    configure: vi.fn(),
    start: vi.fn(),
    done: vi.fn(),
  },
}));

vi.mock("nprogress/nprogress.css", () => ({}));

// Every test re-imports the router (vi.resetModules) and navigation lazy-loads
// page components. Alone this file takes ~5s, but under full-suite parallel
// load single tests exceeded the 5s default timeout, so allow more time.
vi.setConfig({ testTimeout: 30_000, hookTimeout: 30_000 });

// Route guards are under test, not the login page: stub its heavy component.
vi.mock("../views/Login.vue", () => ({
  default: { name: "LoginStub", render: () => null },
}));

const resetRouter = async (router) => {
  if (router.currentRoute.value.path !== "/") {
    await router.replace("/");
  }
};

const signInAs = async (role) => {
  const { useAuthStore } = await import("../store/auth");
  const auth = useAuthStore();
  auth.setToken(`test-${role.toLowerCase()}`, Date.now() + 60_000);
  auth.setProfile({ id: 1, role });
  return auth;
};

const setReducedMotion = (matches) => {
  Object.defineProperty(window, "matchMedia", {
    configurable: true,
    value: vi.fn((query) => ({
      matches: query === "(prefers-reduced-motion: reduce)" ? matches : false,
      media: query,
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  });
};

describe("router role workspace entries", () => {
  let router;

  beforeEach(async () => {
    vi.resetModules();
    Object.defineProperty(window, "scrollTo", {
      value: vi.fn(),
      writable: true,
    });
    Object.defineProperty(document.documentElement, "scrollTo", {
      configurable: true,
      value: vi.fn(),
    });
    Object.defineProperty(window, "requestAnimationFrame", {
      configurable: true,
      value: (callback) => callback(),
    });
    setReducedMotion(false);
    window.localStorage.clear();
    window.sessionStorage.clear();
    setActivePinia(createPinia());
    router = (await import("./index")).default;
    await resetRouter(router);
  });

  it("keeps the admin route bridge legacy URL inside the admin layout instead of falling through to 404", () => {
    const resolved = router.resolve("/admin/route-bridge");

    expect(resolved.name).not.toBe("NotFound");
    expect(resolved.matched.some((record) => record.path === "/admin")).toBe(
      true,
    );
    expect(resolved.matched.at(-1)?.path).toBe("/admin/route-bridge");
  });

  it("redirects role workspace roots to their dashboard pages for the correct shell", async () => {
    await signInAs("ADMIN");
    await router.push("/admin");
    expect(router.currentRoute.value.fullPath).toBe("/admin/dashboard");

    await signInAs("TEACHER");
    await router.push("/teach");
    expect(router.currentRoute.value.fullPath).toBe("/teach/overview");
  });

  it("preserves role-home redirects from login and unauthorized role guards", async () => {
    await signInAs("TEACHER");
    await router.push("/login?returnTo=/teach/classes");
    expect(router.currentRoute.value.fullPath).toBe("/teach/classes");

    await router.push("/admin/route-bridge");
    expect(router.currentRoute.value.fullPath).toBe("/teach/overview");
  });

  it("carries protected legacy URLs through the login returnTo query for unauthenticated users", async () => {
    await router.push("/admin/route-bridge?tab=links");

    expect(router.currentRoute.value.path).toBe("/login");
    expect(router.currentRoute.value.query.returnTo).toBe(
      "/admin/route-bridge?tab=links",
    );
  });

  it("marks peer review submit and resource study detail routes as immersive shells", () => {
    const peerReviewSubmit = router.resolve("/peer-reviews/1/submit");
    const resourceStudyDetail = router.resolve(
      "/resources/audit/resource-study-placeholder.pdf",
    );
    const quizAttempt = router.resolve("/quiz/42/attempt");

    expect(
      peerReviewSubmit.matched.some((record) => record.meta?.immersive),
    ).toBe(true);
    expect(
      resourceStudyDetail.matched.some((record) => record.meta?.immersive),
    ).toBe(true);
    expect(quizAttempt.matched.some((record) => record.meta?.immersive)).toBe(
      false,
    );
  });

  it("keeps route scroll smooth by default and instant for reduced motion", async () => {
    await router.options.scrollBehavior({}, {}, null);
    expect(document.documentElement.scrollTo).toHaveBeenLastCalledWith({
      left: 0,
      top: 0,
      behavior: "smooth",
    });

    document.documentElement.scrollTo.mockClear();
    setReducedMotion(true);

    await router.options.scrollBehavior({}, {}, null);
    expect(document.documentElement.scrollTo).toHaveBeenLastCalledWith({
      left: 0,
      top: 0,
      behavior: "auto",
    });
  });
  it("keeps a pending server identity on onboarding and returns settled identities to their home", async () => {
    const auth = await signInAs("PENDING");
    await router.push("/courses");
    expect(router.currentRoute.value.path).toBe("/onboarding");
    auth.setProfile({ id: 1, role: "TEACHER" });
    await router.push("/login?returnTo=%2F%2Fevil.example");
    expect(router.currentRoute.value.path).toBe("/teach/overview");
    await router.push("/onboarding");
    expect(router.currentRoute.value.path).toBe("/teach/overview");
  });
  it("still guards an otherwise valid return target against the authenticated role", async () => {
    await signInAs("STUDENT");
    await router.push("/login?returnTo=%2Fadmin%2Fdashboard");
    expect(router.currentRoute.value.path).toBe("/");
  });
});
