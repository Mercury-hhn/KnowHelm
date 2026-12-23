<div align="center">

# KnowHelm · 知航学苑

**AI 原生在线学习、课程知识图谱与三端协同教学平台**

<p>
  <b>简体中文</b> · <a href="./README_EN.md">English</a>
</p>

<p>
  <a href="https://vuejs.org/"><img alt="Vue 3" src="https://img.shields.io/badge/Vue-3.4-18181B?style=flat-square&logo=vuedotjs&logoColor=4FC08D" /></a>
  <a href="https://spring.io/projects/spring-boot"><img alt="Spring Boot 3.3.4" src="https://img.shields.io/badge/Spring_Boot-3.3.4-18181B?style=flat-square&logo=springboot&logoColor=6DB33F" /></a>
  <a href="https://github.com/pgvector/pgvector"><img alt="PostgreSQL + pgvector" src="https://img.shields.io/badge/PostgreSQL-pgvector-18181B?style=flat-square&logo=postgresql&logoColor=4169E1" /></a>
  <a href="https://redis.io/"><img alt="Redis" src="https://img.shields.io/badge/Redis-Cache_&_Session-18181B?style=flat-square&logo=redis&logoColor=DC382D" /></a>
  <a href="https://vitest.dev/"><img alt="Vitest 988 Passed" src="https://img.shields.io/badge/Vitest-988_Passed-18181B?style=flat-square&logo=vitest&logoColor=6E9F18" /></a>
  <a href="https://playwright.dev/"><img alt="Playwright 59 Routes" src="https://img.shields.io/badge/Playwright-59--Route_Audited-18181B?style=flat-square&logo=playwright&logoColor=2EAD33" /></a>
</p>

<p>
  <a href="#为什么是-knowhelm">核心差异</a> ·
  <a href="#三端真实界面画廊">界面画廊</a> ·
  <a href="#系统架构与-grounded-rag-主链路">系统架构</a> ·
  <a href="#三端核心能力矩阵">三端能力</a> ·
  <a href="#技术栈与工程质量">技术栈与工程质量</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#路线图">路线图</a>
</p>

<br />

<img src="assets/student-home.png" alt="KnowHelm 知航学苑学生工作台首页" width="96%" />

</div>

> [!NOTE]
> 本仓库现已开源 **KnowHelm（知航学苑）** 的完整前后端源码、测试套件、Docker 编排与核心技术文档（采用干净提交发布，不包含历史调试产物）。下方全部界面截图均由当前前端源码配合仿真业务数据在真实无头浏览器中渲染输出；接入真实 AI 对话、向量嵌入、邮件与语音能力需按 `.env.example` 自备密钥。

---

## 为什么是 KnowHelm

传统在线学习平台擅长管课程、交作业、记成绩，却很难回答「这段结论到底出自讲义哪一页」；而通用 AI 聊天壳虽能顺畅对话，却缺乏课程权限隔离、学情上下文与教学治理闭环。**KnowHelm（知航学苑）** 将可信检索增强生成（Grounded RAG）、知识图谱、学习闭环与三端协同收束在同一套工作台中：

| 对比维度 | 传统在线教学平台 | 通用 AI 聊天壳 | **KnowHelm · 知航学苑** |
| :--- | :---: | :---: | :--- |
| **可信溯源与权限边界** | 无 AI 问答或仅外链工具 | 自由生成，易越权或产生幻觉 | **课程权限隔离检索 + 切片级引用校验 + 证据不足拒答** |
| **学习闭环整合** | 课程、作业、测验分散 | 仅单次对话，无进度追踪 | **工作台 + 默认 AI 智能排序课程 + 知识图谱 + 错题与互评一体** |
| **教师智能协同** | 纯手工出题与事后统计 | 需人工反复复制课件粘贴 | **待批改队列 + 学情风险预警 + 按章节 AI 出题 / 仿制试卷** |
| **平台 RAG 与审计治理** | 缺少知识库与 AI 治理 | 黑盒提示词，无索引状态 | **深色知识库控制台（切片数 / `READY` / `PARTIAL` 续跑）+ 全量操作日志** |
| **视觉系统与无障碍** | 模板化高饱和后台风 | 单一聊天气泡界面 | **Paper-and-Ink 纸墨学术风 + 浅/深双主题 + 4px 栅格 + 中英双语 i18n** |

---

## 三端真实界面画廊

### 学生端 · 纸墨浅色学习工作台

首屏聚合近 7 天学习时长、待处理作业、课程平均进度、学习趋势柱状图与月度日程；AI 助手支持对话与右侧会话/记忆/已保存草稿同屏协同，课程中心内置默认 **AI 智能排序** 与多维筛选，交互知识图谱打通概念关联、资源定位与助教提问。

<p align="center">
  <img src="assets/assistant-desktop.png" alt="AI 学习助手与会话/记忆/已保存资产工作区" width="96%" />
  <br />
  <sub><b>AI 学习助手</b>：支持课程上下文切换、快捷指令（概念解释 / 内容总结 / 生成题目 / 题目解析）、引用资料与需用户显式确认的 <b>Human-in-the-Loop</b> 记忆机制。</sub>
</p>

| 课程中心（默认 AI 智能排序 + 多维筛选） | 课程交互知识图谱（节点筛选 + 资源/章节/提问联动） |
| :---: | :---: |
| ![课程中心](assets/courses-desktop.png) | ![课程交互知识图谱](assets/knowledge-graph.png) |

### 教师端 · 智能教学与出题协同台

围绕「先处理最紧急的批改任务，再看课程风险预警与教学动态」组织信息密度；AI 出题工作台支持「按章节生成」与「仿制试卷」双模式，并默认联动答案复核与课件依据核对。

| 教师工作台（待批改队列 + 风险预警 + 教学活动流） | AI 出题工作台（章节速选 + 难度/题型/自动复核） |
| :---: | :---: |
| ![教师工作台](assets/teacher-overview.png) | ![AI 出题工作台](assets/teacher-question-studio.png) |

### 管理员端 · 深色平台与知识库治理台

治理端采用低眩光岩灰深色表面，面向高频扫描与运维决策设计。系统概览直出最新账号队列、治理动作时间线与模块指标；AI 知识库管理集中管控入库资料、可检索文档、切片分布、`READY` / `PARTIAL` 续跑解析与重建索引。

| 管理员系统概览（深色模式 · 账号队列与治理动作） | AI 知识库 RAG 治理（深色模式 · 切片与可见性管控） |
| :---: | :---: |
| ![管理员系统概览](assets/admin-dashboard-dark.png) | ![AI 知识库 RAG 治理](assets/admin-rag-dark.png) |

<details>
<summary><b>展开查看更多实机页面（统一分栏登录入口 / 测验详情与批阅）</b></summary>

<br />

| 统一分栏登录入口（账号 / 手机 / 邮箱 + 深浅与双语切换） | 测验详情与批阅（提交记录 + 客观/主观题分值明细） |
| :---: | :---: |
| ![统一分栏登录入口](assets/auth-login.png) | ![测验详情与批阅](assets/teacher-quiz-detail.png) |

</details>

---

## 系统架构与 Grounded RAG 主链路

### 1. 系统总体分层架构

```mermaid
flowchart TB
    subgraph Client["前端应用层 (Vue 3 SPA / PWA)"]
        SUI["学生工作台 (浅色纸墨)"]
        TUI["教师协同台 (浅色纸墨)"]
        AUI["管理员治理台 (深色岩灰)"]
    end

    subgraph Edge["接入与安全层 (Spring Boot 3.3.4)"]
        SEC["Spring Security (JWT / OTP / RBAC)"]
        REST["REST API (/api)"]
        RT["WebSocket STOMP (/ws) & SSE 流式推送"]
        FILE["资源与媒体访问 (/files)"]
    end

    subgraph Domain["核心业务与 AI 编排域"]
        LEARN["课程 / 章节 / 资源 / 学习路径 / 错题"]
        TEACH["作业 / 互评 / 测验 / 批阅 / 学情预警"]
        GOV["用户角色 / 内容审核 / 公告 / 操作日志"]
        AI["AI 助手 / 智能出题 / 课程重排 / 知识图谱"]
    end

    subgraph Data["数据与基础设施"]
        PG["PostgreSQL + pgvector (业务 + 向量一体化)"]
        REDIS["Redis (缓存 / 会话 / 验证码)"]
        STORE["文件存储 (课件 / PDF / 音视频)"]
        LLM["外部 LLM / Embedding 服务"]
    end

    SUI --> Edge
    TUI --> Edge
    AUI --> Edge
    SEC --> REST
    REST --> Domain
    RT --> AI
    RT --> GOV
    FILE --> STORE
    LEARN --> PG
    TEACH --> PG
    GOV --> PG
    AI --> PG
    AI --> LLM
    SEC --> REDIS
    Domain --> REDIS
```

### 2. Grounded RAG 可信问答与 HITL 记忆闭环

```mermaid
flowchart LR
    Q["学生提问 (课程作用域)"] --> AUTH["权限校验 (课程可见 / 公开 / 私有)"]
    AUTH --> RET["pgvector 向量召回 + 关键词筛选"]
    RET --> RR["候选切片加权重排 (Rerank)"]
    RR --> GATE{"证据是否充分?"}
    GATE -- "否" --> REFUSE["返回证据不足提示 (禁止编造)"]
    GATE -- "是" --> SSE["SSE 流式输出 + 切片引用绑定"]
    SSE --> DRAFT["保存为草稿 / 记忆建议 (HITL)"]
    DRAFT --> CONFIRM["用户显式确认后方可入库"]
```

---

## 三端核心能力矩阵

| 角色端 | 核心模块 | 代表能力说明 |
| :--- | :--- | :--- |
| **学生端** | 学习工作台 · 课程中心 · AI 助手 · 强化工具 | 近 7 天学习时长与趋势图、月度日程；课程中心默认 **AI 智能排序** 与状态筛选；可溯源 AI 助手（会话/记忆/已保存草稿同屏）；交互式课程知识图谱；学习路径、课程音频、错题本、同伴互评、私信与公告 |
| **教师端** | 教学概览 · 作业测验 · 知识资产 · AI 出题 | 首屏待批改作业队列与学情风险预警；课程/班级/章节/资源编排与 RAG 切片联动；按章节生成与仿制试卷双模式 AI 出题（支持自动答案复核与插图开关）；在线测验提交记录与客观/主观混合批阅；教学活动流与数据分析 |
| **管理员端** | 平台概览 · 账号治理 · RAG 知识库 · 审计 | 学生/教师/管理员多角色权限与账号队列管理；课程、班级、资源、公告与系统开关统一配置；AI 知识库管理（文档解析状态、切片数、权限可见性分布、`PARTIAL` 续跑与重建索引）；内容审核与全量操作日志追踪 |

---

## 技术栈与工程质量

| 维度 | 核心选型 |
| :--- | :--- |
| **前端架构** | Vue 3.4 · Vite 7 · Vue Router · Pinia · Element Plus · Vue I18n（中英双语）· ECharts · D3 · Three.js |
| **后端架构** | Java 17 · Spring Boot 3.3.4 · Spring Security（JWT / OTP）· Spring AI · MyBatis-Plus · Flyway |
| **数据与实时通信** | PostgreSQL + `pgvector` · Redis · WebSocket（STOMP）· SSE 流式输出 |
| **AI 检索与编排** | 课程权限隔离检索 · 向量召回与重排（Rerank）· 证据链引用校验 · HITL 记忆与草稿确认 |
| **工程测试与交付** | Vitest · Playwright · ESLint / Prettier · 自定义 i18n 硬编码门禁 · Docker Compose |

<details>
<summary><b>展开查看 Paper-and-Ink 设计系统规范</b></summary>

- **双态色阶语义**：学习与教学端使用低视觉疲劳的暖宣纸浅色基调（`Paper & Ink`），管理员高频治理台提供低眩光岩灰深色表面（`Slate Dark`），全站统一遵循 CSS 变量 Token。
- **像素与排版秩序**：统一 `4px` 空间栅格、同心圆角（Concentric Radii）、表格等宽数字（`tabular-nums`），严禁无意义的紫蓝渐变、卡片套卡片与过度动效。
- **可访问性与国际化**：目标对齐 `WCAG 2.1 AA`，核心交互目标满足 `44×44px` 触控尺寸，支持 `200%` 文本缩放、`390 / 768 / 1440px` 响应式与 `prefers-reduced-motion` 降级；中英双语通过独立静态扫描门禁守卫。

</details>

<details>
<summary><b>展开查看最新前端验证快照（Batch A–E 全站收官）</b></summary>

| 检查维度 | 验证结果 |
| :--- | :--- |
| **硬编码中文扫描（`test:i18n`）** | `19` 个核心文件扫描通过（`0` 违规） |
| **生产构建（`vite build`）** | 通过（`5,190` 模块转换完成） |
| **反模板视觉检测（`impeccable detect`）** | `[]`（`0` 告警） |
| **单元测试（Vitest）** | `121 / 121` 测试文件 · `988 / 988` 用例全绿 |
| **真浏览器 59 路由审计（Playwright）** | **`57 / 59` 达到 `px = 0`** · `50 / 59` 像素与留白全 0 · `0` 横向溢出 · `0` 列失衡 · `0` 运行时错误 · `0` 旧品牌残留 |

<sub>注：剩余 `2` 条带轻微像素提示的路由（`/admin/profile`、`px=2`；`/leaderboard`、`px=1`）均系既有视觉契约测试显式锁定，刻意保持未动。上述结果来自当前前端源码配合仿真 API 数据验证，不等同于真实生产数据库或第三方 LLM 服务联调验收。</sub>

</details>

---

## 快速开始

### 环境依赖

- **Node.js** `20.19+` 或 `22.12+` 与 `npm`
- **Java 17** 与 **Maven**（或直接使用 Docker Compose）
- **PostgreSQL 16 + `pgvector`** 与 **Redis 7**

### 1. 配置环境变量

```bash
cp .env.example .env
```

请至少生成并填入一个长度 ≥ 32 字节（Base64 编码）的 `JWT_SECRET`，并按本地环境调整数据库、Redis 与可选的 AI / 邮件 / 语音配置。**请勿提交真实 `.env` 文件或任何密钥。**

### 方式 A：Docker Compose 一键启动（本地演示）

```bash
docker compose up -d --build
```

启动后访问前端 `http://localhost:5173`，后端 API 默认监听 `http://localhost:8080`。

> **提示**：根目录 `docker-compose.yml` 默认开启 `AI_MOCK_ENABLED=true` 且关闭 `RAG_ENABLED` 以便开箱体验，**不可直接用于生产环境**。

### 方式 B：本地源码分别启动

```bash
# 1. 启动后端（先确保 PostgreSQL/pgvector 与 Redis 已就绪，默认 8080）
cd learning-backend
mvn spring-boot:run

# 2. 启动前端（新开终端，默认 5173 并代理 /api、/files、/ws 至 127.0.0.1:8080）
cd learning-frontend
npm ci
npm run dev
```

### 常用检查命令

在 `learning-frontend/` 目录下执行：

```bash
npm run typecheck                                # TypeScript 试点类型检查
npm run test                                     # Vitest 单元测试
npm run test:i18n                                # 硬编码中文静态扫描门禁
node scripts/ui-route-inventory.cjs --check      # 路由清单一致性校验
npm run build                                    # 生产构建
```

### 仓库结构

```text
KnowHelm/
├── learning-frontend/        # Vue 3 + Vite 7 前端源码、Vitest 单测与 Playwright E2E
├── learning-backend/         # Spring Boot 3.3.4 后端源码、Flyway 迁移、Docker 与脚本
├── docs/                     # 开发、API、安全、数据库治理与 CI 验证文档
├── assets/                   # README 实机界面截图（10 张）
├── .github/workflows/ci.yml  # 前后端 CI 工作流
├── docker-compose.yml        # 本地多服务一键编排示例
├── .env.example              # 环境变量配置模板
├── PRODUCT.md                # 产品需求与验收边界
└── DESIGN.md                 # Paper-and-Ink 设计系统规范
```

---

## 路线图

- [x] **Paper-and-Ink 纸墨风全站重构**：完成学生 / 教师浅色工作台、管理员深色治理台与分栏认证页改造，全站品牌统一为「知航学苑」
- [x] **59 条业务路由像素与留白审计**：通过 Batch A–E 五批次收敛，修复全部可修复 `px > 0`、深色分页/开关/标签对比度及双边框问题
- [x] **默认 AI 智能排序课程中心 & 测验明细完善**：将 AI 排序收敛为默认下拉选项，补齐测验分值兜底与题型枚举映射
- [ ] **真实环境与外部模型质量评测**：补充真实 LLM Provider 下的 Grounded RAG 召回率、引用准确率与拒答边界基准集
- [ ] **辅助技术与真机回归**：完善 NVDA / VoiceOver 实测记录与移动端手势体验细节
- [ ] **仓库工程卫生与部署手册**：持续完善 Flyway 迁移治理、演示数据种子脚本与开源文档指引

---

<div align="center">
  <sub>Maintained by <a href="https://github.com/Mercury-hhn">Mercury</a> · KnowHelm（知航学苑）Open-Source AI Learning Platform</sub>
</div>
