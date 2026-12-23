import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const source = readFileSync(
  resolve(process.cwd(), "src/views/Messages.vue"),
  "utf8",
);

describe("Messages error-state contract", () => {
  it("distinguishes conversation failures from a genuine empty state", () => {
    expect(source).toContain("conversationsLoadError");
    expect(source).toContain("messagesPage.messages.loadConversationsFailed");
    expect(source).toContain('@click="loadConversations()"');
  });

  it("provides a retry path when a conversation cannot be loaded", () => {
    expect(source).toContain("messagesLoadError");
    expect(source).toContain("retryActiveConversation");
    expect(source).toContain("messagesPage.messages.loadMessagesFailed");
  });
});
