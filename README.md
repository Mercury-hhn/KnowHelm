<div align="center">

# KnowHelm · 知航学苑

**AI-Native Online Learning Platform with Grounded RAG, Knowledge Graph & Multi-Role Workflows**

[![Vue 3](https://img.shields.io/badge/Vue-3-18181B?style=flat-square&logo=vuedotjs&logoColor=4FC08D)](https://vuejs.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3.4-18181B?style=flat-square&logo=springboot&logoColor=6DB33F)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-18181B?style=flat-square&logo=postgresql&logoColor=4169E1)](https://github.com/pgvector/pgvector)
[![Redis](https://img.shields.io/badge/Redis-Session_&_Cache-18181B?style=flat-square&logo=redis&logoColor=DC382D)](https://redis.io/)
[![Showcase](https://img.shields.io/badge/Type-Architecture_Showcase-2563EB?style=flat-square)](#)

</div>

> **Showcase Notice**：本仓库为 **KnowHelm（知航学苑）** 的架构设计与视觉展示仓库，完整业务源码保持私有维护。下方系统架构图、工程模块说明与界面预览均来自实际开发代码与工作台渲染。

---

## Overview

**KnowHelm** 是一套面向 **学生 / 教师 / 管理员** 三端协同的 AI 原生在线学习平台。与传统仅做“视频 + 题库”的 LMS 不同，KnowHelm 将 **可溯源的课程 RAG 引擎（Grounded RAG）**、**课程知识图谱** 与 **学习闭环工作流** 深度整合：

- **可信 AI 学习助手（Grounded RAG）**：基于 `PostgreSQL + pgvector` 实现课程资料切片召回与二次重排（Rerank），回答正文与来源证据分离呈现，支持精确定位文档段落与版本；证据不足或策略拒绝时拒绝编造替代答案。
- **Human-in-the-Loop 学习记忆与流式编排**：支持多轮 SSE 流式对话、活跃会话注册表（中途停止与断点续接）以及用户显式确认的长期记忆机制。
- **三角色完整工作流**：覆盖学生学习路径与间隔复习、教师课程与知识图谱编排/智能出题、管理员权限与审计治理。

---

## Interface Showcase

### 可信 AI 助手与证据溯源工作台

<p align="center">
  <img src="assets/assistant-desktop.png" alt="KnowHelm Grounded AI Assistant Workbench" width="96%" />
</p>

### 三角色协同工作区

| 学生工作区（学习中心与进度） | 教师工作区（教学概览与编排） | 管理员工作区（系统与审计治理） |
| :---: | :---: | :---: |
| ![Student Workspace](assets/student-home.png) | ![Teacher Workspace](assets/teacher-overview.png) | ![Admin Workspace](assets/admin-dashboard.png) |

---

## System Architecture

<p align="center">
  <img src="assets/system-architecture.png" alt="KnowHelm System Architecture" width="96%" />
</p>

### Core AI Conversation Pipeline

```mermaid
flowchart LR
    UI["Vue 3 Workbench<br/>SSE Stream + Citation Drawer"] --> API["AiController<br/>JWT & Course Scope Guard"]
    API --> ORCH["AssistantChatTurnOrchestrator<br/>Turn Lifecycle & Stream Registry"]
    ORCH --> RET["pgvector Retrieval<br/>Course-Scoped Chunks"]
    RET --> RERANK["AiRerankSubService<br/>Weighted Relevance Rerank"]
    RERANK --> EV["EvidenceChainService<br/>Source Version & Locator Binding"]
    EV --> LLM["Grounded LLM Stream<br/>Refuse on Insufficient Evidence"]
    ORCH -.-> MEM["AssistantMemoryService<br/>User-Confirmed HITL Memory"]
```

---

## Functional Scope & Tech Stack

| 维度 | 核心能力与技术选型 |
| --- | --- |
| **Frontend** | Vue 3 · Vite 7 · Vue Router · Pinia · Element Plus · Vue I18n · Vitest · Playwright E2E |
| **Backend** | Java 17 · Spring Boot 3.3.4 · Spring Security (JWT / OTP) · MyBatis-Plus · Flyway |
| **Data & Realtime** | PostgreSQL + `pgvector` · Redis · WebSocket (STOMP) · SSE Streaming |
| **Student Workflows** | 课程与资源学习、个性化学习路径、作业提交、在线测验、同伴互评、错题本、学习日历、可信 AI 助手 |
| **Teacher Workflows** | 课程与班级管理、教学资源切片准备、作业批改、题库与智能出题、知识图谱构建、学情分析 |
| **Admin Workflows** | RBAC 用户与角色管理、平台资源与公告、系统设置、操作日志与全量审计 |

---

<div align="center">
  <sub>Maintained by <a href="https://github.com/Mercury-hhn">Mercury</a> · Architecture Showcase</sub>
</div>
