# InterviewIQ

![CI](https://github.com/TomDavidGiron/InterviewIQ/actions/workflows/ci.yml/badge.svg)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![PostgreSQL + pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-336791)

**An AI technical-interview coach.** Paste a job posting (or pick a topic), answer 10 questions by typing or speaking, and get each answer graded against a knowledge base, an adaptive next question, and a final diagnosis with a study plan.

### 👉 [Try it live: interviewiqtraining.com](https://interviewiqtraining.com)

No sign-up needed.

<!-- Demo GIF: a 10-second recording of an interview with a voice answer goes here -->

---

## At a glance

- **Retrieval measured, not guessed:** on a 169-query test set, hybrid search + LLM reranking finds a correct note in the top 5 for **99.7%** of queries (MRR **0.978**), and returns nothing for **6/6** off-topic queries.
- **Job-specific interviews that fit the job:** an LLM judge rates the questions for an ML job **4.4 / 5** for relevance, up from 3.0 before skill ranking and ML questions were added.
- **1,564 questions** (1,367 open, 124 multiple-choice, 73 coding) and a **195-note** knowledge base across 13 topics.
- **Voice answers** with guards that stop silence or noise from turning into text.
- **Built for a public demo:** per-IP rate limits, daily cost caps on OpenAI usage, sessions that survive restarts, and a full fallback when no API key is set.
- **156 backend tests + 7 frontend tests**, run by GitHub Actions on every push. The paid OpenAI evals run on demand.

---

## Architecture

```mermaid
flowchart LR
    U[Browser<br/>React + MUI<br/>Vercel] -->|REST| API

    subgraph Railway
        API[Spring Boot 3.5 API]
        API --> ENG[Interview engine<br/>+ adaptive agent]
        API --> JOB[Job intake<br/>scrapers / OCR / text]
        API --> VOICE[Transcription]
        ENG --> RAG[RAG retrieval]
        ENG --> EVAL[Answer evaluation<br/>+ final feedback]
    end

    RAG --> PG[(PostgreSQL<br/>pgvector + full-text)]
    ENG --> PG
    JOB --> ENG

    EVAL -->|gpt-6-luna| OAI[OpenAI]
    RAG -->|embeddings, gpt-6-luna rerank| OAI
    VOICE -->|gpt-transcribe| OAI
```

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Flyway |
| Database | PostgreSQL 15 + pgvector (vectors) + built-in full-text search |
| AI | OpenAI: `gpt-6-luna` (grading, feedback, reranking), `text-embedding-3-small`, `gpt-transcribe` |
| Job intake | schema.org JobPosting parsing, Jsoup, Playwright, Selenium, Tesseract OCR |
| Frontend | React 19, Material UI 7, Axios |
| Infrastructure | Railway (API + DB), Vercel (frontend), GitHub Actions (CI), Testcontainers (integration tests) |

---

## How it works

### Interview flow

```
POST /start or /job-specific
  -> pick 10 questions (topic or job skills, difficulty-weighted, mix of open / multiple-choice / code)

POST /{id}/answer            (repeated)
  -> retrieve relevant knowledge notes (RAG)
  -> grade the answer with gpt-6-luna using those notes (keyword scoring if no API key)
  -> adaptive agent: next question, a follow-up on a missing concept, harder/easier, or finish early

GET /{id}/summary
  -> diagnosis, strengths, weaknesses and a 3-step study plan
  -> per-skill scores saved to the user's skill graph
```

The **adaptive agent** raises the difficulty after 2 passes in a row and lowers it after 2 fails, asks at most one follow-up per question when a key concept is missing, and ends early if the score falls below 40% after question 7.

### RAG pipeline

```
question text + tags
  -> vector search (pgvector, cosine)  --+
                                         +-> merge with Reciprocal Rank Fusion (k = 60)
  -> keyword search (Postgres full-text)-+
  -> top 20 candidates reranked by gpt-6-luna
  -> drop results below similarity 0.25 (unless the note contains every query term)
  -> top notes go into the grading prompt
```

The knowledge base is 195 hand-written concept notes in `backend/src/main/resources/knowledge/*.md` (Java, Spring, SQL, system design, ML, security, testing, and more). Each `##` section is one chunk. Notes are embedded incrementally at startup: only new or changed sections are re-embedded.

### Job-specific interviews

1. **Get the posting:** from a URL (schema.org `JobPosting` data first, then site-specific scrapers, then a Jsoup → Playwright → Selenium fallback chain), from pasted text, or from a screenshot via OCR. LinkedIn and Indeed block scraping, so use paste or screenshot for those.
2. **Find the skills:** a skill counts most if it's in the job title, then if it's in the must-have section, then by how often the posting mentions it. Skills that appear only under "nice to have" rank last. The role (backend, frontend, ML engineer, …) comes from the title.
3. **Pick questions** in skill order. The multiple-choice and coding slots go to the top skills, and a question gets a bonus when it mentions terms from the posting.

### Voice answers

The browser records the answer, the backend transcribes it, and the text lands in the answer box so the user can edit it before sending. Speech models invent text when they hear silence, so there are three guards:

- The browser measures the mic level and doesn't send a recording with no speech.
- The question is never sent to the model as a prompt. An instruction-following model would answer it.
- The backend discards transcripts that can't have been spoken: markdown, more words than the recording is long enough for, or the known phrases models make up for silence.

The audio is never stored.

---

## Evaluation

The evals are JUnit tests tagged `eval`. They run against a real pgvector database (Testcontainers) and the real OpenAI API.

### Retrieval: 169 test queries

The gold set has 39 bank questions, 54 paraphrases, 52 keyword queries, 12 queries with confusable answers, 6 queries that need two notes, and 6 off-topic queries that should return nothing.

| Mode | recall@5 | MRR | hit@1 | off-topic → empty |
|---|---|---|---|---|
| Vector only | 0.951 | 0.912 | 0.877 | 6/6 |
| Vector + rerank | 0.979 | 0.972 | 0.963 | 6/6 |
| Hybrid (vector + full-text, RRF) | 0.954 | 0.887 | 0.834 | 6/6 |
| **Hybrid + rerank (production)** | **0.997** | **0.991** | **0.982** | **6/6** |

### Question quality: LLM judge

`gpt-6-luna` grades the questions planned for a set of sample job postings (backend, frontend, ML, …) on relevance, depth and specificity (1–5). Overall relevance is **4.05–4.19**. For the ML-engineer job, relevance went from **3.0 to 4.4** after skill ranking and ML questions were added (judged by `gpt-4o`). When `gpt-4o` was retired the judge moved to `gpt-6-luna`, which is stricter on depth (2.2–2.4, where `gpt-4o` gave 3.2–3.6 on earlier runs), so the eval thresholds were reset.

### Decisions the numbers made

- **Kept hybrid search.** On its own it scores *lower* than vector search. With reranking it scores highest, and it's the only mode that gets exact keyword queries right (keyword recall 1.00).
- **Lowered the similarity cutoff from 0.30 to 0.25.** Off-topic queries never scored above 0.22, while 0.30 was throwing away 9 correct matches.
- **Let exact matches through the cutoff.** Short keyword queries can have low vector similarity even when a note is a perfect match, so a note containing every query term skips the cutoff.

### Run the evals

```bash
cd backend
OPENAI_API_KEY=sk-... ./mvnw test -Peval    # needs Docker; about 35 minutes
```

On GitHub they run only when started by hand (Actions → CI → Run workflow), because they cost money.

---

## Running a public demo

- **Rate limit:** 20 requests per minute per IP on every endpoint that does real work (Bucket4j). Behind Railway's proxy the client IP comes from `X-Real-IP`, and client-supplied forwarding headers are not trusted.
- **Daily cost caps:** site-wide limits on new interviews (50 a day) and transcriptions (200 a day), which put a ceiling on the OpenAI bill. Interviews already in progress are never cut off.
- **Restart-safe sessions:** the full session state is saved as JSON on every answer and restored after a restart or redeploy.
- **Works without an API key:** grading falls back to keyword matching and feedback to rule-based diagnosis.
- **No accounts:** each browser gets a random guest ID that keeps its history and skill graph.
- **Usage stats:** an optional, token-protected endpoint gives the owner interview and visitor counts. It's off unless configured.

---

## Run it locally

### Docker (whole stack)

```bash
export OPENAI_API_KEY=sk-...   # optional: without it the app uses keyword scoring
docker compose up --build
```

Frontend at http://localhost:3000, API at http://localhost:8080, PostgreSQL at `localhost:5432` (user `postgres`, db `cvoptimizer`). Migrations, question seeding and knowledge-base indexing run on first start.

> The frontend bundle is built with `REACT_APP_API_BASE_URL=http://localhost:8080`. For a server, rebuild it with `--build-arg REACT_APP_API_BASE_URL=https://api.yourdomain.com`.

### Without Docker

**Requires:** Java 21, Node.js 18+, PostgreSQL 15 with pgvector, and optionally Tesseract for screenshots.

```sql
CREATE DATABASE cvoptimizer;
\c cvoptimizer
CREATE EXTENSION IF NOT EXISTS vector;
```

```bash
# Backend: http://localhost:8080
cp backend/.env.example backend/.env     # fill in the values; Spring reads them from the environment
cd backend && ./mvnw spring-boot:run     # Windows: .\mvnw.cmd spring-boot:run

# Frontend: http://localhost:3000
cd frontend && cp .env.example .env && npm install && npm start
```

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local `cvoptimizer` db | Database connection |
| `OPENAI_API_KEY` | *(blank)* | Enables AI grading, RAG, reranking, feedback and voice |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Frontend origins allowed to call the API |
| `DAILY_INTERVIEW_LIMIT`, `DAILY_TRANSCRIPTION_LIMIT` | `50`, `200` | Daily cost caps (`0` = no cap) |
| `OCR_TESSDATA_PATH` | auto-detected | Tesseract language data |

See `backend/.env.example` for the full list.

---

## API

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/interview/start` | Start an interview, optionally on one topic |
| `POST` | `/api/interview/job-specific` | Start an interview tailored to a job (URL / text / OCR) |
| `POST` | `/api/interview/{sessionId}/answer` | Submit an answer; get feedback and the next question |
| `GET` | `/api/interview/{sessionId}/summary` | Score, diagnosis, strengths, weaknesses, study plan |
| `POST` | `/api/interview/transcribe` | Turn a recorded answer into text |
| `GET` | `/api/interview/history?userId=` | A user's past interviews |
| `GET` | `/api/interview/{sessionId}/details` | Per-question breakdown |
| `GET` | `/api/interview/users/{userId}/skill-graph` | A user's per-skill scores |
| `GET` | `/api/interview/topics` | Available topics |
| `POST` | `/api/image-upload` | Extract text from a job-posting screenshot |

Interactive docs at `/swagger-ui.html` when running locally. A Postman collection is in `POSTMAN/`.

---

## Project structure

```
backend/src/main/java/com/cvoptimizer/cv_backend/
├── interview/
│   ├── agent/        # Adaptive interview agent
│   ├── ai/           # Answer grading (OpenAI) + prompts
│   ├── feedback/     # End-of-interview diagnosis and study plan
│   ├── rag/          # Embeddings, hybrid search, RRF, reranking, knowledge indexing
│   ├── voice/        # Transcription
│   ├── service/      # Engine, question bank and selection, skill graph, job planner
│   ├── controller/   # REST endpoints
│   └── persistence/  # JPA entities and repositories
├── scraper/          # Job-posting scrapers and router
├── service/          # OCR, job skill extraction
├── admin/            # Usage stats
└── config/           # CORS, rate limit, daily caps

backend/src/main/resources/
├── knowledge/        # 195 concept notes (RAG knowledge base)
├── questions/        # Imported question bank
└── db/migration/     # Flyway migrations

frontend/src/
├── pages/            # Home, Interview, Summary, History, Session details
├── components/       # Voice record button
├── api/              # Axios API layer
└── utils/            # Guest ID, speech detection
```

---

## Tests

```bash
cd backend && ./mvnw test        # 156 tests; integration tests need Docker (Testcontainers)
```

The tests cover the adaptive agent, keyword and AI grading (mocked HTTP), RAG retrieval and fusion, skill extraction and question selection on real job postings, voice transcription guards, rate limiting and daily caps, and the full interview flow against a real pgvector database.
