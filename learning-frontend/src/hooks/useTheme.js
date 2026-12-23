import {
  effectScope,
  getCurrentScope,
  onScopeDispose,
  ref,
  watchEffect,
} from "vue";

const THEME_KEY = "app-theme";

let sharedTheme = null;

function createTheme() {
  const systemTheme = window.matchMedia?.("(prefers-color-scheme: dark)");
  const cached = localStorage.getItem(THEME_KEY);
  const hasPreference = ref(cached === "dark" || cached === "light");
  const isDark = ref(
    hasPreference.value ? cached === "dark" : Boolean(systemTheme?.matches),
  );

  const toggleTheme = () => {
    hasPreference.value = true;
    isDark.value = !isDark.value;
  };

  const scope = effectScope(true);
  scope.run(() =>
    watchEffect(() => {
      const theme = isDark.value ? "dark" : "light";
      document.documentElement.setAttribute("data-theme", theme);
      // Element Plus Dark Mode handling
      if (isDark.value) {
        document.documentElement.classList.add("dark");
      } else {
        document.documentElement.classList.remove("dark");
      }
      if (hasPreference.value) localStorage.setItem(THEME_KEY, theme);
    }),
  );

  // Listen to system changes
  const onSystemChange = (event) => {
    if (!hasPreference.value) isDark.value = event.matches;
  };
  systemTheme?.addEventListener?.("change", onSystemChange);
  const onStorageChange = (event) => {
    if (event.key !== THEME_KEY) return;
    hasPreference.value =
      event.newValue === "light" || event.newValue === "dark";
    isDark.value = hasPreference.value
      ? event.newValue === "dark"
      : Boolean(systemTheme?.matches);
  };
  window.addEventListener("storage", onStorageChange);

  return {
    isDark,
    toggleTheme,
    consumers: 0,
    dispose() {
      scope.stop();
      systemTheme?.removeEventListener?.("change", onSystemChange);
      window.removeEventListener("storage", onStorageChange);
    },
  };
}

export function useTheme() {
  sharedTheme ??= createTheme();
  const current = sharedTheme;
  current.consumers += 1;
  if (getCurrentScope()) {
    onScopeDispose(() => {
      current.consumers -= 1;
      if (current.consumers === 0) {
        current.dispose();
        if (sharedTheme === current) sharedTheme = null;
      }
    });
  }
  return { isDark: current.isDark, toggleTheme: current.toggleTheme };
}
