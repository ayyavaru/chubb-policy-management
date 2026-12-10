# Claims workflow — design

This document is the specification for the claims module. The code follows it one to one:
the transition table below is implemented in `ClaimStateMachine`, and the tests in
`ClaimStateMachineTest` / `ClaimWorkflowIntegrationTest` exercise each row.

---

## 1. Claim creation and policy-number validation

Registration has two calls:

1. `POST /api/v1/claims/eligibility` is a side-effect-free check that the UI runs before it shows the form.
2. `POST /api/v1/claims` re-runs the same checks inside the creating transaction, so a claim can never be created against an ineligible policy.

| # | Rule | Code | Severity |
|---|------|------|----------|
| 1 | Policy number matches `POL-YYYY-NNNNNN` (trimmed, upper-cased) | `INVALID_POLICY_NUMBER_FORMAT` | ERROR |
| 2 | Policy exists | `POLICY_NOT_FOUND` | ERROR |
| 3 | Policy status `ACTIVE` | — | — |
|   | `PENDING` (not yet in force) | `POLICY_NOT_IN_FORCE` | ERROR |
|   | `CANCELLED` | `POLICY_CANCELLED` | ERROR |
|   | `EXPIRED` and today > expiry + 90 days | `POLICY_EXPIRED_REPORTING_WINDOW_CLOSED` | ERROR |
|   | `EXPIRED`, loss inside cover, within the reporting window | `POLICY_EXPIRED_LOSS_IN_PERIOD` | WARNING |
| 4 | Loss date not in the future | `LOSS_DATE_IN_FUTURE` | ERROR |
| 5 | Loss date within effective–expiry | `LOSS_OUTSIDE_COVERAGE_PERIOD` | ERROR |
| 6 | Claim currency = policy currency | `CURRENCY_MISMATCH` | ERROR |
| 7 | Claimed amount > 0 | `INVALID_CLAIMED_AMOUNT` | ERROR |
| 8 | No open claim for the same policy and loss date | `DUPLICATE_OPEN_CLAIM` | ERROR |
| 9 | Reported more than 30 days after the loss | `LATE_NOTIFICATION` | WARNING |
| 10 | Policy flagged for underwriting review | `POLICY_UNDER_REVIEW` | WARNING |

**What the codes mean in practice:**
- An ERROR stops creation with HTTP 422 and the full list of violations.
- A WARNING is stored on the claim (`eligibility_warnings`) and shown to the assessor.

**Duplicate claims and safe retries:**
- **Concurrent duplicates.** Rule 8 is enforced in the service. It is also enforced by the partial unique index `uq_claim_open_per_policy_loss_date`. If two registrations race, the loser gets 422, not a second claim.
- **Idempotency.** The client sends `Idempotency-Key`. A retried POST returns the original claim instead of creating a new one.
- **Claim number.** Each claim gets `CLM-<year>-<6-digit DB sequence>`.

## 2. Sequential stages and API calls

```
REGISTRATION ─▶ DOCUMENT_VERIFICATION ─▶ ASSESSMENT ─▶ APPROVAL ─▶ SETTLEMENT ─▶ SETTLED
```

| Stage | Owner role(s) | Endpoint | Stage rules before the claim moves on |
|-------|---------------|----------|----------------------------------------|
| Registration | `CLAIM_INITIATOR` | `POST /claims` · `POST /claims/{id}/resubmission` | Eligibility (section 1) |
| Document verification | `DOCUMENT_VERIFIER` | `POST /claims/{id}/document-verification` | All mandatory documents for the line of business are present. All documents are then marked verified. |
| Assessment | `CLAIMS_ASSESSOR` | `POST /claims/{id}/assessment` | `coverageConfirmed=true`; 0 ≤ assessed ≤ claimed. A new assessment clears any earlier approval. |
| Approval | `CLAIMS_APPROVER`, `CLAIMS_MANAGER` | `POST /claims/{id}/approval` | approved ≤ assessed. Above the authority limit (default 500,000) only `CLAIMS_MANAGER` may approve. |
| Settlement | `FINANCE_OFFICER` | `POST /claims/{id}/settlement` | settled = approved; payment reference required |

**Mandatory documents.** `CLAIM_FORM` and `BANK_DETAILS` are always required, plus:

| Line of business | Extra mandatory documents |
|------------------|---------------------------|
| PROPERTY | `PHOTOGRAPHS`, `REPAIR_ESTIMATE` |
| CASUALTY | `INCIDENT_REPORT` |
| ABH | `MEDICAL_REPORT`, `MEDICAL_INVOICE` |
| MARINE | `BILL_OF_LADING`, `SURVEY_REPORT`, `COMMERCIAL_INVOICE` |

**What every action request does:**
- Each action request carries `expectedVersion`. A stale version returns **409 `STALE_VERSION`**, so two users can never both act on the same state.
- Each response returns the updated claim, including `availableActions` for the caller. The UI shows only those buttons.

**Four-eyes controls (`SegregationOfDuties`):**
- Whoever registered or resubmitted a claim cannot verify its documents.
- The assessor cannot approve the same claim.
- The approver cannot settle the same claim.

## 3. Rejection, rework and resubmission

These paths are deliberately different:

| Path | Who | Effect | Terminal? |
|------|-----|--------|-----------|
| **Return for rework** `POST /{id}/rework` | Owner of the current stage (verification, assessment, approval or settlement) | Status becomes `REWORK_REQUIRED` and the claim moves to an **earlier** stage chosen by the caller. A reason code (`ReworkReason`) and a comment are required. `rework_count` is incremented. | No |
| **Complete rework** (same stage endpoint) | Owner of the stage the claim was returned to | The claim continues forward from that stage | — |
| **Resubmit** `POST /{id}/resubmission` | `CLAIM_INITIATOR` | Only from `REWORK_REQUIRED` at REGISTRATION. The initiator may correct details (not policy, loss date or currency) and add documents. Assessed and approved amounts are cleared. The claim goes to `PENDING_DOCUMENT_VERIFICATION`. | No |
| **Reject** `POST /{id}/rejection` | Owner of verification, assessment or approval | Status becomes `REJECTED`. A reason code (`RejectionReason`) and a rationale are required. | Yes |
| **Reopen (appeal)** `POST /{id}/reopen` | `CLAIMS_MANAGER` | Allowed within 30 days of rejection. The claim moves to `REWORK_REQUIRED` at REGISTRATION. | No |
| **Withdraw** `POST /{id}/withdrawal` | `CLAIM_INITIATOR` | Any open claim before settlement. Status becomes `WITHDRAWN`. | Yes |

**Re-entry rule.** After rework at stage T, every stage after T runs again in order. Example: the approver returns a claim to REGISTRATION for missing evidence. That claim is verified and assessed again before it comes back to approval. New evidence is never approved unseen.

**Rework limit.** A claim can be returned at most `claims.workflow.max-rework-cycles` times (default 3). After that, the stage owner must complete or reject it (`REWORK_LIMIT_REACHED`). This stops claims cycling forever.

**Settlement.** Finance cannot reject. They return the claim instead, for example to REGISTRATION with `INVALID_PAYEE_DETAILS`.

## 4. Roles and responsibilities (RACI)

| Activity | Initiator | Doc verifier | Assessor | Approver | Manager | Finance |
|----------|:-:|:-:|:-:|:-:|:-:|:-:|
| Validate policy, register claim | **R/A** | | | | | |
| Correct and resubmit after rework | **R/A** | | | | | |
| Withdraw | **R/A** | | | | I | |
| Verify mandatory documents | I | **R/A** | | | | |
| Confirm coverage, set assessed amount | | | **R/A** | I | | |
| Approve ≤ authority limit | | | C | **R/A** | | I |
| Approve > authority limit | | | C | C | **R/A** | I |
| Reopen a rejected claim (appeal) | I | | | | **R/A** | |
| Release payment, record reference | | | | I | | **R/A** |
| Return for rework | | R | R | R | R | R |
| Reject | | R | R | R | R | |

The caller is identified by the `X-User-Id` and `X-User-Roles` headers (`ActorArgumentResolver`). This is a local stand-in. In production, replace it with Spring Security OAuth2 resource-server JWT claims, and have the gateway strip any client-supplied `X-User-*` headers.

## 5. Database design and status transitions

```
policies 1 ──< claims 1 ──< claim_documents
                     1 ──< claim_status_history      (append-only audit)
                     1 ──< claim_outbox_events       (transactional outbox)
processed_events                                     (consumer de-duplication)
claim_number_seq                                     (CLM-YYYY-NNNNNN)
```

**`claims`** holds:
- Current `status` and `current_stage`.
- `rework_requested_from` and `rework_count`.
- Amounts: claimed, assessed, approved and settled, with CHECKs (for example approved ≤ assessed).
- `last_reason_code` and `last_comment`.
- `idempotency_key` (unique).
- `version` for optimistic locking.
- `closed_at`.

**Indexes on `claims`:**
- `(current_stage, status)` serves the work queues.
- The partial unique index prevents duplicate open claims.

**`claim_status_history`** has one row per action:
- What changed: action, from/to status, from/to stage.
- Who acted: `actor_id` and `actor_roles`.
- Why and how much: reason code, comment, amount.
- Ordering: the timestamp and `sequence_no`, unique per claim.

### Status transition diagram

```mermaid
stateDiagram-v2
    [*] --> PENDING_DOCUMENT_VERIFICATION: SUBMIT (initiator)
    PENDING_DOCUMENT_VERIFICATION --> PENDING_ASSESSMENT: verify docs
    PENDING_ASSESSMENT --> PENDING_APPROVAL: assess
    PENDING_APPROVAL --> PENDING_SETTLEMENT: approve
    PENDING_SETTLEMENT --> SETTLED: settle

    PENDING_DOCUMENT_VERIFICATION --> REWORK_REQUIRED: return (to REGISTRATION)
    PENDING_ASSESSMENT --> REWORK_REQUIRED: return (to REG / DV)
    PENDING_APPROVAL --> REWORK_REQUIRED: return (to REG / DV / AS)
    PENDING_SETTLEMENT --> REWORK_REQUIRED: return (to any earlier)

    REWORK_REQUIRED --> PENDING_DOCUMENT_VERIFICATION: RESUBMIT (at REGISTRATION)
    REWORK_REQUIRED --> PENDING_ASSESSMENT: complete rework at DV
    REWORK_REQUIRED --> PENDING_APPROVAL: complete rework at AS
    REWORK_REQUIRED --> PENDING_SETTLEMENT: complete rework at AP

    PENDING_DOCUMENT_VERIFICATION --> REJECTED: reject
    PENDING_ASSESSMENT --> REJECTED: reject
    PENDING_APPROVAL --> REJECTED: reject
    REWORK_REQUIRED --> REJECTED: reject (rework at DV / AS / AP)
    REJECTED --> REWORK_REQUIRED: REOPEN (manager, appeal)

    PENDING_DOCUMENT_VERIFICATION --> WITHDRAWN: withdraw
    PENDING_ASSESSMENT --> WITHDRAWN: withdraw
    PENDING_APPROVAL --> WITHDRAWN: withdraw
    REWORK_REQUIRED --> WITHDRAWN: withdraw

    SETTLED --> [*]
    WITHDRAWN --> [*]
```

## 6. Kafka events and communication between stages

**Source of truth.** Every stage change is a synchronous API call against PostgreSQL. Stages do not talk to each other through Kafka, and nothing waits on a consumer. This keeps decisions strongly consistent and auditable.

**What Kafka is for.** Kafka carries the facts out to everyone else: notifications, payments, analytics, the policy service, and the work-queue service.

**Transactional outbox.**
1. `ClaimEventWriter` inserts the event rows in the same transaction as the claim update.
2. `OutboxRelay` polls oldest-first, using `FOR UPDATE SKIP LOCKED` so several instances can run safely.
3. It publishes with `acks=all` on an idempotent producer.
4. It marks each row published.

A broker outage therefore delays events, but it never fails a user action or loses an event.

| Topic | Key | Events | Typical consumers |
|-------|-----|--------|-------------------|
| `chubb.claims.lifecycle.v1` | claimId | `CLAIM_SUBMITTED`, `CLAIM_DOCUMENTS_VERIFIED`, `CLAIM_ASSESSED`, `CLAIM_APPROVED`, `CLAIM_SETTLED`, `CLAIM_RETURNED_FOR_REWORK`, `CLAIM_REWORK_COMPLETED`, `CLAIM_RESUBMITTED`, `CLAIM_REJECTED`, `CLAIM_WITHDRAWN`, `CLAIM_REOPENED` | Customer notifications, payments (on `CLAIM_APPROVED`), data lake / analytics |
| `chubb.claims.work-items.v1` | claimId | `CLAIM_WORK_ITEM_CREATED` (stage, assigned roles, rework flag and origin, reason, SLA `dueBy`) | Work-queue / team notification service |
| `chubb.claims.work-items.v1.DLT` | claimId | Records that failed after 3 retries | Operations |

**Message format and delivery guarantees:**
- **Ordering.** The key is `claimId`, so all events for one claim land on one partition in order.
- **Headers.** Every message carries `eventId` and `eventType`. The payload carries `schemaVersion` (currently 1).
- **Delivery.** At-least-once. Consumers de-duplicate on `eventId` using `processed_events`, as `WorkItemNotificationConsumer` shows.
- **Local development.** Set `CLAIMS_KAFKA_ENABLED=false` (the default) to log events instead of publishing them.

**Stage SLAs** come from `claims.workflow.stage-sla`. They stamp `dueBy` on each work item, which lets a downstream service escalate overdue claims.

### Example: approver returns a claim to the assessor

```
POST /claims/{id}/rework  {targetStage: ASSESSMENT, reason: AMOUNT_DISCREPANCY, ...}   (arun.approver)
  ├─ claims: PENDING_APPROVAL@APPROVAL → REWORK_REQUIRED@ASSESSMENT, rework_count=1, version+1
  ├─ claim_status_history: RETURN_FOR_REWORK by arun.approver, AMOUNT_DISCREPANCY
  └─ outbox → lifecycle.v1  CLAIM_RETURNED_FOR_REWORK
            → work-items.v1 CLAIM_WORK_ITEM_CREATED {stage: ASSESSMENT, rework: true, returnedFrom: APPROVAL}
POST /claims/{id}/assessment {assessedAmount: 7500, coverageConfirmed: true}            (asha.assessor)
  └─ REWORK_REQUIRED@ASSESSMENT → PENDING_APPROVAL@APPROVAL   (CLAIM_REWORK_COMPLETED + new work item)
```

## 7. Implementation patterns

The claims module follows the conventions already used by the policy module:
- Layered packages: `api`, `application`, `domain`, `infrastructure`.
- Flyway-owned schema with Hibernate `validate`.
- Records for DTOs.
- Specifications for search.
- A single `@RestControllerAdvice`.

It adds the following:
- **`workflow` and `eligibility`.** Pure Java, with no Spring or JPA. Every rule lives here and is unit tested.
- **`ClaimService`.** Commands only. Each method is one transaction: load → version check → state machine → stage rules → mutate → history → outbox.
- **`ClaimQueryService`.** Reads only. Responses include `availableActions`, so the UI never re-implements workflow rules.
- **Errors.** RFC 7807 `ProblemDetail` with a stable `code`: 400 validation, 401 identity, 403 role/authority/four-eyes, 404, 409 workflow/stale version, 422 business rule.

The prompt in [`PROMPT.md`](PROMPT.md) captures these conventions. Use it when you extend this module or generate a sibling service.
