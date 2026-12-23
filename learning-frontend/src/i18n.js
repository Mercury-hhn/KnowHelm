import { createI18n } from "vue-i18n";
import zhCN from "./locales/zh-CN.json";

export const DEFAULT_LOCALE = "zh-CN";

// zh-CN ships in the entry bundle. Other locales are fetched on demand, so
// visitors on the default language never download them (~300 KB raw each).
const localeLoaders = {
  "en-US": () => import("./locales/en-US.json"),
};

export const detectLocale = () => {
  if (import.meta.env.MODE === "test") {
    return "zh-CN";
  }
  if (typeof window === "undefined") {
    return "zh-CN";
  }
  const saved = window.localStorage.getItem("locale");
  if (saved) {
    return saved;
  }
  const navigatorLocale =
    typeof navigator !== "undefined"
      ? navigator.language || navigator.languages?.[0]
      : "";
  if (!navigatorLocale) {
    return "zh-CN";
  }
  return navigatorLocale.startsWith("zh") ? "zh-CN" : "en-US";
};

export const i18n = createI18n({
  legacy: false,
  locale: DEFAULT_LOCALE,
  fallbackLocale: DEFAULT_LOCALE,
  messages: {
    [DEFAULT_LOCALE]: zhCN,
  },
  globalInjection: true,
});

const loadLocaleMessages = async (locale) => {
  if (i18n.global.availableLocales.includes(locale)) return true;
  const loader = localeLoaders[locale];
  if (!loader) return false;
  const messages = await loader();
  i18n.global.setLocaleMessage(locale, messages.default ?? messages);
  return true;
};

/**
 * Switch the UI language. Messages are loaded first so the page never shows
 * raw keys. Resolves false for unknown locales; rejects if the download fails.
 */
export const setLocale = async (locale) => {
  if (!(await loadLocaleMessages(locale))) return false;
  i18n.global.locale.value = locale;
  return true;
};

export const translate = (key, params) => i18n.global.t(key, params);

export default i18n;
