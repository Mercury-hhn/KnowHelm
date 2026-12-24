<p align="center">
  <img src="learning-frontend/public/favicon.svg" width="68" height="68" alt="KnowHelm · 知航学苑 logo" />
</p>

<h1 align="center">KnowHelm · 知航学苑</h1>

<p align="center"><strong>让学习、教学与可信 AI 问答在同一工作台协作</strong><br />课程资源、知识图谱、智能助教与教学治理一体化。</p>

<p align="center">
  <a href="https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml"><img src="https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI" /></a>
  <img src="https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue 3" />
  <img src="https://img.shields.io/badge/Spring_Boot-3-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot" />
  <img src="https://img.shields.io/badge/PostgreSQL-pgvector-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL + pgvector" />
</p>

<p align="center">
  简体中文 ·
  <a href="README_EN.md">English</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#核心设计">架构</a> ·
  <a href="#工程验证">工程验证</a>
</p>

<p align="center">
  <a href="assets/courses-desktop.png"><img src="assets/courses-desktop.png" alt="知航学苑课程中心" width="96%" /></a>
</p>
<p align="center"><sub>纸墨风课程中心 · 学习进度与课程资源</sub></p>

---

## 功能亮点

<table>
<tr><td width="50%"><b>有依据的 AI 助教</b><br/>课程内检索、资料引用、用户确认记忆。</td><td width="50%"><b>教学与测验协同</b><br/>教师发布作业、生成试题、批阅和反馈。</td></tr>
<tr><td><b>连接知识与学习</b><br/>交互知识图谱、学习路径及课程资源。</td><td><b>知识库与平台治理</b><br/>索引状态、可见性控制、角色权限和审计日志。</td></tr>
</table>

## 产品演示

### AI 学习助手

<p align="center">
  <a href="assets/assistant-desktop.png"><img src="assets/assistant-desktop.png" alt="AI 助手：引用与会话工作区" width="100%" /></a>
</p>

### 教师智能出题

<p align="center">
  <a href="assets/teacher-question-studio.png"><img src="assets/teacher-question-studio.png" alt="教师智能出题工作台" width="100%" /></a>
</p>

<details>
<summary>查看更多学生、教师与管理端界面</summary>

[![学生工作台](assets/student-home.png)](assets/student-home.png)

[![课程知识图谱](assets/knowledge-graph.png)](assets/knowledge-graph.png)

[![教师工作台](assets/teacher-overview.png)](assets/teacher-overview.png)

[![测验详情](assets/teacher-quiz-detail.png)](assets/teacher-quiz-detail.png)

[![管理端概览](assets/admin-dashboard-dark.png)](assets/admin-dashboard-dark.png)

[![RAG 知识库](assets/admin-rag-dark.png)](assets/admin-rag-dark.png)

[![登录入口](assets/auth-login.png)](assets/auth-login.png)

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
