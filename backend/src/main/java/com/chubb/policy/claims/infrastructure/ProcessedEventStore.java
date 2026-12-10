package com.chubb.policy.claims.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/** Consumer-side idempotency: Kafka delivers at least once, so each consumer records what it handled. */
@Component
public class ProcessedEventStore {

    private final JdbcTemplate jdbc;

    public ProcessedEventStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return {@code true} the first time this consumer sees the event, {@code false} for a redelivery */
    public boolean markProcessed(UUID eventId, String consumer) {
        int inserted = jdbc.update(
                "insert into processed_events (event_id, consumer, processed_at) values (?, ?, ?) on conflict do nothing",
                eventId, consumer, Timestamp.from(Instant.now()));
        return inserted == 1;
    }
}
