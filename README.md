<div align="center">

# KnowHelm · 知航学苑

**AI 原生在线学习、课程知识图谱与三端协同教学平台**

[![Vue 3](https://img.shields.io/badge/Vue-3-18181B?style=flat-square&logo=vuedotjs&logoColor=4FC08D)](https://vuejs.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3.4-18181B?style=flat-square&logo=springboot&logoColor=6DB33F)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-18181B?style=flat-square&logo=postgresql&logoColor=4169E1)](https://github.com/pgvector/pgvector)
[![Redis](https://img.shields.io/badge/Redis-Cache_&_Session-18181B?style=flat-square&logo=redis&logoColor=DC382D)](https://redis.io/)
[![Playwright](https://img.shields.io/badge/Playwright-E2E_Verified-18181B?style=flat-square&logo=playwright&logoColor=2EAD33)](https://playwright.dev/)

</div>

> **项目说明**：本仓库为 **KnowHelm（知航学苑）** 的产品展示与功能说明仓库（完整业务源码私有维护）。下方全部界面截图均由前端真实源码渲染输出。

---

## 一、项目简介

**KnowHelm（知航学苑）** 是一套面向 **学生、教师与平台管理员** 的全栈 AI 原生在线教学与学习服务平台。它不只是把课程视频、作业和考试搬到网页上，而是围绕 **「学得进去、问得可信、教得高效、管得清晰」** 四个核心诉求，把 **可溯源课程 AI 助手（Grounded RAG）**、**学习路径与间隔复习**、**教师智能出题与学情预警** 以及 **平台级审计治理** 整合到了同一套现代化工作台中。

---

## 二、真实界面预览

### 1. 学生端：学习工作台首页 & 可信 AI 助手

<p align="center">
  <img src="assets/student-home.png" alt="学生端学习工作台首页" width="96%" />
  <br/>
  <sub>学生端首页：一屏聚合近 7 天学习时长、待处理作业、课程平均进度、学习趋势分析柱状图与个人日程，支持 <code>Ctrl+K</code> 全局搜索与深浅主题切换。</sub>
</p>

<p align="center">
  <img src="assets/assistant-desktop.png" alt="可信 AI 学习助手与证据工作区" width="96%" />
  <br/>
  <sub>可信 AI 助手（Grounded RAG）：对话正文与右侧「证据工作区」分离呈现，每条结论强制附带课程资料切片编号与精确原文位置；证据不足或策略拒绝时绝不编造替代答案。</sub>
</p>

### 2. 学生端：课程中心 & 沉浸式资料学习页

| 课程中心（进度衔接建议 + 多维筛选） | 沉浸式资源学习页（在线预览 + 计时 + 笔记 + 随堂自测） |
| :---: | :---: |
| ![课程中心](assets/courses-desktop.png) | ![沉浸式资源学习页](assets/resource-study-desktop.png) |

### 3. 教师端与管理员端：教学预警工作台 & 平台治理中心

| 教师工作台（待批改队列 + 学情风险预警 + AI 出题入口） | 管理员工作台（账号治理 + 审计日志 + 资源与系统配置） |
| :---: | :---: |
| ![教师工作台](assets/teacher-overview.png) | ![管理员工作台](assets/admin-dashboard.png) |

---

## 三、核心功能详细介绍

### 1. 学生端：从「找课学」到「学懂并复习」的完整闭环
- **个性化学习工作台**：自动统计近 7 天有效学习时长、全站学习排名与待办截止提醒，结合课程进度给出“继续学习”的直达入口。
- **沉浸式资源学习**：单页集成文档/视频预览、实时学习会话计时器、自动保存的学习笔记、完成进度清单与随堂自测题，学完即测即记录。
- **可信 AI 学习助手**：
  - 支持在「知识模式（基于课程资料溯源回答）」与「通用模式」间按需切换；
  - 后端基于 `PostgreSQL + pgvector` 召回当前课程范围内的资料切片并二次重排，输出 SSE 流式回答的同时在右侧证据栏展示精确引用出处与版本；
  - 支持中途停止生成、断点续接，以及需要学生显式确认才入库的 Human-in-the-Loop 学习记忆。
- **学习强化工具箱**：内置学习路径规划、同伴互评任务、自动错题本、间隔复习、学习日历、课程音频（Podcasts）、成就中心与实时私信/公告。

### 2. 教师端：减负增效的数字化教学协同台
- **教学概览与学情风险预警**：登录后首屏直出“待批改作业队列”和“高风险预警”（自动识别作业完成率偏低、活跃度下降与缺勤风险学生），帮助教师第一时间精准干预。
- **课程与知识资产编排**：支持课程与班级管理、教学资源上传与 RAG 切片预处理、可视化课程知识图谱搭建。
- **智能出题与在线测验**：结合课程知识资产提供 AI 辅助出题工作流，支持在线测验发布、自动/人工混合阅卷与多维教学数据分析。

### 3. 管理员端：规范可控的平台运营与审计治理
- **账号与角色治理**：统一管理学生、教师与管理员多角色权限（基于 Spring Security + JWT / OTP），提供新账号治理队列与批量导入支持。
- **全量内容与审计监控**：对课程、班级、教学资源、公告、系统配置实行统一管控，保留完整操作日志、内容审核记录与可追溯治理动作。

---

## 四、技术栈与工程质量

| 维度 | 核心选型与工程实践 |
| --- | --- |
| **前端架构** | Vue 3 · Vite 7 · Vue Router · Pinia · Element Plus · Vue I18n（中英切换）· 响应式桌面/移动端适配 |
| **后端架构** | Java 17 · Spring Boot 3.3.4 · Spring Security（JWT / OTP）· MyBatis-Plus · Flyway 数据库版本迁移 |
| **数据与实时通信** | PostgreSQL + `pgvector`（业务数据与向量检索一体化）· Redis · WebSocket（STOMP）· SSE 流式输出 |
| **AI 检索与编排** | 课程权限隔离检索 · 向量召回与加权重排（Rerank）· 证据链引用校验 · 活跃流式会话注册表 · HITL 记忆 |
| **测试与交付** | Vitest 单元测试 · Playwright 端到端 UI/无障碍/响应式回归测试 · Docker Compose 一键编排 |

---

<div align="center">
  <sub>Maintained by <a href="https://github.com/Mercury-hhn">Mercury</a> · Product Showcase</sub>
</div>
