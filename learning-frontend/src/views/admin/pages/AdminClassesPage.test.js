import { createApp, nextTick } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AdminClassesPage from "./AdminClassesPage.vue";
import http from "../../../api/http";

vi.mock("../../../api/http", () => ({
  default: {
    get: vi.fn(),
    delete: vi.fn(),
  },
}));

vi.mock("../../../utils/notify", () => ({
  default: {
    success: vi.fn(),
    error: vi.fn(),
  },
}));

vi.mock("vue-i18n", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    useI18n: () => ({
      t: (key, params) => (params ? `${key}:${JSON.stringify(params)}` : key),
    }),
  };
});

const flushPromises = () => new Promise((resolve) => setTimeout(resolve, 0));

function mountPage() {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(AdminClassesPage);
  app.directive("loading", {});
  app.component("AdminPageShell", {
    props: ["title", "description", "kicker", "compact"],
    template: "<section><slot /></section>",
  });
  app.component("ElInput", {
    props: ["modelValue", "placeholder", "clearable"],
    emits: ["update:modelValue", "input"],
    template:
      '<input :value="modelValue" :placeholder="placeholder" @input="$emit(\'input\')" />',
  });
  app.component("ElTable", {
    props: ["data"],
    template:
      '<table><tbody><tr v-for="row in data" :key="row.id"><td>{{ row.name }}</td></tr></tbody></table>',
  });
  app.component("ElTableColumn", {
    template: "<slot />",
  });
  app.component("ElPagination", {
    props: ["total"],
    template: '<nav class="pagination-total">总量 {{ total }}</nav>',
  });
  app.mount(host);
  return { app, host };
}

describe("AdminClassesPage", () => {
  afterEach(() => {
    document.body.innerHTML = "";
    vi.clearAllMocks();
  });

  beforeEach(() => {
    http.get.mockResolvedValue({
      data: {
        data: {
          total: 0,
          records: [
            {
              id: 1,
              name: "一班",
              teacherName: "王老师",
              memberCount: 12,
              inviteCode: "A1",
            },
            {
              id: 2,
              name: "二班",
              teacherName: "李老师",
              memberCount: 16,
              inviteCode: "B2",
            },
            {
              id: 3,
              name: "三班",
              teacherName: "赵老师",
              memberCount: 8,
              inviteCode: "C3",
            },
            {
              id: 4,
              name: "四班",
              teacherName: "钱老师",
              memberCount: 10,
              inviteCode: "D4",
            },
          ],
        },
      },
    });
  });

  it("falls back to the displayed record count when the backend total is lower", async () => {
    const { app, host } = mountPage();
    await flushPromises();
    await nextTick();

    expect(host.textContent).toContain("总量 4");
    expect(host.textContent).not.toContain("总量 0");

    app.unmount();
  });
});
