import { createApp } from "vue";
import { createPinia } from "pinia";
// ElementPlus 使用按需引入，由 unplugin-vue-components 自动处理
import "element-plus/dist/index.css";
import App from "./App.vue";
import i18n, { detectLocale, setLocale } from "./i18n";
import router from "./router";
import "./styles/tokens.css";
import "./styles/global.css";
import "./styles/element-overrides.css";
import "./styles/dark-mode.css";
import "./styles/responsive.css";
import "./styles/animations.css";

// P2 approved academic-blue token mapping; data-theme remains owned by useTheme.
document.documentElement.dataset.designSystem = "v2";

const app = createApp(App);
app.use(createPinia());
app.use(router);
// app.use(ElementPlus); // 移除全局引入，改用按需引入
app.use(i18n);

// 注册全局指令
import { lazyLoad } from "./directives/lazyLoad";
app.directive("lazy", lazyLoad);

// Load a saved non-default locale before the first render so the UI does not
// flash Chinese first. A failed download keeps the zh-CN fallback.
setLocale(detectLocale())
  .catch((error) => console.warn("[i18n] Failed to load locale", error))
  .finally(() => app.mount("#app"));
