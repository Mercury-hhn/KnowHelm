---
name: "知航学苑"
description: "Paper-and-Ink Evidence Workbench — a calm, trustworthy, and action-oriented learning and teaching workspace."
colors:
  primary: "#195d92"
  primary-hover: "#144a75"
  primary-light: "#2f7fb6"
  primary-dark: "#103c5e"
  seal: "#9e3e2f"
  success: "#1e7a50"
  warning: "#b86b11"
  danger: "#b83b33"
  background: "#faf8f5"
  background-rail: "#f3f1ec"
  surface: "#ffffff"
  ink: "#1f2329"
  text-secondary: "#5c636e"
  text-muted: "#57626e"
  border: "#e6e3dc"
  dark-background: "#0d1218"
  dark-rail: "#11161d"
  dark-surface: "#161d26"
  dark-primary: "#5da9e9"
typography:
  display:
    fontFamily: "Noto Serif SC, Source Han Serif SC, Songti SC, STSong, Georgia, serif"
    fontSize: "1.75rem"
    fontWeight: 600
    lineHeight: 1.25
    letterSpacing: "-0.015em"
  headline:
    fontFamily: "MiSans, HarmonyOS Sans SC, Source Han Sans SC, PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 600
    lineHeight: 1.3
    letterSpacing: "0"
  title:
    fontFamily: "MiSans, HarmonyOS Sans SC, Source Han Sans SC, PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: "1.0625rem"
    fontWeight: 600
    lineHeight: 1.35
    letterSpacing: "0"
  body:
    fontFamily: "MiSans, HarmonyOS Sans SC, Source Han Sans SC, PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: "0.9375rem"
    fontWeight: 400
    lineHeight: 1.6
    letterSpacing: "0"
  label:
    fontFamily: "MiSans, HarmonyOS Sans SC, Source Han Sans SC, PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 500
    lineHeight: 1.4
    letterSpacing: "0"
  meta:
    fontFamily: "MiSans, HarmonyOS Sans SC, Source Han Sans SC, PingFang SC, Microsoft YaHei, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 500
    lineHeight: 1.4
    letterSpacing: "0"
rounded:
  xs: "4px"
  sm: "6px"
  md: "8px"
  card: "12px"
  lg: "14px"
  full: "9999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "32px"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.surface}"
    rounded: "{rounded.md}"
    padding: "10px 16px"
    height: "44px"
  button-secondary:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
    padding: "10px 16px"
    height: "44px"
  input:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
    padding: "10px 12px"
    height: "44px"
  status-chip:
    backgroundColor: "{colors.background-rail}"
    textColor: "{colors.text-secondary}"
    rounded: "{rounded.full}"
    padding: "3px 10px"
  work-panel:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.card}"
    padding: "20px"
---

# Design System: 知航学苑

## Overview

**Creative North Star: "Paper-and-Ink Evidence Workbench"**

知航学苑是一套服务学习、教学与知识治理的可追溯工作台。界面以「纸墨学术」为唯一视觉真源：暖象牙纸面底色配暖石侧栏，学术蓝作为唯一主交互色，朱砂印章色仅保留给方形品牌印记与单峰值图表柱，做到安静、清晰、耐读、行动导向。

**Key Characteristics:**
- 暖象牙纸 (`#faf8f5`) + 暖石侧栏 (`#f3f1ec`) + 纸白面板 (`#ffffff`) + 深墨夜读 (`#0d1218` / `#11161d` / `#161d26`)。
- `MiSans` 承担全站 UI 与正文，`Noto Serif SC` 仅克制用于页面 `<h1>` 与 KPI 大数字。
- 固定 `rem` 阶梯（禁用 `clamp()` 流体字号），最小字号锁定 `12px`。
- 静态容器扁平单边框（zero shadow at rest），彻底消除 `border + box-shadow` 双层幽灵卡。
- 禁止 `kicker/eyebrow` 上标标签、`side-tab` 彩色侧边竖条、装饰性渐变和玻璃拟态。

## Colors

### Primary
- **Academic Blue** (`#195d92` / 深色 `#5da9e9`): 主按钮、当前选中导航、链接与焦点强调。
- **Hover / Active Blue** (`#144a75` / `#103c5e`): 交互反馈与按下态。

### Accent
- **Vermilion Seal** (`#9e3e2f` / 深色 `#d46a58`): 仅用于品牌方形印章、未读圆点与柱状图单峰值柱，不作常规按钮或装饰底色。

### Semantic
- **Success** (`#1e7a50` / 深色 `#4ac48a`): 已完成、已核验状态（必须同时配文字或图标）。
- **Warning** (`#b86b11` / 深色 `#e5a443`): 待提交、待审核、需关注状态。
- **Danger** (`#b83b33` / 深色 `#e66a61`): 阻塞、删除、高风险状态。

### Neutral
- **Paper Canvas** (`#faf8f5` / 深色 `#0d1218`): 全局页面画布。
- **Stone Rail** (`#f3f1ec` / 深色 `#11161d`): 导航侧栏与表头衬底。
- **Pure Paper** (`#ffffff` / 深色 `#161d26`): 工作面板、表单与弹窗底色。
- **Ink / Secondary / Muted** (`#1f2329` / `#5c636e` / `#57626e`): 浅色模式下全部正文与弱辅助文字对比度均 ≥ 4.5:1。

**The One Accent Rule.** 学术蓝只用于操作与选中态；朱砂印章色仅限品牌印记与单峰值柱。
**The Evidence Color Rule.** 颜色从不单独表达信任或风险，必须配合文字标签或图标。

## Typography

- **UI / Body**: `MiSans`, `"HarmonyOS Sans SC"`, `"Source Han Sans SC"`, `"PingFang SC"`, `"Microsoft YaHei"`, sans-serif。
- **Display (`<h1>` & KPI numerals only)**: `"Noto Serif SC"`, `"Source Han Serif SC"`, `"Songti SC"`, `"STSong"`, Georgia, serif。
- **Mono (identifiers / technical values / shortcut hints only)**: `"JetBrains Mono"`, `"SFMono-Regular"`, Consolas, monospace。
- **Fixed Product Scale (no `clamp()`):** `h1` `1.75rem`, `h2` `1.25rem`, `h3` `1.0625rem`, `h4` `1rem`, `h5` `0.9375rem`, `h6` `0.875rem`, `body` `0.9375rem`, `sm` `0.875rem`, `xs` `0.8125rem`, `meta` `0.75rem`（最低字号 `12px`）。
- **Tabular Numbers:** 所有 KPI、计数、进度百分比、分数、计时器与表格数字列统一开启 `font-variant-numeric: tabular-nums`。
- **Line Wrapping:** 标题使用 `text-wrap: balance`，正文使用 `text-wrap: pretty`，长文阅读列宽控制在 `65–75ch`。

## Layout

- 统一壳层（`RoleShell.vue`）：桌面左侧 `232px` 导航栏（可折叠）+ 顶部 `60px` 栏 + 内容区最大宽度 `1220px`。
- 移动端 `≤ 992px`：切换为带焦点捕获与滚动锁定的 Element Plus 抽屉，底部安全区适配 `env(safe-area-inset-bottom)`。
- 4px 基础间距网格；页面结构优先用留白与 `1px` 分隔线建立层级，禁止卡片套卡片。

## Elevation & Depth

- **Flat-by-Default Rule:** 所有静止态卡片、表格外框、工作面板只使用 `1px solid var(--border-default)`，**严禁叠加 `box-shadow`**。
- **Overlays Only:** 阴影（`--shadow-3` / `--shadow-4`）仅留给浮层下拉菜单、抽屉、对话框与 Tooltip。
- **Backdrop:** 顶栏使用实色 `var(--surface-base)`，禁用玻璃拟态与大面积 `backdrop-filter`。

## Shapes

- 基础小控件/导航项：`6px` (`--radius-sm`) ~ `8px` (`--radius-md`)。
- 工作面板与卡片：`12px` (`--radius-card`)，大容器/对话框上限 `14px` (`--radius-lg`) / `16px` (`--radius-xl`)。
- 移动端严禁强制放大为 `18px–20px` 圆角。
- `9999px` 仅用于短状态芯片与进度条轨道。

## Components

- **Buttons:** 最小高度 `44px`，统一按压反馈 `:active:not(:disabled) { transform: scale(0.97); }`，过渡 `140–150ms cubic-bezier(0.23, 1, 0.32, 1)`。
- **Icon Controls & Close Buttons:** 弹窗/抽屉关闭按钮、侧栏折叠按钮、顶栏工具图标均保证 `≥ 44×44px` 命中区。
- **Forms / Inputs:** 最小高度 `44px`，明确 `<label>`，`:focus-visible` 可见双层聚焦环。
- **Headers (`AdminPageShell` / `StudentCourseContext` / `HeroBanner` / `AuthSplitLayout`):** 直接呈现唯一语义 `<h1>` + 一行上下文 + 主动作，不渲染 `kicker/eyebrow` 上标，不渲染左侧彩色竖条。
- **Hover Guard:** 非关键 `:hover` 浮起与变色统一包裹 `@media (hover: hover) and (pointer: fine)`。
- **Overlays & Drawers:** 滚动容器设置 `overscroll-behavior: contain`；`Ctrl+K` 全局搜索零延迟瞬开。

## Do's and Don'ts

### Do:
- **Do** 全站中文品牌名统一使用「知航学苑」。
- **Do** 所有用户可见文案走 `vue-i18n`（`zh-CN.json` / `en-US.json`），零硬编码中文。
- **Do** 同时维护 `light` 与 `dark` 两套完全对称的 CSS 变量及 `color-scheme`。
- **Do** 遵守 `prefers-reduced-motion`、`prefers-contrast: more`、`prefers-reduced-transparency: reduce` 与 `forced-colors: active`。
- **Do** 为所有 `<h1>` 和跳转提供键盘可访问路径（含 `.skip-link` 跳至主内容）。

### Don't:
- **Don't** 在业务视图或共享组件中硬编码 `#hex` 颜色。
- **Don't** 在静止卡片上叠加 `1px` 边框与软阴影（幽灵卡）。
- **Don't** 渲染 `kicker/eyebrow`、左侧 `2–4px` 彩色竖条（`side-tab`）或 `< 12px` 极小字号。
- **Don't** 使用 `transition: all`、`scale(0)` 入场、弹性弹跳或 `clamp()` 标题缩放。
- **Don't** 混用「知行学苑」旧品牌名或在标题中使用「学习平台」等模糊占位名。
