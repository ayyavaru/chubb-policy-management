# Chubb APAC Policy & Claims Management Platform

**Stack:** Java 17 · Spring Boot 3.3 · PostgreSQL 16 · Flyway · Kafka (transactional outbox) · OpenAPI 3 · Angular 18

The platform has two modules:

- **Policies.** Search, filter, sort and bulk-flag 200 seeded APAC policies, plus portfolio summary statistics.
- **Claims.** Register a claim against a validated policy, then move it through a sequential, role-controlled workflow:

```
REGISTRATION ─▶ DOCUMENT_VERIFICATION ─▶ ASSESSMENT ─▶ APPROVAL ─▶ SETTLEMENT ─▶ SETTLED
      ▲                  │                    │            │            │
      └──── return for rework (to any earlier stage, reason + comment, max 3 cycles) ────┘
                         reject (terminal) · manager reopen on appeal · initiator withdraw
```

The full specification is in **[docs/claims-workflow.md](docs/claims-workflow.md)**. It covers:
- validation rules
- the stage table
- the rework, reject and resubmit paths
- the RACI
- the database design
- the state diagram
- the Kafka topics

## Prerequisites

- JDK 17+ and Maven 3.9+
- Docker Desktop (PostgreSQL; Kafka is optional)
- Node.js 20+ and npm

## Run locally

```bash
# 1. Database (plus Kafka if you want real event publishing)
docker compose up -d postgres
docker compose --profile kafka up -d          # optional

# 2. Backend — Flyway creates the schema, 200 seeded policies and the claims tables (V4)
cd backend
mvn spring-boot:run                           # events are logged, not published
CLAIMS_KAFKA_ENABLED=true mvn spring-boot:run # publish to Kafka

# 3. Frontend
cd frontend
npm install
npm start                                     # http://localhost:4200
```

| URL | |
|---|---|
| http://localhost:4200 | Claims workbench and policy dashboard |
| http://localhost:8080/swagger-ui.html | Live API docs |
| http://localhost:8080/actuator/health | Health check |

**Switching roles in the UI.** Use the **Acting as** selector to play each role: initiator, document verifier, assessor, approver, manager or finance. The work queue and the action buttons change with the role.

## Claims API walkthrough

Claims calls carry the caller's identity in two headers. This is local only; in production the identity comes from the JWT.

```bash
H='-H Content-Type:application/json'
ID() { echo "-H X-User-Id:$1 -H X-User-Roles:$2"; }

# Validate the policy (no side effects)
curl -s $H -X POST localhost:8080/api/v1/claims/eligibility \
  -d '{"policyNumber":"POL-2026-000003","lossDate":"2026-12-01"}'

# Register (CLAIM_INITIATOR) — the Idempotency-Key makes retries safe
curl -s $H $(ID ivy.initiator CLAIM_INITIATOR) -H 'Idempotency-Key: 7f1c' -X POST localhost:8080/api/v1/claims -d '{
  "policyNumber":"POL-2026-000003",
  "details":{"claimantName":"Meridian Manufacturing","lossDate":"2026-12-01","lossCause":"WATER_DAMAGE",
             "lossDescription":"Burst sprinkler main flooded the warehouse","claimedAmount":185000,"currency":"THB"},
  "documents":[{"documentType":"CLAIM_FORM","fileName":"form.pdf","storageReference":"s3://bucket/form.pdf"}]}'

# Each stage — send the version you last saw
curl -s $H $(ID dev.verifier DOCUMENT_VERIFIER)  -X POST localhost:8080/api/v1/claims/$CLAIM/document-verification -d '{"expectedVersion":0}'
curl -s $H $(ID asha.assessor CLAIMS_ASSESSOR)   -X POST localhost:8080/api/v1/claims/$CLAIM/assessment -d '{"expectedVersion":1,"assessedAmount":172500,"coverageConfirmed":true}'
curl -s $H $(ID arun.approver CLAIMS_APPROVER)   -X POST localhost:8080/api/v1/claims/$CLAIM/approval   -d '{"expectedVersion":2,"approvedAmount":172500}'
curl -s $H $(ID fin.officer FINANCE_OFFICER)     -X POST localhost:8080/api/v1/claims/$CLAIM/settlement -d '{"expectedVersion":3,"settledAmount":172500,"paymentReference":"PAY-0001"}'

# Rework / reject / resubmit
curl -s $H $(ID arun.approver CLAIMS_APPROVER) -X POST localhost:8080/api/v1/claims/$CLAIM/rework \
  -d '{"expectedVersion":2,"targetStage":"ASSESSMENT","reason":"AMOUNT_DISCREPANCY","comment":"Apply the deductible"}'
curl -s $H $(ID asha.assessor CLAIMS_ASSESSOR) -X POST localhost:8080/api/v1/claims/$CLAIM/rejection \
  -d '{"expectedVersion":1,"reason":"POLICY_EXCLUSION_APPLIES","comment":"Exclusion 4.2"}'
curl -s $H $(ID ivy.initiator CLAIM_INITIATOR) -X POST localhost:8080/api/v1/claims/$CLAIM/resubmission \
  -d '{"expectedVersion":2,"comment":"Bank details added","documents":[{"documentType":"BANK_DETAILS","fileName":"bank.pdf","storageReference":"s3://bucket/bank.pdf"}]}'

# Queue, detail (includes availableActions for the caller), audit trail
curl -s $(ID asha.assessor CLAIMS_ASSESSOR) 'localhost:8080/api/v1/claims?myQueue=true'
curl -s $(ID asha.assessor CLAIMS_ASSESSOR) localhost:8080/api/v1/claims/$CLAIM
curl -s localhost:8080/api/v1/claims/$CLAIM/history
```

The full contract is in [openapi/openapi.yaml](openapi/openapi.yaml).

**Errors.** Every error is RFC 7807 JSON with a stable `code`:

| HTTP | Meaning |
|------|---------|
| 400 | Validation |
| 401 | Identity missing |
| 403 | Wrong role, over the authority limit, or four-eyes violation |
| 404 | Not found |
| 409 | Illegal transition, or `STALE_VERSION` |
| 422 | Policy not eligible, or a stage business rule failed |

## Project structure

```
backend/src/main/java/com/chubb/policy
├── api, application, domain, infrastructure   policy module (existing)
└── claims
    ├── workflow      pure Java: stages, statuses, roles, ClaimStateMachine, four-eyes, document rules
    ├── eligibility   pure Java: policy-number and claim eligibility rules
    ├── domain        JPA entities: Claim, ClaimDocument, ClaimStatusHistory, OutboxEvent
    ├── application   ClaimService (commands), ClaimQueryService (reads), properties, exceptions
    ├── events        outbox writer, relay, Kafka publisher, topics, reference consumer
    ├── infrastructure repositories, claim-number sequence, processed-event store
    └── api           ClaimController, DTOs, caller-identity resolver
backend/src/main/resources/db/migration   V1–V3 policies, V4 claims workflow
frontend/src/app
├── core              API config, persona (role) switcher, identity interceptor, problem mapping
├── features/policies policy dashboard
└── features/claims   work queue, two-step registration, claim detail with stepper / actions / history
docs/                 claims-workflow.md (design), PROMPT.md (reusable build prompt)
```

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local Docker values | PostgreSQL |
| `CLAIMS_MAX_REWORK_CYCLES` | 3 | How many times a claim may be returned before it must be decided |
| `CLAIMS_APPROVAL_AUTHORITY_LIMIT` | 500000 | Approvals above this need `CLAIMS_MANAGER` |
| `CLAIMS_KAFKA_ENABLED` | false | Publish outbox events to Kafka (otherwise they are logged) |
| `KAFKA_BOOTSTRAP_SERVERS` | localhost:9092 | Broker |
| `CORS_ALLOWED_ORIGINS` | http://localhost:4200 | Front-end origin |

Further settings live under the `claims.*` block in `application.yml`:
- stage SLAs
- the late-notification threshold
- the post-expiry reporting window
- the reopen window
- the topic names

## Tests

```bash
cd backend && mvn test       # state machine, eligibility rules, service flows on H2, MockMvc
cd frontend && npm run build  # strict template type-checking
```

## Production notes

- **Identity.** Replace `ActorArgumentResolver` with a Spring Security OAuth2 resource server that maps JWT groups to `ClaimRole`, and have the gateway strip any `X-User-*` headers clients send.
- **Documents.** Uploads should go to object storage through pre-signed URLs. The API stores metadata and the storage reference only.
- **Currencies.** The approval authority limit is a single nominal amount for every currency. Convert to a base currency if limits must be currency-aware.
- **Monitoring the outbox.** Watch `claim_outbox_events` rows where `published_at IS NULL AND attempts >= 10`. Those events need operator attention.
