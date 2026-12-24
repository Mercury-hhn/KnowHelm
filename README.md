# KnowHelm · 知航学苑

**面向学生、教师与管理员的 AI 辅助教学平台。** 将课程、作业、测验与有资料依据的 AI 问答放进同一个工作台。

简体中文 · [English](README_EN.md)

[![CI](https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml)
![Vue 3](https://img.shields.io/badge/Vue-3-4FC08D?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3.4-6DB33F?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-4169E1?style=flat-square)
![Java](https://img.shields.io/badge/Java-17-18181B?style=flat-square)

[界面演示](#界面演示) · [快速开始](#快速开始) · [核心设计](#核心设计) · [工程验证](#工程验证)

## 界面演示

[![AI 学习助手：课程上下文、引用资料与会话工作区](assets/assistant-desktop.png)](assets/assistant-desktop.png)

学生可在课程范围内向 AI 助手提问、查看资料引用，并管理会话、草稿与记忆。点击图片可查看原图。

- **学生端**：课程中心、学习进度、知识图谱、作业与错题复习。
- **教师端**：课程与班级管理、待批改队列、按章节出题与测验反馈。
- **管理端**：账号和角色治理、文档索引状态、知识库可见性及操作日志。

<details>
<summary>学生端：工作台、课程中心与知识图谱</summary>

![学生工作台](assets/student-home.png)
![课程中心](assets/courses-desktop.png)
![知识图谱](assets/knowledge-graph.png)

</details>

<details>
<summary>教师端：教学工作台、AI 出题与测验批阅</summary>

![教师工作台](assets/teacher-overview.png)
![AI 出题工作台](assets/teacher-question-studio.png)
![测验详情与批阅](assets/teacher-quiz-detail.png)

</details>

<details>
<summary>管理员端与登录页</summary>

![管理端概览](assets/admin-dashboard-dark.png)
![RAG 知识库治理](assets/admin-rag-dark.png)
![分栏登录页](assets/auth-login.png)

</details>

> 截图由前端源码配合仿真业务数据渲染；真实 AI、Embedding、邮件与语音服务需自行配置。当前仓库提供源码、测试、Docker 编排和技术文档。

## 快速开始

环境：Node.js 20.19+ 或 22.12+、Java 17、PostgreSQL 16 + pgvector、Redis 7。使用 Docker Compose 可启动本地演示。

```bash
cp .env.example .env
# 按模板生成并配置 JWT_SECRET（至少 32 字节，Base64）
docker compose up -d --build
```

- 前端：http://localhost:5173
- 后端：http://localhost:8080

默认演示环境开启 AI Mock、关闭 RAG，无需模型 API Key；不适用于生产。勿提交真实 `.env` 或密钥。

<details>
<summary>不使用 Docker：本地分开启动</summary>

```bash
# 终端 1：启动后端（先准备 PostgreSQL/pgvector、Redis）
cd learning-backend
mvn spring-boot:run
```

```bash
# 终端 2：启动前端
cd learning-frontend
npm ci
npm run dev
```

</details>

## 核心设计

**Grounded RAG**：将资料权限纳入检索范围，对候选切片重排并绑定引用；证据不足时提示用户，而不是默认生成无依据的答案。记忆写入由用户确认。

```mermaid
flowchart LR
    A["课程内提问"] --> B["权限校验"]
    B --> C["向量检索与重排"]
    C --> D{"证据充分?"}
    D -- "是" --> E["流式回答 + 引用"]
    D -- "否" --> F["证据不足提示"]
    E --> G["用户确认的草稿 / 记忆"]
```

| 层级 | 技术 |
| --- | --- |
| 前端 | Vue 3 · Vite · Pinia · Element Plus · ECharts · D3 |
| 后端 | Java 17 · Spring Boot · Spring Security · Spring AI · MyBatis-Plus |
| 数据与通信 | PostgreSQL / pgvector · Redis · Flyway · WebSocket · SSE |
| 交付 | Docker Compose · Vitest · Playwright · GitHub Actions |

## 工程验证

2026-12-24 本地复核（Node 20.20.2 / npm 10.8.2）：**121 个测试文件、988 个前端测试全部通过**；类型检查、62 条路由清单、i18n 扫描及生产构建通过。Flyway 历史校验器新增 4 组回归测试并通过。

远端流水线状态以顶部动态 CI 徽章和 [Actions](https://github.com/Mercury-hhn/KnowHelm/actions) 为准。本地测试不代表真实生产环境或第三方模型质量已验收。

```bash
cd learning-frontend
npm ci
npm run typecheck
npm run test
npm run test:i18n
node scripts/ui-route-inventory.cjs --check
npm run build
```

## 进一步阅读

- [产品需求与验收边界](PRODUCT.md) · [设计系统](DESIGN.md)
- [数据库治理](docs/database-governance.md) · [CI 验证说明](docs/CI_VALIDATION.md)
- [原版完整 README（架构图、功能矩阵、路线图和详细验证快照）](https://github.com/Mercury-hhn/KnowHelm/blob/51fca01ccd32c656070541aaacdd2f5e3c6ffbd4/README.md)

由 [Mercury](https://github.com/Mercury-hhn) 维护。
