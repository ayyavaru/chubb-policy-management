-- Objects Hibernate's create-drop does not generate (Flyway owns them in real environments).
CREATE SEQUENCE IF NOT EXISTS claim_number_seq START WITH 1 INCREMENT BY 1;
CREATE TABLE IF NOT EXISTS processed_events (
    event_id UUID NOT NULL, consumer VARCHAR(80) NOT NULL, processed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (event_id, consumer));
