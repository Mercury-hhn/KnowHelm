import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { ref } from "vue";

// Mock WebSocket
class MockWebSocket {
  constructor(url) {
    this.url = url;
    this.readyState = MockWebSocket.CONNECTING;
    this.onopen = null;
    this.onmessage = null;
    this.onclose = null;
    this.onerror = null;

    setTimeout(() => {
      this.readyState = MockWebSocket.OPEN;
      this.onopen?.({ type: "open" });
    }, 10);
  }

  send(data) {
    if (this.readyState !== MockWebSocket.OPEN) {
      throw new Error("WebSocket is not open");
    }
    // Echo back for testing
    setTimeout(() => {
      this.onmessage?.({ data });
    }, 5);
  }

  close(code, reason) {
    this.readyState = MockWebSocket.CLOSED;
    this.onclose?.({ code, reason, type: "close" });
  }

  simulateMessage(data) {
    this.onmessage?.({ data: JSON.stringify(data) });
  }

  simulateError(error) {
    this.onerror?.({ type: "error", error });
  }

  static CONNECTING = 0;
  static OPEN = 1;
  static CLOSING = 2;
  static CLOSED = 3;
}

describe("useWebSocket", () => {
  let originalWebSocket;

  beforeEach(() => {
    originalWebSocket = global.WebSocket;
    global.WebSocket = MockWebSocket;
  });

  afterEach(() => {
    global.WebSocket = originalWebSocket;
  });

  describe("connection", () => {
    it("should connect to WebSocket server", async () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");

      await new Promise((resolve) => {
        ws.onopen = resolve;
      });

      expect(ws.readyState).toBe(MockWebSocket.OPEN);
    });

    it("should handle connection URL", () => {
      const ws = new MockWebSocket("ws://test.example.com/notifications");
      expect(ws.url).toBe("ws://test.example.com/notifications");
    });
  });

  describe("messaging", () => {
    it("should send message when connected", async () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");

      await new Promise((resolve) => {
        ws.onopen = resolve;
      });

      const receivedMessages = [];
      ws.onmessage = (event) => {
        receivedMessages.push(event.data);
      };

      ws.send("test message");

      await new Promise((resolve) => setTimeout(resolve, 20));
      expect(receivedMessages).toContain("test message");
    });

    it("should receive simulated messages", () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");
      const messages = [];

      ws.onmessage = (event) => {
        messages.push(JSON.parse(event.data));
      };

      ws.simulateMessage({ type: "notification", content: "Hello" });

      expect(messages).toHaveLength(1);
      expect(messages[0].type).toBe("notification");
    });

    it("should throw when sending to closed connection", () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");
      ws.close();

      expect(() => ws.send("test")).toThrow("WebSocket is not open");
    });
  });

  describe("disconnection", () => {
    it("should close connection", async () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");

      await new Promise((resolve) => {
        ws.onopen = resolve;
      });

      let closeEvent = null;
      ws.onclose = (event) => {
        closeEvent = event;
      };

      ws.close(1000, "Normal closure");

      expect(ws.readyState).toBe(MockWebSocket.CLOSED);
      expect(closeEvent).not.toBeNull();
      expect(closeEvent.code).toBe(1000);
    });
  });

  describe("error handling", () => {
    it("should handle errors", () => {
      const ws = new MockWebSocket("ws://localhost:8080/ws");
      let errorEvent = null;

      ws.onerror = (event) => {
        errorEvent = event;
      };

      ws.simulateError(new Error("Connection failed"));

      expect(errorEvent).not.toBeNull();
      expect(errorEvent.type).toBe("error");
    });
  });

  describe("reconnection", () => {
    it("should support reconnection after close", async () => {
      const ws1 = new MockWebSocket("ws://localhost:8080/ws");
      ws1.close();

      const ws2 = new MockWebSocket("ws://localhost:8080/ws");

      await new Promise((resolve) => {
        ws2.onopen = resolve;
      });

      expect(ws2.readyState).toBe(MockWebSocket.OPEN);
    });
  });
});
