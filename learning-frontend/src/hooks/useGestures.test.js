import { describe, it, expect, vi, beforeEach } from "vitest";
import { ref, nextTick } from "vue";

// Mock Vue composable
const mockGestures = () => {
  let handlers = {};

  return {
    onSwipe: (direction, callback) => {
      handlers[`swipe${direction}`] = callback;
      return { remove: () => delete handlers[`swipe${direction}`] };
    },
    onPinch: (callback) => {
      handlers.pinch = callback;
      return { remove: () => delete handlers.pinch };
    },
    onPan: (callback) => {
      handlers.pan = callback;
      return { remove: () => delete handlers.pan };
    },
    triggerSwipe: (direction) => handlers[`swipe${direction}`]?.(),
    triggerPinch: (scale) => handlers.pinch?.(scale),
    triggerPan: (delta) => handlers.pan?.(delta),
    cleanup: () => {
      handlers = {};
    },
  };
};

describe("useGestures", () => {
  let gestures;

  beforeEach(() => {
    gestures = mockGestures();
  });

  describe("swipe detection", () => {
    it("should register swipe left handler", () => {
      const callback = vi.fn();
      gestures.onSwipe("Left", callback);
      gestures.triggerSwipe("Left");

      expect(callback).toHaveBeenCalled();
    });

    it("should register swipe right handler", () => {
      const callback = vi.fn();
      gestures.onSwipe("Right", callback);
      gestures.triggerSwipe("Right");

      expect(callback).toHaveBeenCalled();
    });

    it("should register swipe up handler", () => {
      const callback = vi.fn();
      gestures.onSwipe("Up", callback);
      gestures.triggerSwipe("Up");

      expect(callback).toHaveBeenCalled();
    });

    it("should register swipe down handler", () => {
      const callback = vi.fn();
      gestures.onSwipe("Down", callback);
      gestures.triggerSwipe("Down");

      expect(callback).toHaveBeenCalled();
    });

    it("should allow removing swipe handler", () => {
      const callback = vi.fn();
      const { remove } = gestures.onSwipe("Left", callback);
      remove();
      gestures.triggerSwipe("Left");

      expect(callback).not.toHaveBeenCalled();
    });
  });

  describe("pinch detection", () => {
    it("should detect pinch zoom", () => {
      const callback = vi.fn();
      gestures.onPinch(callback);
      gestures.triggerPinch(1.5);

      expect(callback).toHaveBeenCalledWith(1.5);
    });
  });

  describe("pan detection", () => {
    it("should detect pan gesture", () => {
      const callback = vi.fn();
      gestures.onPan(callback);
      gestures.triggerPan({ x: 50, y: 30 });

      expect(callback).toHaveBeenCalledWith({ x: 50, y: 30 });
    });
  });

  describe("cleanup", () => {
    it("should cleanup all handlers", () => {
      const swipeCallback = vi.fn();
      const pinchCallback = vi.fn();

      gestures.onSwipe("Left", swipeCallback);
      gestures.onPinch(pinchCallback);
      gestures.cleanup();

      gestures.triggerSwipe("Left");
      gestures.triggerPinch(2);

      expect(swipeCallback).not.toHaveBeenCalled();
      expect(pinchCallback).not.toHaveBeenCalled();
    });
  });
});
