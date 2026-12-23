import { computed, onBeforeUnmount, onMounted, ref } from "vue";

const DESKTOP_BREAKPOINT = 992;

function getInitialWidth() {
  if (typeof window === "undefined") {
    return DESKTOP_BREAKPOINT + 1;
  }
  return window.innerWidth;
}

export function useEpSize() {
  const viewportWidth = ref(getInitialWidth());

  const handleResize = () => {
    if (typeof window === "undefined") return;
    viewportWidth.value = window.innerWidth;
  };

  onMounted(() => {
    if (typeof window === "undefined") return;
    window.addEventListener("resize", handleResize, { passive: true });
  });

  onBeforeUnmount(() => {
    if (typeof window === "undefined") return;
    window.removeEventListener("resize", handleResize);
  });

  const isCompact = computed(() => viewportWidth.value < DESKTOP_BREAKPOINT);

  const controlSize = computed(() => (isCompact.value ? "small" : "default"));
  const toolbarButtonSize = controlSize;
  const navSize = computed(() => "small");
  const tableDensity = computed(() => (isCompact.value ? "small" : "default"));
  const tableActionSize = "small";

  return {
    isCompact,
    controlSize,
    toolbarButtonSize,
    navSize,
    tableDensity,
    tableActionSize,
  };
}

export default useEpSize;
