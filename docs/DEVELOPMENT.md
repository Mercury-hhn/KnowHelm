# 开发、启动与部署说明

本指南说明仓库中的开发入口和配置边界。命令可用性来自当前配置，实际验证结果应查看[CI 验证记录](CI_VALIDATION.md)与[开发主线](plans/README.md)。

## 工具链与依赖

前端依赖和脚本由 `learning-frontend/package.json`、`package-lock.json` 管理。首次安装使用 `npm ci`，以锁文件为准。后端由 `learning-backend/pom.xml` 管理依赖，Java 编译目标为 17。CI runner、工具版本和命令以 `.github/workflows/` 中具体工作流为准。

## 配置

根目录 `.env.example` 展示 PostgreSQL、Redis、AI、邮件、语音、JWT、存储和 CORS 的配置键。应用配置位于 `learning-backend/src/main/resources/application.yml`。按自己的隔离环境提供值，不提交实际凭据。

| 配置组 | 用途 | 注意事项 |
| --- | --- | --- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | PostgreSQL 连接 | Spring 启动可能执行 Flyway。仅连接明确授权的隔离数据库。 |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD` | Redis 缓存与令牌相关状态 | 端口由实际隔离环境决定，不能假设主环境与测试环境共用。 |
| `JWT_SECRET` | JWT 签名 | Compose 要求设置独立强密钥。不要使用样例值。 |
| `AI_*`、`EMBEDDING_*`、`RAG_*` | 聊天、嵌入和检索 | 配置完整不等于 Provider 已连接或回答质量已验收。 |
| `MAIL_*`、`XFYUN_*`、`STT_*` | 邮件与语音能力 | 真实投递/调用需分别验证。mock 测试不能证明第三方服务结果。 |
| `STORAGE_ROOT`、`STORAGE_PUBLIC_ENABLED` | 文件存储和公开映射 | 目录及文件可见性需要结合部署策略审查。 |
| `CORS_ALLOWED_ORIGINS`、`SERVER_PORT` | HTTP 端口与跨域来源 | 使用部署环境的精确来源列表。 |

## 本地启动

先阅读[数据库治理说明](database-governance.md)和[本机 PostgreSQL/Redis 说明](LOCAL_INFRA_STARTUP.md)。后端启动可能应用 Flyway 迁移，避免指向生产或共享数据库。

在 `learning-backend` 中运行：

```powershell
mvn spring-boot:run
```

在 `learning-frontend` 中运行：

```powershell
npm ci
npm run dev
```

当前配置的后端默认端口为 8080，前端 Vite 默认端口为 5173。前端开发代理、健康检查和 API 文档路径需按配置和 profile 核对。这些配置值不构成对应环境已成功启动的记录。

## 测试与质量检查

前端常用命令为 `npm run test`、`npm run build`、`npm run lint`、`npm run typecheck`、`npm run test:i18n`、`npm run format:check` 和 `npm run test:e2e`。`npm run test:responsive` 是另外的真实运行审计，需要可访问的前后端 API、角色账号和对应数据。`typecheck` 覆盖范围由 `tsconfig.app.json` 决定，不能据此推断全部 Vue/JavaScript 已迁移到 TypeScript。Playwright 用例可能使用 mock API，也可能依赖隔离后端，执行前查看配置。

后端可使用 Maven 编译和测试命令。集成测试可能写数据库、Redis 或文件，先确认测试保护逻辑与授权隔离环境，不要通过关闭环境保护指向已有主库。

当前工作树存在大量未提交改动。单个历史日志中的通过数字只对应日志所记录的源码与环境，不可合并成当前全量通过声明。后端和前端的分批证据与开放项见[CI 验证说明](CI_VALIDATION.md)、[UI 计划](plans/01-ui-redesign-plan.md)和[后端计划](plans/02-backend-integration-plan.md)。

## 容器构建与部署边界

仓库根目录有 `docker-compose.yml`。后端与前端均有 Dockerfile。后端镜像从 Maven/Java 17 构建阶段复制可执行 Spring Boot JAR；前端镜像运行 Vite 生产构建产物并由 Nginx 提供服务。镜像文件存在不等同于镜像构建、容器健康或部署已通过。

Compose 依赖显式 `JWT_SECRET`，示例也包含本地 DB 凭据、local profile 和 AI mock 配置，需在隔离环境审查后使用。当前文档未记录目标生产服务器、域名、TLS、灾备演练或正式发布证据。容器构建、真实服务依赖、迁移/恢复和发布候选仍按[后端计划](plans/02-backend-integration-plan.md)分别跟踪。

## 代码入口

- 前端页面和组件位于 `learning-frontend/src/views` 与 `learning-frontend/src/components`。路由在 `src/router/`，共享请求客户端和 API 在 `src/api/`。
- 后端 HTTP 入口为各模块 Controller；Service 负责业务规则和归属校验，Mapper/JdbcTemplate 负责数据访问。
- 新增数据库结构使用新的 Flyway 版本，并更新派生快照和适用测试。已发布迁移文件不能直接改写。
- 现有助手的会话、资产与记忆链按 AI 模块现有服务和迁移实现核对，不根据旧任务文档新建重复链路。
