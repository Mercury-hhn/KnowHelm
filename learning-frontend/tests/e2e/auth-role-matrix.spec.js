import { expect, test } from "@playwright/test";
import { fulfillApi, seedSession } from "./helpers";

const escapeRegExp = (value) => value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

const roleCases = [
  {
    role: "STUDENT",
    nickname: "学生甲",
    route: "/teach/classes",
    expectedPath: "/",
  },
  {
    role: "STUDENT",
    nickname: "学生甲",
    route: "/admin/users",
    expectedPath: "/",
  },
  {
    role: "TEACHER",
    nickname: "教师乙",
    route: "/admin/users",
    expectedPath: "/teach/overview",
  },
  {
    role: "TEACHER",
    nickname: "教师乙",
    route: "/quiz/42/attempt",
    expectedPath: "/teach/overview",
  },
  {
    role: "ADMIN",
    nickname: "管理员丙",
    route: "/teach/classes",
    expectedPath: "/admin/dashboard",
  },
  {
    role: "ADMIN",
    nickname: "管理员丙",
    route: "/assistant",
    expectedPath: "/admin/dashboard",
  },
  {
    role: "PENDING",
    nickname: "待分配用户",
    route: "/courses",
    expectedPath: "/onboarding",
  },
  {
    role: "PENDING",
    nickname: "待分配用户",
    route: "/admin/users",
    expectedPath: "/onboarding",
  },
];

test.describe("role guard matrix", () => {
  for (const { role, nickname, route, expectedPath } of roleCases) {
    test(`${role} is redirected away from unauthorized ${route}`, async ({
      page,
    }) => {
      await seedSession(page, {
        id: 90 + roleCases.findIndex((item) => item.role === role),
        username: `${role.toLowerCase()}_guard`,
        nickname,
        role,
      });

      await page.route("**/*", async (apiRoute) => {
        const pathname = new URL(apiRoute.request().url()).pathname;
        if (!pathname.startsWith("/api/")) {
          return apiRoute.continue();
        }
        return fulfillApi(apiRoute, { records: [], total: 0 });
      });

      await page.goto(route);

      await expect(page).toHaveURL(
        new RegExp(`${escapeRegExp(expectedPath)}$`),
      );
      await expect(page).not.toHaveURL(new RegExp(`${escapeRegExp(route)}$`));
    });
  }
});
