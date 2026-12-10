-- =====================================================================================
-- Claims workflow schema
--   claims                 : one row per claim, current status + stage (optimistic locking)
--   claim_documents        : supporting documents, verified at DOCUMENT_VERIFICATION
--   claim_status_history   : append-only audit of every workflow action (who / what / why)
--   claim_outbox_events    : transactional outbox, relayed to Kafka by OutboxRelay
--   processed_events       : consumer-side de-duplication for at-least-once delivery
-- =====================================================================================

CREATE SEQUENCE claim_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE claims (
    id                      UUID PRIMARY KEY,
    claim_number            VARCHAR(20)    NOT NULL UNIQUE,
    policy_id               UUID           NOT NULL REFERENCES policies (id),
    policy_number           VARCHAR(30)    NOT NULL,
    line_of_business        VARCHAR(20)    NOT NULL,
    claimant_name           VARCHAR(160)   NOT NULL,
    claimant_email          VARCHAR(254),
    loss_date               DATE           NOT NULL,
    reported_date           DATE           NOT NULL,
    loss_cause              VARCHAR(60)    NOT NULL,
    loss_description        VARCHAR(4000)  NOT NULL,
    loss_location           VARCHAR(200),
    claimed_amount          NUMERIC(16, 2) NOT NULL CHECK (claimed_amount > 0),
    currency                VARCHAR(3)     NOT NULL,
    assessed_amount         NUMERIC(16, 2) CHECK (assessed_amount >= 0),
    approved_amount         NUMERIC(16, 2) CHECK (approved_amount >= 0),
    settled_amount          NUMERIC(16, 2) CHECK (settled_amount >= 0),
    payment_reference       VARCHAR(60),
    settled_on              DATE,
    status                  VARCHAR(40)    NOT NULL CHECK (status IN (
                                'PENDING_DOCUMENT_VERIFICATION', 'PENDING_ASSESSMENT', 'PENDING_APPROVAL',
                                'PENDING_SETTLEMENT', 'REWORK_REQUIRED', 'SETTLED', 'REJECTED', 'WITHDRAWN')),
    current_stage           VARCHAR(30)    NOT NULL CHECK (current_stage IN (
                                'REGISTRATION', 'DOCUMENT_VERIFICATION', 'ASSESSMENT', 'APPROVAL', 'SETTLEMENT')),
    rework_requested_from   VARCHAR(30),
    rework_count            INTEGER        NOT NULL DEFAULT 0 CHECK (rework_count >= 0),
    last_reason_code        VARCHAR(40),
    last_comment            VARCHAR(2000),
    eligibility_warnings    VARCHAR(1000),
    idempotency_key         VARCHAR(80)    UNIQUE,
    created_by              VARCHAR(80)    NOT NULL,
    created_at              TIMESTAMPTZ    NOT NULL,
    updated_at              TIMESTAMPTZ    NOT NULL,
    closed_at               TIMESTAMPTZ,
    version                 BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT chk_claim_loss_reported CHECK (loss_date <= reported_date),
    CONSTRAINT chk_claim_approved_le_assessed CHECK (
        approved_amount IS NULL OR assessed_amount IS NULL OR approved_amount <= assessed_amount)
);

-- Work queues: "everything waiting at stage X" is the dominant read pattern.
CREATE INDEX idx_claim_stage_status ON claims (current_stage, status);
CREATE INDEX idx_claim_status       ON claims (status);
CREATE INDEX idx_claim_policy       ON claims (policy_id);
CREATE INDEX idx_claim_created_at   ON claims (created_at DESC);

-- At most one OPEN claim per policy per loss date (backs the DUPLICATE_OPEN_CLAIM rule under concurrency).
CREATE UNIQUE INDEX uq_claim_open_per_policy_loss_date ON claims (policy_id, loss_date)
    WHERE status NOT IN ('SETTLED', 'REJECTED', 'WITHDRAWN');

CREATE TABLE claim_documents (
    id                 UUID PRIMARY KEY,
    claim_id           UUID          NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    document_type      VARCHAR(30)   NOT NULL,
    file_name          VARCHAR(200)  NOT NULL,
    storage_reference  VARCHAR(500)  NOT NULL,
    uploaded_by        VARCHAR(80)   NOT NULL,
    uploaded_at        TIMESTAMPTZ   NOT NULL,
    verified           BOOLEAN       NOT NULL DEFAULT FALSE,
    verified_by        VARCHAR(80),
    verified_at        TIMESTAMPTZ
);
CREATE INDEX idx_claim_documents_claim ON claim_documents (claim_id);

CREATE TABLE claim_status_history (
    id             UUID PRIMARY KEY,
    claim_id       UUID          NOT NULL REFERENCES claims (id) ON DELETE CASCADE,
    sequence_no    INTEGER       NOT NULL,
    action         VARCHAR(30)   NOT NULL,
    from_status    VARCHAR(40),
    to_status      VARCHAR(40)   NOT NULL,
    from_stage     VARCHAR(30),
    to_stage       VARCHAR(30)   NOT NULL,
    actor_id       VARCHAR(80)   NOT NULL,
    actor_roles    VARCHAR(200)  NOT NULL,
    reason_code    VARCHAR(40),
    comment        VARCHAR(2000),
    amount         NUMERIC(16, 2),
    occurred_at    TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_claim_history_sequence UNIQUE (claim_id, sequence_no)
);

CREATE TABLE claim_outbox_events (
    id             UUID PRIMARY KEY,
    aggregate_id   UUID           NOT NULL,
    event_type     VARCHAR(60)    NOT NULL,
    topic          VARCHAR(120)   NOT NULL,
    message_key    VARCHAR(80)    NOT NULL,
    payload        VARCHAR(16000) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INTEGER        NOT NULL DEFAULT 0,
    last_error     VARCHAR(1000)
);
CREATE INDEX idx_outbox_unpublished ON claim_outbox_events (created_at) WHERE published_at IS NULL;

CREATE TABLE processed_events (
    event_id      UUID         NOT NULL,
    consumer      VARCHAR(80)  NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (event_id, consumer)
);
