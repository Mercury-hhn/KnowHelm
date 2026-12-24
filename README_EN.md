<p align="center">
  <img src="learning-frontend/public/favicon.svg" width="68" height="68" alt="KnowHelm logo" />
</p>

<h1 align="center">KnowHelm</h1>

<p align="center"><strong>One workspace for learning, teaching and grounded AI</strong><br />Courses, evidence-backed answers, knowledge graphs and teaching workflows.</p>

<p align="center">
  <a href="https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml"><img src="https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI" /></a>
  <img src="https://img.shields.io/badge/Vue-3-42B883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue 3" />
  <img src="https://img.shields.io/badge/Spring_Boot-3-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot" />
  <img src="https://img.shields.io/badge/PostgreSQL-pgvector-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL + pgvector" />
</p>

<p align="center">
  <a href="README.md">简体中文</a> ·
  English ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#core-design">Architecture</a> ·
  <a href="#engineering-checks">Tests</a>
</p>

<p align="center">
  <a href="assets/courses-desktop.png"><img src="assets/courses-desktop.png" alt="KnowHelm course workspace" width="96%" /></a>
</p>
<p align="center"><sub>Course discovery and learning progress, with paper-and-ink UI.</sub></p>

---

## What you can do

<table>
<tr><td width="50%"><b>Learn with evidence</b><br/>Course-scoped retrieval, citations and user-confirmed memory.</td><td width="50%"><b>Teach and assess</b><br/>Create assignments and quizzes, grade work and review learning activity.</td></tr>
<tr><td><b>Explore connected ideas</b><br/>Knowledge graph, learning paths and course resources.</td><td><b>Manage AI knowledge</b><br/>Document indexing, access scopes, roles and audit trails.</td></tr>
</table>

## Product tour

### AI learning assistant

<p align="center">
  <a href="assets/assistant-desktop.png"><img src="assets/assistant-desktop.png" alt="AI assistant with sources and conversation workspace" width="100%" /></a>
</p>

### Teacher question studio

<p align="center">
  <a href="assets/teacher-question-studio.png"><img src="assets/teacher-question-studio.png" alt="Teacher AI question studio" width="100%" /></a>
</p>

<details>
<summary>More screens: student, teacher and admin</summary>

[![Student dashboard](assets/student-home.png)](assets/student-home.png)

[![Knowledge graph](assets/knowledge-graph.png)](assets/knowledge-graph.png)

[![Teacher dashboard](assets/teacher-overview.png)](assets/teacher-overview.png)

[![Quiz detail](assets/teacher-quiz-detail.png)](assets/teacher-quiz-detail.png)

[![Admin dashboard](assets/admin-dashboard-dark.png)](assets/admin-dashboard-dark.png)

[![RAG management](assets/admin-rag-dark.png)](assets/admin-rag-dark.png)

[![Login](assets/auth-login.png)](assets/auth-login.png)

</details>

> Screenshots use the frontend with simulated business data. Real AI, embedding, email and voice services require configuration. This repository provides source code, tests, Docker configuration and technical documentation.

## Quick start

Requirements: Node.js 20.19+ or 22.12+, Java 17, PostgreSQL 16 with pgvector, Redis 7. Docker Compose provides a local demo.

```bash
cp .env.example .env
# Configure JWT_SECRET (at least 32 bytes, Base64) using the template
docker compose up -d --build
```

Frontend: http://localhost:5173 · Backend: http://localhost:8080

The demo enables AI Mock and disables RAG by default; no model API key is needed. It is not a production configuration. Do not commit real secrets.

<details>
<summary>Run from source without Docker</summary>

```bash
# Terminal 1: prepare PostgreSQL/pgvector and Redis first
cd learning-backend
mvn spring-boot:run
```

```bash
# Terminal 2
cd learning-frontend
npm ci
npm run dev
```

</details>

## Core design

Grounded RAG incorporates document access permissions into retrieval, reranks candidate chunks, attaches references, and signals insufficient evidence when applicable. Memory persistence requires user confirmation.

```mermaid
flowchart LR
    A["Course question"] --> B["Access check"]
    B --> C["Retrieve and rerank"]
    C --> D{"Enough evidence?"}
    D -- "Yes" --> E["Stream answer + citations"]
    D -- "No" --> F["Insufficient evidence"]
    E --> G["User-confirmed draft / memory"]
```

| Layer | Technologies |
| --- | --- |
| Frontend | Vue 3 · Vite · Pinia · Element Plus · ECharts · D3 |
| Backend | Java 17 · Spring Boot · Spring Security · Spring AI · MyBatis-Plus |
| Data and messaging | PostgreSQL / pgvector · Redis · Flyway · WebSocket · SSE |
| Delivery | Docker Compose · Vitest · Playwright · GitHub Actions |

## Engineering checks

Local verification on 2026-12-24 (Node 20.20.2 / npm 10.8.2): **121 test files and 988 frontend tests passed**. Type checking, 62-route inventory, i18n scan, production build, and four Flyway history-checker regression tests passed.

See the live CI badge and [Actions](https://github.com/Mercury-hhn/KnowHelm/actions) for remote workflow status. Local results are not production or live-model acceptance tests.

```bash
cd learning-frontend
npm ci
npm run typecheck
npm run test
npm run test:i18n
node scripts/ui-route-inventory.cjs --check
npm run build
```

## Further reading

- [Product requirements and acceptance scope](PRODUCT.md) · [Design system](DESIGN.md)
- [Database governance](docs/database-governance.md) · [CI validation](docs/CI_VALIDATION.md)
- [Archived full README (architecture, feature matrix, roadmap, and validation notes)](https://github.com/Mercury-hhn/KnowHelm/blob/51fca01ccd32c656070541aaacdd2f5e3c6ffbd4/README_EN.md)

Maintained by [Mercury](https://github.com/Mercury-hhn).
