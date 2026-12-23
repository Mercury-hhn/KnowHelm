<div align="center">

# KnowHelm · Zhihang Academy

**AI-Native Online Learning Platform with Grounded RAG, Knowledge Graphs & Multi-Role Teaching Workflows**

<p>
  <a href="./README.md">简体中文</a> · <b>English</b>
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
  <a href="#why-knowhelm">Why KnowHelm</a> ·
  <a href="#ui-gallery">UI Gallery</a> ·
  <a href="#architecture--grounded-rag-pipeline">Architecture</a> ·
  <a href="#multi-role-capabilities">Capabilities</a> ·
  <a href="#tech-stack--engineering-quality">Tech Stack & Quality</a> ·
  <a href="#quick-start">Quick Start</a> ·
  <a href="#roadmap">Roadmap</a>
</p>

<br />

<img src="assets/student-home.png" alt="KnowHelm Student Workspace Home" width="96%" />

</div>

> [!NOTE]
> This repository now publishes the cleaned, **full-stack open-source codebase** for **KnowHelm (Zhihang Academy / 知航学苑)**—including frontend, backend, tests, Docker Compose, and core documentation (published on a clean history without local debug artifacts). Screenshots below are rendered from the actual frontend codebase in headless Chromium against mock fixtures; live LLM, embedding, email, and speech providers require your own keys configured from `.env.example`. The UI labels in these captures reflect the Simplified Chinese locale (`zh-CN`); full `zh-CN` / `en-US` internationalization is built in.

---

## Why KnowHelm

Traditional LMS platforms excel at course rosters, assignments, and grades, yet struggle to answer *"which exact slide backs this explanation?"*. Generic AI chat wrappers answer fluently, yet lack course-level access control, learning progress context, and auditable governance. **KnowHelm** unifies Grounded RAG, interactive knowledge graphs, study loops, and multi-role operations inside one cohesive workspace:

| Dimension | Traditional LMS | Generic AI Chat Wrapper | **KnowHelm · Zhihang Academy** |
| :--- | :---: | :---: | :--- |
| **Grounding & Access Control** | No native AI or disconnected links | Unbounded generation, hallucination-prone | **Course-scoped retrieval + chunk-level citations + abstention on low evidence** |
| **Closed-Loop Learning** | Fragmented courses, tasks & tests | Stateless chats, no mastery tracking | **Home hub + default AI smart-sorted catalog + knowledge graph + wrong-question review** |
| **Instructor Co-pilot** | Manual question authoring & delayed stats | Repetitive copy-pasting of lecture slides | **Grading queue + risk alerts + chapter-grounded AI question studio & exam cloning** |
| **RAG & Audit Governance** | No vector index or AI governance | Black-box prompts, opaque ingestion | **Dark RAG console (chunk counts, `READY`/`PARTIAL` resume) + full activity logs** |
| **Design System & A11y** | Template-heavy, saturated dashboards | Single-column chat bubble shell | **Paper-and-Ink editorial UI + light/dark surfaces + 4px grid + bilingual i18n** |

---

## UI Gallery

### Student Workspace · Paper-and-Ink Light Theme

One calm screen surfaces 7-day study hours, pending assignments, weighted course progress, weekly trend charts, and a monthly schedule. The AI Learning Assistant pairs course-scoped conversations with sessions, memories, and saved drafts; the Course Catalog defaults to **AI smart sort**; and the interactive Knowledge Graph links concepts directly to resources, chapters, and tutor prompts.

<p align="center">
  <img src="assets/assistant-desktop.png" alt="AI Learning Assistant with Sessions, Memories and Saved Drafts" width="96%" />
  <br />
  <sub><b>AI Learning Assistant</b>: Course-aware tutoring with quick actions (explain concept, summarize, generate quiz, analyze problem), pinned references, and <b>Human-in-the-Loop</b> memory confirmation before anything enters active prompts.</sub>
</p>

| Course Catalog (Default AI Smart Sort & Filters) | Interactive Knowledge Graph (Filters + Resource Links) |
| :---: | :---: |
| ![Course Catalog](assets/courses-desktop.png) | ![Interactive Knowledge Graph](assets/knowledge-graph.png) |

### Teacher Workspace · Intelligent Teaching & Question Studio

Structured around action-first triage: urgent submissions and risk alerts surface above courses and activity streams. The AI Question Studio supports both chapter-grounded generation and exam-paper cloning, with automatic answer verification and slide-figure grounding toggles.

| Teacher Overview (Grading Queue, Risk Alerts & Feed) | AI Question Studio (Chapter Quick-Pick & Controls) |
| :---: | :---: |
| ![Teacher Overview](assets/teacher-overview.png) | ![AI Question Studio](assets/teacher-question-studio.png) |

### Admin Workspace · Dark Platform & RAG Governance

Purpose-built on a low-glare slate dark surface for sustained operational scanning. The dashboard consolidates onboarding account queues, recent governance actions, and module counts, while the AI Knowledge Base console manages ingestion, visibility scopes, `READY`/`PARTIAL` resumable parsing, and index rebuilds.

| Admin Dashboard (Dark Mode · Queues & Governance) | AI Knowledge Base / RAG Console (Dark Mode) |
| :---: | :---: |
| ![Admin Dashboard](assets/admin-dashboard-dark.png) | ![AI Knowledge Base RAG Console](assets/admin-rag-dark.png) |

<details>
<summary><b>More screenshots (Split Auth Sign-In & Quiz Detail / Grading)</b></summary>

<br />

| Split Sign-In (Password / Phone / Email + Theme & Locale) | Quiz Detail & Grading (Submissions & Score Breakdown) |
| :---: | :---: |
| ![Split Sign-In](assets/auth-login.png) | ![Quiz Detail & Grading](assets/teacher-quiz-detail.png) |

</details>

---

## Architecture & Grounded RAG Pipeline

### 1. High-Level System Architecture

```mermaid
flowchart TB
    subgraph Client["Frontend Layer (Vue 3 SPA / PWA)"]
        SUI["Student Workspace (Paper Light)"]
        TUI["Teacher Co-pilot (Paper Light)"]
        AUI["Admin Console (Slate Dark)"]
    end

    subgraph Edge["Access & Security Layer (Spring Boot 3.3.4)"]
        SEC["Spring Security (JWT / OTP / RBAC)"]
        REST["REST API (/api)"]
        RT["WebSocket STOMP (/ws) & SSE Streaming"]
        FILE["Media & Resource Delivery (/files)"]
    end

    subgraph Domain["Core Domain & AI Orchestration"]
        LEARN["Courses / Chapters / Resources / Learning Path"]
        TEACH["Assignments / Peer Review / Quizzes / Alerts"]
        GOV["Users / Moderation / Notices / Audit Logs"]
        AI["AI Tutor / Question Studio / Rerank / Knowledge Graph"]
    end

    subgraph Data["Data & External Services"]
        PG["PostgreSQL + pgvector (Relational + Vectors)"]
        REDIS["Redis (Cache / Sessions / OTP)"]
        STORE["Object / Local Storage (PDFs / Media)"]
        LLM["External LLM & Embedding Providers"]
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

### 2. Grounded RAG & Human-in-the-Loop Memory Flow

```mermaid
flowchart LR
    Q["Student Query (Course Scope)"] --> AUTH["RBAC Check (Course / Public / Private)"]
    AUTH --> RET["pgvector Retrieval + Filters"]
    RET --> RR["Weighted Rerank"]
    RR --> GATE{"Sufficient Evidence?"}
    GATE -- "No" --> REFUSE["Abstain Explicitly (No Fabrication)"]
    GATE -- "Yes" --> SSE["SSE Stream + Chunk Citation Binding"]
    SSE --> DRAFT["Saved Draft / Memory Suggestion (HITL)"]
    DRAFT --> CONFIRM["Persisted Only After User Confirmation"]
```

---

## Multi-Role Capabilities

| Role | Core Modules | Highlights |
| :--- | :--- | :--- |
| **Student** | Home · Courses · AI Assistant · Reinforcement Tools | 7-day study hours, weekly chart & calendar; default **AI smart-sorted** course catalog; grounded AI assistant with sessions, memories & saved drafts; interactive knowledge graph; learning paths, course podcasts, wrong-question book, peer reviews, messages & notices |
| **Teacher** | Overview · Assignments & Quizzes · Knowledge Assets · AI Studio | Priority grading queue and academic risk alerts; course/class/chapter/resource orchestration synced with RAG chunks; dual-mode AI Question Studio (by chapter or cloned exam) with verification toggles; mixed auto/manual quiz grading and analytics |
| **Admin** | Dashboard · Users · RAG Console · Audit | Multi-role account governance; centralized control over courses, classes, resources, notices & feature flags; AI Knowledge Base management (chunk counts, visibility scopes, `PARTIAL` resume & rebuild); content moderation and immutable activity logs |

---

## Tech Stack & Engineering Quality

| Layer | Technologies |
| :--- | :--- |
| **Frontend** | Vue 3.4 · Vite 7 · Vue Router · Pinia · Element Plus · Vue I18n (`zh-CN` / `en-US`) · ECharts · D3 · Three.js |
| **Backend** | Java 17 · Spring Boot 3.3.4 · Spring Security (JWT / OTP) · Spring AI · MyBatis-Plus · Flyway |
| **Data & Realtime** | PostgreSQL + `pgvector` · Redis · WebSocket (STOMP) · Server-Sent Events (SSE) |
| **AI & Retrieval** | Course-scoped retrieval · Vector recall & reranking · Citation provenance checks · HITL memory & drafts |
| **Testing & Delivery** | Vitest · Playwright · ESLint / Prettier · Static hardcoded-i18n guard · Docker Compose |

<details>
<summary><b>Paper-and-Ink Editorial Design System</b></summary>

- **Intentional Surface Polarity**: Warm paper-toned light surfaces for reading-heavy student and teacher workflows, paired with low-glare slate dark surfaces for sustained admin operations—driven uniformly through CSS design tokens.
- **Spatial Discipline**: Strict `4px` spacing grid, concentric nested border radii, `tabular-nums` alignment for tables and KPIs, and zero gratuitous purple gradients, nested box-in-box clutter, or distracting motion.
- **Accessibility & Localization**: Designed toward `WCAG 2.1 AA` with `44×44px` interactive targets, `200%` text scaling, `390 / 768 / 1440px` responsive layouts, `prefers-reduced-motion` fallbacks, and automated bilingual i18n checks.

</details>

<details>
<summary><b>Latest Frontend Verification Snapshot (Batch A–E Sweep)</b></summary>

| Gate | Result |
| :--- | :--- |
| **Hardcoded i18n scan (`test:i18n`)** | Passed across `19` core files (`0` violations) |
| **Production build (`vite build`)** | Passed (`5,190` modules transformed) |
| **Anti-slop UI scan (`impeccable detect`)** | `[]` (`0` findings) |
| **Unit tests (Vitest)** | `121 / 121` test files · `988 / 988` tests passed |
| **Headless Chrome 59-route audit** | **`57 / 59` at `px = 0`** · `50 / 59` zero pixel & whitespace issues · `0` horizontal overflow · `0` column imbalance · `0` runtime errors · `0` legacy brand strings |

<sub>Note: The remaining `2` routes with minor pixel notices (`/admin/profile`, `px=2`; `/leaderboard`, `px=1`) are explicitly locked by existing visual contract assertions and intentionally preserved. All figures reflect frontend source verification against mock APIs rather than live production database or third-party LLM SLA benchmarks.</sub>

</details>

---

## Quick Start

### Prerequisites

- **Node.js** `20.19+` or `22.12+` with `npm`
- **Java 17** & **Maven** (or run via Docker Compose)
- **PostgreSQL 16 + `pgvector`** and **Redis 7**

### 1. Configure Environment Variables

```bash
cp .env.example .env
```

Generate a random Base64-encoded `JWT_SECRET` (at least 32 random bytes) and update database, Redis, and optional AI / mail / TTS settings as needed. **Never commit real `.env` files or API keys.**

### Option A: Docker Compose (Local Demo)

```bash
docker compose up -d --build
```

Open `http://localhost:5173` for the frontend; the backend API listens on `http://localhost:8080`.

> **Note**: `docker-compose.yml` enables `AI_MOCK_ENABLED=true` and disables `RAG_ENABLED` by default for quick local evaluation. **Do not use it directly in production.**

### Option B: Run from Source

```bash
# 1. Start backend (requires PostgreSQL/pgvector & Redis, port 8080)
cd learning-backend
mvn spring-boot:run

# 2. Start frontend (new terminal, port 5173 proxying /api, /files, /ws to 127.0.0.1:8080)
cd learning-frontend
npm ci
npm run dev
```

### Verification Commands

Run inside `learning-frontend/`:

```bash
npm run typecheck                                # Gradual TypeScript check
npm run test                                     # Vitest unit tests
npm run test:i18n                                # Hardcoded i18n static guard
node scripts/ui-route-inventory.cjs --check      # Route inventory check
npm run build                                    # Production build
```

### Repository Structure

```text
KnowHelm/
├── learning-frontend/        # Vue 3 + Vite 7 app, Vitest unit tests & Playwright E2E
├── learning-backend/         # Spring Boot 3.3.4 API, Flyway migrations, Docker & scripts
├── docs/                     # Dev, API, security, DB governance & CI docs
├── assets/                   # 10 verified README UI screenshots
├── .github/workflows/ci.yml  # Frontend & backend CI pipelines
├── docker-compose.yml        # Local multi-service stack example
├── .env.example              # Environment variable template
├── PRODUCT.md                # Product scope & acceptance criteria
└── DESIGN.md                 # Paper-and-Ink design system spec
```

---

## Roadmap

- [x] **Paper-and-Ink Full-Site Redesign**: Refreshed student/teacher light workspaces, admin dark governance console, and split authentication pages under unified **KnowHelm / 知航学苑** branding
- [x] **59-Route Pixel & Whitespace Audit**: Completed Batches A–E, resolving all fixable `px > 0` spacing deviations, dark-mode contrast defects (switches, pagination, tags), and double input borders
- [x] **Default AI Smart-Sorted Catalog & Quiz Detail Polish**: Consolidated AI reordering into the default sort selector and added safe score fallbacks & question-type enum mappings
- [ ] **Live LLM Grounding Benchmark**: Publish retrieval recall, citation accuracy, and abstention metrics against live model providers
- [ ] **Assistive Tech & Device QA**: Record real NVDA / VoiceOver sessions and mobile touch-gesture passes
- [ ] **Repository Hygiene & Deployment Docs**: Streamline Flyway migration governance, seed scripts, and self-hosting guides

---

<div align="center">
  <sub>Maintained by <a href="https://github.com/Mercury-hhn">Mercury</a> · KnowHelm (Zhihang Academy) Open-Source AI Learning Platform</sub>
</div>
