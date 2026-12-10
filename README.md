# Chubb APAC Policy & Claims Management Platform

A full-stack policy and claims workflow application. Users can search APAC policies, register eligible claims, and move claims through document verification, assessment, approval and settlement. Every workflow action is role-checked, versioned and recorded in an audit history.

## Contents

1. [Business problem](#1-business-problem)
2. [Features](#2-features)
3. [Roles and workflow](#3-roles-and-workflow)
4. [Technology stack](#4-technology-stack)
5. [Architecture](#5-architecture)
6. [Database design](#6-database-design)
7. [REST API overview](#7-rest-api-overview)
8. [Kafka event architecture](#8-kafka-event-architecture)
9. [Prerequisites](#9-prerequisites)
10. [Run locally](#10-run-locally)
11. [Docker Compose](#11-docker-compose)
12. [Frontend pages](#12-frontend-pages)
13. [Testing](#13-testing)
14. [Known limitations](#14-known-limitations)

More documentation:
- [Claims workflow and business rules](docs/claims-workflow.md)
- [OpenAPI contract](openapi/openapi.yaml)

---

## 1. Business problem

Policy and claims operations need a reliable way to find policies, validate whether a loss is eligible for a claim, and coordinate decisions across multiple teams. This application provides policy search and summaries alongside a controlled, auditable claims process.

## 2. Features

| Area | What's implemented |
|---|---|
| Policies | Paginated search, filtering, sorting, policy details, bulk flagging for review and portfolio summary |
| Claim registration | Policy eligibility checks, duplicate-open-claim prevention, idempotent submission and mandatory document metadata |
| Claims workflow | Sequential document verification, assessment, approval and settlement, with role and business-rule checks |
| Rework and decisions | Return for rework, resubmission, rejection, manager appeal/reopen and initiator withdrawal |
| Audit | Append-only claim status history with actor, roles, action, reason and comment |
| Events | Transactional outbox, Kafka publishing, work-item notification consumer, event deduplication and dead-letter topic |
| API | OpenAPI/Swagger documentation, validation and RFC 7807-style problem responses |
| Frontend | Angular policy dashboard, claim work queue, registration flow and claim detail/action history |

Uploaded file storage is not implemented: claims currently store document type, filename and a storage reference.

## 3. Roles and workflow

| Role | Main responsibilities |
|---|---|
| `CLAIM_INITIATOR` | Check eligibility, register, resubmit after registration rework and withdraw |
| `DOCUMENT_VERIFIER` | Verify mandatory documents |
| `CLAIMS_ASSESSOR` | Confirm coverage and assess the amount |
| `CLAIMS_APPROVER` | Approve claims within their authority |
| `CLAIMS_MANAGER` | Approve above the configured authority limit and reopen rejected claims on appeal |
| `FINANCE_OFFICER` | Record settlement and payment reference |

The browser's **Acting as** selector is a local development persona switch, not production authentication. The backend receives `X-User-Id` and `X-User-Roles` headers; replace this mechanism with trusted identity tokens before deployment.

```mermaid
stateDiagram-v2
    [*] --> PENDING_DOCUMENT_VERIFICATION: Register
    PENDING_DOCUMENT_VERIFICATION --> PENDING_ASSESSMENT: Verify documents
    PENDING_ASSESSMENT --> PENDING_APPROVAL: Assess
    PENDING_APPROVAL --> PENDING_SETTLEMENT: Approve
    PENDING_SETTLEMENT --> SETTLED: Settle
    PENDING_DOCUMENT_VERIFICATION --> REWORK_REQUIRED: Return for rework
    PENDING_ASSESSMENT --> REWORK_REQUIRED: Return for rework
    PENDING_APPROVAL --> REWORK_REQUIRED: Return for rework
    PENDING_SETTLEMENT --> REWORK_REQUIRED: Return for rework
    REWORK_REQUIRED --> PENDING_DOCUMENT_VERIFICATION: Resubmit or complete earlier stage
    REWORK_REQUIRED --> PENDING_ASSESSMENT: Complete rework
    REWORK_REQUIRED --> PENDING_APPROVAL: Complete rework
    REWORK_REQUIRED --> PENDING_SETTLEMENT: Complete rework
    PENDING_DOCUMENT_VERIFICATION --> REJECTED: Reject
    PENDING_ASSESSMENT --> REJECTED: Reject
    PENDING_APPROVAL --> REJECTED: Reject
    REJECTED --> REWORK_REQUIRED: Manager reopens appeal
    PENDING_DOCUMENT_VERIFICATION --> WITHDRAWN: Withdraw
    PENDING_ASSESSMENT --> WITHDRAWN: Withdraw
    PENDING_APPROVAL --> WITHDRAWN: Withdraw
    REWORK_REQUIRED --> WITHDRAWN: Withdraw
    SETTLED --> [*]
    REJECTED --> [*]
    WITHDRAWN --> [*]
```

Actions are limited by the caller's role and the claim's current stage. Requests include an `expectedVersion` to reject stale updates. The full transition rules, mandatory documents, authority limits, four-eyes controls and rework rules are in [docs/claims-workflow.md](docs/claims-workflow.md).

## 4. Technology stack

| Layer | Technology |
|---|---|
| Backend | Java 17, Spring Boot 3.3, Spring MVC, Spring Data JPA, Bean Validation |
| Database | PostgreSQL 16, Flyway migrations; H2 for tests |
| Messaging | Apache Kafka 3.8, Spring Kafka, transactional outbox |
| Frontend | Angular 18, TypeScript, RxJS |
| API docs | OpenAPI 3 and springdoc Swagger UI |
| Build | Maven and npm |
| Local services | Docker Compose |

## 5. Architecture

The application is a modular monolith: one Spring Boot API hosts the policy and claims modules. PostgreSQL is the source of truth. Kafka is an asynchronous event integration and is not used to advance a claim between stages.

```mermaid
flowchart LR
    User[Claims and policy users]
    UI[Angular SPA<br/>Policies and Claims]
    API[Spring Boot REST API]
    Auth[Local actor resolver<br/>X-User headers]
    Policy[Policy module]
    Claim[Claims module<br/>eligibility and workflow]
    DB[(PostgreSQL<br/>Flyway-managed)]
    Cache[(Caffeine cache)]
    Relay[Scheduled outbox relay]
    Kafka[(Apache Kafka)]
    Lifecycle[[chubb.claims.lifecycle.v1]]
    Work[[chubb.claims.work-items.v1]]
    Consumer[Work-item notification consumer]
    Processed[(processed_events)]
    DLT[[chubb.claims.work-items.v1.DLT]]
    Downstream[Potential downstream<br/>notification, payment, analytics]

    User --> UI
    UI <-->|HTTP JSON| API
    API --> Auth
    API --> Policy
    API --> Claim
    Policy <--> DB
    Policy <--> Cache
    Claim <--> DB
    Relay -->|poll pending rows| DB
    Claim -->|claim change and outbox row<br/>in one transaction| DB
    Relay -->|Kafka enabled| Kafka
    Kafka --> Lifecycle
    Kafka --> Work
    Work --> Consumer
    Consumer <--> Processed
    Consumer -. retries exhausted .-> DLT
    Lifecycle -. integration topic .-> Downstream
    Work -. integration topic .-> Downstream
```

### Claim registration and action flow

```mermaid
sequenceDiagram
    actor User
    participant UI as Angular UI
    participant API as Claims API
    participant Service as ClaimService and workflow rules
    participant DB as PostgreSQL
    participant Writer as ClaimEventWriter

    User->>UI: Check eligibility
    UI->>API: POST /api/v1/claims/eligibility
    API->>Service: Evaluate policy, loss and duplicate rules
    Service->>DB: Read policy and open claims
    DB-->>Service: Eligibility inputs
    Service-->>UI: Eligibility result (no claim created)
    User->>UI: Submit registration
    UI->>API: POST /api/v1/claims with Idempotency-Key
    API->>Service: Validate role, eligibility and request
    Service->>DB: Save claim, documents and history
    Service->>Writer: Append lifecycle and work-item events
    Writer->>DB: Save outbox events in same transaction
    DB-->>API: Commit and return claim
    API-->>UI: Updated claim JSON
```

Each later workflow action follows the same transactional principle: check role, stage, business rules and `expectedVersion`; update the claim and append history/outbox rows atomically. The outbox relay publishes asynchronously.

## 6. Database design

Flyway owns schema migrations `V1`–`V4`; Hibernate validates the schema at startup.

```mermaid
erDiagram
    POLICIES ||--o{ CLAIMS : covers
    CLAIMS ||--o{ CLAIM_DOCUMENTS : includes
    CLAIMS ||--o{ CLAIM_STATUS_HISTORY : records
    POLICIES {
        uuid id PK
        string policy_number
        string status
        string currency
    }
    CLAIMS {
        uuid id PK
        uuid policy_id FK
        string claim_number
        string status
        string current_stage
        bigint version
    }
    CLAIM_DOCUMENTS {
        uuid id PK
        uuid claim_id FK
        string document_type
        boolean verified
    }
    CLAIM_STATUS_HISTORY {
        uuid id PK
        uuid claim_id FK
        int sequence_no
        string action
        string actor_id
    }
    CLAIM_OUTBOX_EVENTS {
        uuid id PK
        uuid aggregate_id
        string topic
        timestamp published_at
    }
    PROCESSED_EVENTS {
        uuid event_id PK
        string consumer PK
        timestamp processed_at
    }
```

Core tables:

| Table | Purpose |
|---|---|
| `policies` | Policyholder, line of business, dates, status, premium and review flag |
| `claims` | Claim details, current stage/status, amounts, rework state, idempotency key and optimistic-lock version |
| `claim_documents` | Document type, filename, storage reference and verification metadata |
| `claim_status_history` | Append-only workflow audit |
| `claim_outbox_events` | Events awaiting or completing Kafka publication |
| `processed_events` | Consumer-side event deduplication |

The database prevents duplicate open claims for a policy and loss date with a partial unique index. See [docs/claims-workflow.md](docs/claims-workflow.md) for relationships, indexes and transition details.

## 7. REST API overview

All API routes are under `/api/v1`. Claims requests require `X-User-Id` and `X-User-Roles` headers for local role simulation.

| Area | Endpoints |
|---|---|
| Policies | `GET /policies`, `GET /policies/{id}`, `PATCH /policies/flag`, `GET /policies/summary` |
| Claims: discovery | `GET /claims`, `GET /claims/{id}`, `GET /claims/{id}/history`, `GET /claims/summary`, `GET /claims/workflow` |
| Claims: registration | `POST /claims/eligibility`, `POST /claims`, `POST /claims/{id}/resubmission` |
| Claims: stages | `POST /claims/{id}/document-verification`, `/assessment`, `/approval`, `/settlement` |
| Claims: other actions | `POST /claims/{id}/rework`, `/rejection`, `/withdrawal`, `/reopen` |

Swagger UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html). The API contract is [openapi/openapi.yaml](openapi/openapi.yaml).

## 8. Kafka event architecture

- **Topics:** `chubb.claims.lifecycle.v1` and `chubb.claims.work-items.v1`; the work-item dead-letter topic is `chubb.claims.work-items.v1.DLT`.
- **Events:** lifecycle transitions and work-item hand-offs with stage, assigned roles, rework details and SLA due time.
- **Producer:** claim changes and outbox rows commit together. The relay polls approximately every two seconds and waits for Kafka acknowledgement before marking a row published.
- **Delivery:** at least once. Consumers should deduplicate using the event ID; the included work-item consumer uses `processed_events`.
- **Retries:** failed outbox publishes are retried up to the configured relay maximum. The work-item consumer retries three times before sending the record to the DLT.
- **Ordering:** the claim UUID is the Kafka message key, keeping events for a claim on the same partition.
- **Disabled by default:** with `CLAIMS_KAFKA_ENABLED=false`, the relay logs outbox events instead of sending them to Kafka.

Kafka distributes facts about completed actions; it does not coordinate or execute the synchronous claim workflow. The included consumer is a reference notification consumer, not an email or SMS integration.

## 9. Prerequisites

- JDK 17+
- Maven 3.9+
- Node.js 20+ and npm
- Docker Desktop for PostgreSQL and optional Kafka

## 10. Run locally

From the project root, start PostgreSQL:

```powershell
docker compose up -d postgres
```

Start the backend in one PowerShell window:

```powershell
cd backend
mvn spring-boot:run
```

The default configuration expects PostgreSQL at `localhost:5432` with the local credentials in `docker-compose.yml`. Flyway creates the schema and seeds policy data.

To publish to Kafka, start the broker as described in [Docker Compose](#11-docker-compose), then run the backend with:

```powershell
cd backend
$env:CLAIMS_KAFKA_ENABLED = "true"
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:9092"
mvn spring-boot:run
```

Start the frontend in another PowerShell window:

```powershell
cd frontend
npm install
npm start
```

## 11. Docker Compose

The default Compose profile starts PostgreSQL and the backend. Kafka is optional and available through the `kafka` profile:

```powershell
docker compose up -d postgres
docker compose --profile kafka up -d
```

The Compose backend service does not enable Kafka publishing by default. To use Kafka, run the backend locally with `CLAIMS_KAFKA_ENABLED=true` and `KAFKA_BOOTSTRAP_SERVERS=localhost:9092`, as above.

| Service | Address |
|---|---|
| Frontend (started with `npm start`) | http://localhost:4200 |
| Backend API (run locally) | http://localhost:8080 |
| Backend API (Compose) | http://localhost:8081 |
| Swagger UI (run locally) | http://localhost:8080/swagger-ui.html |
| Actuator health (run locally) | http://localhost:8080/actuator/health |
| PostgreSQL | `localhost:5432` |
| Kafka (optional) | `localhost:9092` |

## 12. Frontend pages

| Page | URL |
|---|---|
| Claims work queue | http://localhost:4200/claims |
| Register a claim | http://localhost:4200/claims/new |
| Claim detail and workflow actions | `http://localhost:4200/claims/{id}` |
| Policy dashboard | http://localhost:4200/policies |

The root page redirects to the claims queue. On a claim detail page, available actions depend on its stage and the selected local persona.

## 13. Testing

```powershell
cd backend
mvn test

cd ..\frontend
npm run build
```

Backend tests cover workflow rules, eligibility, service behavior and API flows using H2. The frontend production build performs Angular and TypeScript compilation checks.

## 14. Known limitations

- `X-User-*` headers and the frontend persona selector are for local development; they are not authentication.
- Document binary uploads and storage are not implemented; only document metadata and a storage reference are recorded.
- The notification consumer logs work items; it does not deliver email, SMS or external task notifications.
- The Compose stack is for local development and is not a production deployment configuration.
- Approval authority is configured as one nominal amount and is not currency-converted.
- Outbox retention and cleanup are not configured.
