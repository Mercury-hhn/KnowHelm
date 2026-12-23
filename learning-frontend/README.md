# 学习平台前端

本目录是学习平台的 Vue 3 前端，包含学生、教师和管理员页面、路由、API 客户端、Pinia 状态、样式、国际化和测试。项目使用 JavaScript 与 Vue 单文件组件，TypeScript 仅用于已配置的类型检查范围。当前全站页面迁移和发布验收状态见[项目开发主线](../docs/plans/README.md)与[全站 UI 计划](../docs/plans/01-ui-redesign-plan.md)。

## 环境和运行

依赖以 `package-lock.json` 为准。建议使用 Node.js 22 或更新的兼容版本。首次安装执行 `npm ci`，开发服务器执行 `npm run dev`，默认通过 Vite 将 `/api`、`/files` 和 `/ws` 转发到本地后端。生产构建执行 `npm run build`，预览构建执行 `npm run preview`。

前后端容器镜像分别由本目录和 `learning-backend/Dockerfile` 构建。Compose 入口位于仓库根目录。容器配置包含本地依赖与 mock AI 默认值，镜像可构建不代表已在目标环境完成容器健康、生产配置或发布验收。

## 常用检查

- `npm run test` 运行 Vitest 单元和组件测试。
- `npm run build` 生成生产资源。
- `npm run lint` 检查 Vue、JavaScript 与 TypeScript 源码。
- `npm run typecheck` 运行 `tsconfig.app.json` 当前列入范围的 Vue 类型检查。
- `npm run test:i18n` 检查脚本覆盖的国际化键。
- `npm run format:check` 检查源码格式。
- `npm run test:e2e` 运行 Playwright 测试，具体用例与后端环境由 Playwright 配置决定。
- `npm run test:responsive` 执行真实运行审计，需要可访问的前后端、API、角色账号和对应数据。默认地址及环境变量由 `scripts/responsive-audit.cjs` 读取，细节见[CI 验证记录](../docs/CI_VALIDATION.md)。

检查结果和范围应以带日期的[CI 验证记录](../docs/CI_VALIDATION.md)及主线计划中的最新证据为准。脚本存在不代表某次检查已在当前工作树通过。

## 目录

主要源码位于 `src/`，浏览器规格位于 `tests/e2e/`。历史初始组件库说明已放在 [`docs/archive/initial-ui-kit/`](docs/archive/initial-ui-kit/README.md)，其组件数量、样式令牌和获奖级别结论不代表当前实现。此目录由多个功能子系统构成，不再把最初 Dashboard 样板视作完整组件库。
