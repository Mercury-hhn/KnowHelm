import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import { createI18n } from "vue-i18n";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import Leaderboard from "./Leaderboard.vue";

const httpGet = vi.fn();

vi.mock("@/store/auth", () => ({
  useAuthStore: () => ({
    isAuthenticated: true,
    accountRevision: 0,
    profile: { id: 1 },
  }),
}));

vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => httpGet(...args),
  },
}));

vi.mock("@/utils/notify", () => ({
  default: {
    warning: vi.fn(),
  },
}));

const messages = {
  en: {
    leaderboardPage: {
      actions: { retry: "Retry" },
      currentUser: "You",
      empty: {
        description: "No rankings yet.",
        title: "No rankings",
      },
      error: {
        description: "Leaderboard failed.",
        title: "Unable to load",
      },
      fallback: {
        cohortDescription: "Cohort progress",
        cohortLabel: "Cohort",
        coursesDescription: "Enrolled courses",
        coursesLabel: "Courses",
        durationDescription: "Study duration",
        durationLabel: "Duration",
        progressDescription: "Average progress",
        progressLabel: "Progress",
      },
      hints: {
        catchUp: "Keep going",
        leading: "Leading",
        steady: "Steady",
      },
      loading: "Loading",
      metrics: {
        duration: "Duration",
        progress: "Progress",
        score: "Score",
      },
      notes: [],
      panels: {
        notesEyebrow: "Notes",
        notesTitle: "Notes",
        positionEmpty: "No position",
        positionEyebrow: "Position",
        positionTitle: "Your position",
      },
      periods: {
        all: "All",
        monthly: "Monthly",
        weekly: "Weekly",
      },
      rankLabel: "Rank {rank}",
      scopes: {
        class: "Class",
        course: "Course",
        global: "Global",
      },
      subtitle: "Learning standings",
      title: "Leaderboard",
      trend: {
        down: "Down {value}",
        flat: "Flat",
        up: "Up {value}",
      },
      valueLabels: {
        rank: "Rank",
        trend: "Trend",
        value: "Value",
      },
    },
  },
};

const flushPromises = async () => {
  for (let index = 0; index < 8; index += 1) {
    await Promise.resolve();
    await nextTick();
  }
};

const mountLeaderboard = async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(Leaderboard, { title: "Leaderboard", type: "global" });
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages,
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.mount(host);
  await flushPromises();
  return { app, host };
};

describe("Leaderboard avatar resilience", () => {
  beforeEach(() => {
    httpGet.mockImplementation((url) => {
      if (url === "/api/leaderboard/global") {
        return Promise.resolve({
          data: {
            data: {
              currentUser: null,
              rankings: [
                {
                  avatar:
                    "https://api.dicebear.com/9.x/initials/svg?seed=Alice",
                  rank: 1,
                  trend: 0,
                  userId: 1,
                  username: "Alice Chen",
                  value: 98,
                },
                {
                  avatar: "/uploads/avatars/broken.png",
                  rank: 2,
                  trend: 0,
                  userId: 2,
                  username: "Beta Name",
                  value: 91,
                },
                {
                  avatar:
                    "https://api.dicebear.com/9.x/initials/svg?seed=Zhang",
                  rank: 3,
                  trend: 0,
                  userId: 3,
                  username: "张三",
                  value: 88,
                },
              ],
            },
          },
        });
      }
      return Promise.resolve({ data: { data: {} } });
    });
  });

  afterEach(() => {
    document.body.innerHTML = "";
    vi.restoreAllMocks();
  });

  it("does not request third-party avatars and falls back after same-origin image failure", async () => {
    const { app, host } = await mountLeaderboard();

    const avatars = Array.from(host.querySelectorAll('[role="img"]'));
    const externalAvatar = avatars.find(
      (avatar) => avatar.getAttribute("aria-label") === "Alice Chen",
    );
    const sameOriginAvatar = avatars.find(
      (avatar) => avatar.getAttribute("aria-label") === "Beta Name",
    );
    const cjkAvatar = avatars.find(
      (avatar) => avatar.getAttribute("aria-label") === "张三",
    );

    expect(externalAvatar?.querySelector("img")).toBeNull();
    expect(externalAvatar?.textContent).toContain("AC");
    expect(cjkAvatar?.querySelector("img")).toBeNull();
    expect(cjkAvatar?.textContent?.trim()).toBe("张");

    const sameOriginImage = sameOriginAvatar?.querySelector("img");
    expect(sameOriginImage?.getAttribute("src")).toBe(
      "/uploads/avatars/broken.png",
    );

    sameOriginImage?.dispatchEvent(new window.Event("error"));
    await nextTick();

    expect(sameOriginAvatar?.querySelector("img")).toBeNull();
    expect(sameOriginAvatar?.textContent).toContain("BN");

    app.unmount();
  });

  it("caps initials text inside fixed avatars for 200% text rendering", () => {
    const source = readFileSync(
      join(process.cwd(), "src", "components", "Leaderboard.vue"),
      "utf8",
    ).replace(/\r\n/g, "\n");

    expect(source).toContain(
      ".leaderboard-podium__avatar span,\n.leaderboard-row__avatar span {",
    );
    expect(source).toContain("font-size: min(1rem, 18px);");
    expect(source).toContain("font-size: min(0.9rem, 16px);");
    expect(source).toContain("max-width: calc(100% - 4px);");
    expect(source).toContain("line-height: 1;");
    expect(source).toContain("overflow-wrap: anywhere;");
    expect(source).toContain('return Array.from(name).slice(0, 1).join("");');
  });
});
