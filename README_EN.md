# KnowHelm

**An AI-assisted learning platform for students, teachers, and administrators.** Bring courses, assignments, quizzes, and evidence-backed AI assistance together in one workspace.

[简体中文](README.md) · English

[![CI](https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Mercury-hhn/KnowHelm/actions/workflows/ci.yml)
![Vue 3](https://img.shields.io/badge/Vue-3-4FC08D?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3.4-6DB33F?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-pgvector-4169E1?style=flat-square)
![Java](https://img.shields.io/badge/Java-17-18181B?style=flat-square)

[Demo](#demo) · [Quick start](#quick-start) · [Core design](#core-design) · [Engineering checks](#engineering-checks)

## Demo

[![AI learning assistant: course context, citations and conversation workspace](assets/assistant-desktop.png)](assets/assistant-desktop.png)

Students can ask questions within a course, inspect cited material, and manage conversations, drafts, and memories. Click the image for the full-resolution view.

- **Student:** course discovery, learning progress, knowledge graphs, assignments and review.
- **Teacher:** course and class management, grading queue, chapter-based quiz generation, and feedback.
- **Administrator:** account and role management, document indexing, knowledge visibility, and audit logs.

<details>
<summary>Student dashboard, courses and knowledge graph</summary>

![Student dashboard](assets/student-home.png)
![Courses](assets/courses-desktop.png)
![Knowledge graph](assets/knowledge-graph.png)

</details>

<details>
<summary>Teacher dashboard, quiz generation and grading</summary>

![Teacher dashboard](assets/teacher-overview.png)
![Question studio](assets/teacher-question-studio.png)
![Quiz detail](assets/teacher-quiz-detail.png)

</details>

<details>
<summary>Administration and authentication</summary>

![Admin dashboard](assets/admin-dashboard-dark.png)
![RAG management](assets/admin-rag-dark.png)
![Login](assets/auth-login.png)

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
