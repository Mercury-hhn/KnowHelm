import { afterEach, describe, expect, it } from "vitest";
import { createApp, h, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import AssistantMemoryPanel from "./AssistantMemoryPanel.vue";

const messages = {
  en: {
    assistant: {
      workspace: {
        memory: {
          eyebrow: "Memory control",
          title: "Auditable study memory",
          description: "Review suggestions.",
          refresh: "Refresh memories",
          scopeLabel: "Scope",
          statusLabel: "Status",
          loading: "Loading memories",
          emptyTitle: "No memories yet",
          emptyDescription: "Confirmed cues will appear here.",
          error: "Memory did not load.",
          operationFailed: "Memory operation failed.",
          scope: {
            course: "Current course",
            account: "Account preference",
          },
          status: {
            all: "All",
            suggestion: "Suggestion",
            active: "Active",
            disabled: "Disabled",
            deactivated: "Deactivated",
          },
          source: "Source",
          sourceSession: "Session {sessionId}",
          sourceMessage: "Message {messageId}",
          sourceTurn: "Turn {turnId}",
          sourceUnknown: "No source reference",
          created: "Created",
          usage: "Usage",
          usageCount: "{count} uses",
          neverUsed: "Never used",
          confirm: "Confirm",
          edit: "Edit",
          disable: "Disable",
          enable: "Enable",
          delete: "Delete",
          clear: "Clear",
          contentLabel: "Content",
          cancel: "Cancel",
          save: "Save",
        },
      },
    },
  },
};

const mountedApps = [];
const mountPanel = (initialProps) => {
  const props = reactive(initialProps);
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp({ render: () => h(AssistantMemoryPanel, props) });
  app.use(createI18n({ legacy: false, locale: "en", messages }));
  app.mount(host);
  mountedApps.push(app);
  return { app, host, props };
};

describe("AssistantMemoryPanel", () => {
  afterEach(() => {
    mountedApps.splice(0).forEach((app) => app.unmount());
    document.body.innerHTML = "";
  });

  it("renders memory scope, status, source and action controls", async () => {
    const { host } = mountPanel({
      activeCourseId: 7,
      memories: [
        {
          id: "m1",
          content: "Use worked examples before abstract definitions.",
          status: "SUGGESTION",
          scopeType: "COURSE",
          sourceTurnId: "t4",
          createdAt: "2026-08-15T08:00:00Z",
          useCount: 0,
        },
      ],
      scope: "COURSE",
      status: "ALL",
    });

    expect(host.textContent).toContain(
      "Use worked examples before abstract definitions.",
    );
    expect(host.textContent).toContain("Current course");
    expect(host.textContent).toContain("Suggestion");
    expect(host.textContent).toContain("Turn t4");
    expect(host.textContent).toContain("Confirm");
  });

  it("emits confirm and edit payloads for a suggestion", async () => {
    const emitted = { confirm: [], edit: [] };
    const { host } = mountPanel({
      activeCourseId: 7,
      memories: [
        {
          id: "m1",
          content: "Use examples.",
          status: "SUGGESTION",
          scopeType: "COURSE",
        },
      ],
      scope: "COURSE",
      status: "ALL",
      onConfirm: (memory) => emitted.confirm.push(memory),
      onEdit: (payload) => emitted.edit.push(payload),
    });

    const buttons = Array.from(host.querySelectorAll("button"));
    buttons.find((button) => button.textContent.includes("Confirm")).click();
    buttons.find((button) => button.textContent.includes("Edit")).click();
    await nextTick();

    const textarea = host.querySelector("textarea");
    textarea.value = "Use two worked examples first.";
    textarea.dispatchEvent(new window.Event("input"));
    host
      .querySelector("form")
      .dispatchEvent(new window.Event("submit", { cancelable: true }));

    expect(emitted.confirm[0].id).toBe("m1");
    expect(emitted.edit[0]).toMatchObject({
      content: "Use two worked examples first.",
    });
  });

  it("emits enable for a deactivated memory", () => {
    const emitted = { enable: [] };
    const { host } = mountPanel({
      activeCourseId: 7,
      memories: [
        {
          id: "m2",
          content: "Ask for chapter-level checkpoints.",
          status: "DEACTIVATED",
          scopeType: "COURSE",
        },
      ],
      scope: "COURSE",
      status: "DEACTIVATED",
      onEnable: (memory) => emitted.enable.push(memory),
    });

    const buttons = Array.from(host.querySelectorAll("button"));
    buttons.find((button) => button.textContent.includes("Enable")).click();

    expect(emitted.enable[0].id).toBe("m2");
  });

  it("keeps a failed edit for retry and closes only after a successful save", async () => {
    const emitted = [];
    const { host, props } = mountPanel({
      activeCourseId: 7,
      scope: "COURSE",
      memories: [
        {
          id: "m1",
          content: "Use examples.",
          status: "ACTIVE",
          scopeType: "COURSE",
        },
      ],
      itemBusy: {},
      itemErrors: {},
      onEdit: (payload) => {
        emitted.push(payload);
        props.itemBusy = { m1: true };
        props.itemErrors = {};
      },
    });
    Array.from(host.querySelectorAll("button"))
      .find((button) => button.textContent.includes("Edit"))
      .click();
    await nextTick();
    const textarea = host.querySelector("textarea");
    textarea.value = "Use two examples first.";
    textarea.dispatchEvent(new window.Event("input"));
    const submit = () =>
      host
        .querySelector("form")
        .dispatchEvent(new window.Event("submit", { cancelable: true }));
    submit();
    await nextTick();
    expect(textarea.disabled).toBe(true);
    expect(host.querySelector("form").getAttribute("aria-busy")).toBe("true");
    submit();
    expect(emitted).toHaveLength(1);
    props.itemErrors = { m1: "failed" };
    props.itemBusy = { m1: false };
    await nextTick();
    expect(host.querySelector("textarea").value).toBe(
      "Use two examples first.",
    );
    expect(host.querySelector("[role='alert']").textContent).toContain(
      "Memory operation failed.",
    );
    submit();
    await nextTick();
    props.memories = [{ ...props.memories[0], content: emitted[1].content }];
    props.itemBusy = { m1: false };
    await nextTick();
    expect(host.querySelector("form")).toBeNull();
    expect(host.textContent).toContain("Use two examples first.");
  });

  it("discards a previous course edit and ignores its late completion", async () => {
    const { host, props } = mountPanel({
      activeCourseId: 7,
      scope: "COURSE",
      memories: [
        {
          id: "m1",
          content: "Course A.",
          status: "ACTIVE",
          scopeType: "COURSE",
        },
      ],
      itemBusy: {},
      itemErrors: {},
    });
    const openEdit = () =>
      Array.from(host.querySelectorAll("button"))
        .find((button) => button.textContent.includes("Edit"))
        .click();
    openEdit();
    await nextTick();
    props.itemBusy = { m1: true };
    await nextTick();
    props.activeCourseId = 8;
    props.memories = [
      { id: "m2", content: "Course B.", status: "ACTIVE", scopeType: "COURSE" },
    ];
    props.itemBusy = {};
    await nextTick();
    expect(host.querySelector("form")).toBeNull();
    openEdit();
    await nextTick();
    props.itemBusy = { m1: false };
    await nextTick();
    expect(host.querySelector("textarea").value).toBe("Course B.");
  });

  it("keeps the refresh control from consuming the mobile header at 200% text", () => {
    const source = readFileSync(
      join(
        process.cwd(),
        "src",
        "components",
        "assistant",
        "AssistantMemoryPanel.vue",
      ),
      "utf8",
    );

    expect(source).toContain(
      ".assistant-memory-panel .assistant-memory-panel__icon-btn {",
    );
    expect(source).toContain("flex: 0 0 44px;");
  });
});
