# Build prompt — Claims workflow module

Use this prompt, together with the repository, when you ask an AI assistant to extend or regenerate this module. The same prompt is a starting point for a sibling workflow such as endorsements or renewals.

Before you use it, check two things:
- Replace anything in `<angle brackets>`.
- Paste the conventions from your team's other repositories into section 0, so the output matches them.

---

## 0. Context and conventions

You are working in an existing Spring Boot 3.3 / Java 17 / PostgreSQL / Flyway / Angular 18 repository (`chubb-policy-management`). Follow its existing patterns exactly:

- **Packages.** Use `api`, `application`, `domain` and `infrastructure` per feature (`com.chubb.policy.<feature>.*`).
- **Pure business rules.** Put workflow and eligibility rules in a package with **no Spring or JPA imports**, so they can be unit-tested in isolation.
- **Schema.** Every schema change is a new Flyway migration `V<n>__<description>.sql`. Never edit an applied migration. JPA uses `ddl-auto: validate`.
- **DTOs.** Request and response DTOs are Java records in the `api` package, with Jakarta Bean Validation annotations. Entities never leave the service layer.
- **Errors.** Use RFC 7807 `ProblemDetail` with a stable `code` property:
  - 400 validation
  - 401 missing identity
  - 403 role / authority / four-eyes
  - 404 not found
  - 409 illegal transition or stale version
  - 422 business rule
- **Concurrency.** Optimistic locking: entity `@Version`, and every state-changing request carries `expectedVersion`.
- **Events.** Write to a transactional outbox in the same transaction. A relay publishes to Kafka. Key = aggregate id. Headers are `eventId` and `eventType`. The payload has `schemaVersion`. Consumers are idempotent on `eventId`.
- **Audit.** Write an append-only history row for every state change: actor, roles, reason code, comment, amount, timestamp.
- **Angular.** Standalone components, `@if`/`@for` control flow, one service per API resource, an HTTP interceptor for identity headers, and RFC 7807 errors shown by `code`.
- **Tests.** JUnit 5. Pure rule tests for every transition-table row. `@SpringBootTest` with the H2 `test` profile for service flows. MockMvc tests for HTTP status codes.
- <paste your team's additional conventions here: naming, logging format, observability, security, CI checks>

## 1. Business requirements

Implement a <claims> workflow with these properties:

1. **Creation and validation.**
   - Validate the policy number format `<POL-YYYY-NNNNNN>`.
   - The policy must exist and be in force (ACTIVE, or EXPIRED within a <90>-day reporting window when the loss is inside the cover period).
   - The loss date must be in the cover period and not in the future.
   - The claim currency must match the policy currency.
   - There must be no duplicate open claim for the same policy and loss date.
   - Late notification (> <30> days) and a flagged policy are warnings, not errors.
   - Expose a side-effect-free eligibility endpoint as well as the create endpoint.
   - Creation accepts an `Idempotency-Key` header.
2. **Sequential stages.** <REGISTRATION → DOCUMENT_VERIFICATION → ASSESSMENT → APPROVAL → SETTLEMENT>. Each stage has owner roles, one endpoint, and stage-specific rules. <List the rules per stage.>
3. **Rework, rejection and resubmission.**
   - Any stage owner may return the claim to an earlier stage, with a reason code and a comment, up to <3> cycles.
   - Every stage after the rework target runs again.
   - The initiator resubmits from REGISTRATION.
   - Reject is terminal, but a manager may reopen within <30> days.
   - The initiator may withdraw before settlement.
4. **Roles.** <CLAIM_INITIATOR, DOCUMENT_VERIFIER, CLAIMS_ASSESSOR, CLAIMS_APPROVER, CLAIMS_MANAGER, FINANCE_OFFICER>, with an approval authority limit and four-eyes rules: <registrant ≠ verifier, assessor ≠ approver, approver ≠ settler>.
5. **Persistence.**
   - The claim table holds the current status and stage, rework counters, amounts with CHECK constraints, and the version.
   - Separate tables for documents, history, outbox, and processed events.
   - Add indexes for the work queues `(current_stage, status)`.
   - Add a partial unique index for duplicate open claims.
6. **Events.** A lifecycle topic carries every transition. A work-item topic carries the hand-off to the next stage's roles, with an SLA `dueBy`. Add a DLT for consumers.
7. **UI.**
   - A role switcher (local only).
   - A work queue ("my queue" = stages my roles own).
   - Two-step registration: validate, then form plus documents.
   - A claim detail page with a stage stepper, documents, history timeline, and action forms driven by the server's `availableActions`.

## 2. Deliverables

- A Flyway migration.
- Entities, repositories, a pure state machine with its transition table in Javadoc, application services (command and query), a controller, and DTOs.
- The outbox writer, relay and consumer, plus configuration properties.
- The OpenAPI spec update, the design document (state diagram in Mermaid, RACI, events table), and the README.
- Tests as described in section 0.

## 3. Acceptance checks

- Every row of the transition table has a passing unit test.
- The happy path, rework to REGISTRATION then resubmit, rework to ASSESSMENT then reassess, reject then reopen, the four-eyes violation, the authority limit and a stale version all have service-level tests.
- `mvn test` and `ng build` pass, and Flyway migrates a clean PostgreSQL database.
