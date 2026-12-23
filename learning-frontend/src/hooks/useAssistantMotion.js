import { onBeforeUnmount } from "vue";
import { animate } from "animejs";

const REDUCED_MOTION_QUERY = "(prefers-reduced-motion: reduce)";
const roleOffsets = {
  assistant: -10,
  user: 10,
};

const prefersReducedMotion = () =>
  Boolean(globalThis.window?.matchMedia?.(REDUCED_MOTION_QUERY)?.matches);

/**
 * Bounded, action-triggered motion for the assistant workbench.
 * Anime.js owns only short DOM transitions; it never participates in a
 * canvas/render loop and every active instance is cancelled on teardown.
 */
export function useAssistantMotion() {
  const activeAnimations = new Set();
  const targetAnimations = new WeakMap();

  const cancel = (animation) => {
    if (!animation) return;
    if (typeof animation.cancel === "function") animation.cancel();
    activeAnimations.delete(animation);
  };

  const messageEnter = (target, { role = "assistant" } = {}) => {
    if (!target || prefersReducedMotion()) return null;

    cancel(targetAnimations.get(target));

    const animation = animate(target, {
      opacity: [0, 1],
      translateX: [roleOffsets[role] ?? roleOffsets.assistant, 0],
      translateY: [4, 0],
      duration: 220,
      ease: "out(4)",
      autoplay: true,
      onComplete: () => {
        activeAnimations.delete(animation);
        targetAnimations.delete(target);
      },
    });
    activeAnimations.add(animation);
    targetAnimations.set(target, animation);
    return animation;
  };

  const saveFeedback = (target) => {
    if (!target || prefersReducedMotion()) return null;

    cancel(targetAnimations.get(target));

    const animation = animate(target, {
      scale: [1, 0.96, 1],
      duration: 180,
      ease: "out(3)",
      autoplay: true,
      onComplete: () => {
        activeAnimations.delete(animation);
        targetAnimations.delete(target);
      },
    });
    activeAnimations.add(animation);
    targetAnimations.set(target, animation);
    return animation;
  };

  onBeforeUnmount(() => {
    activeAnimations.forEach(cancel);
    activeAnimations.clear();
  });

  return {
    cancel,
    messageEnter,
    prefersReducedMotion,
    saveFeedback,
  };
}
