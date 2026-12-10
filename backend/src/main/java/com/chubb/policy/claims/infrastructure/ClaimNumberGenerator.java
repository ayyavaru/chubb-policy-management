package com.chubb.policy.claims.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** Human-readable claim numbers, e.g. {@code CLM-2026-000042}, backed by a database sequence. */
@Component
public class ClaimNumberGenerator {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ClaimNumberGenerator(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public String next() {
        Long value = jdbc.queryForObject("select nextval('claim_number_seq')", Long.class);
        return "CLM-%d-%06d".formatted(LocalDate.now(clock).getYear(), value);
    }
}
