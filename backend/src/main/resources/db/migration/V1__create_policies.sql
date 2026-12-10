CREATE TABLE policies (
 id UUID PRIMARY KEY,
 policy_number VARCHAR(30) NOT NULL UNIQUE,
 policyholder_name VARCHAR(160) NOT NULL,
 line_of_business VARCHAR(20) NOT NULL CHECK (line_of_business IN ('PROPERTY','CASUALTY','ABH','MARINE')),
 status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE','EXPIRED','PENDING','CANCELLED')),
 premium_amount NUMERIC(16,2) NOT NULL CHECK (premium_amount >= 0),
 currency CHAR(3) NOT NULL CHECK (currency IN ('USD','SGD','HKD','AUD','JPY','THB')),
 effective_date DATE NOT NULL,
 expiry_date DATE NOT NULL,
 region VARCHAR(40) NOT NULL,
 underwriter VARCHAR(120) NOT NULL,
 flagged_for_review BOOLEAN NOT NULL DEFAULT FALSE,
 created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL,
 CONSTRAINT chk_policy_dates CHECK (expiry_date >= effective_date)
);
CREATE INDEX idx_policy_status ON policies(status);
CREATE INDEX idx_policy_expiry ON policies(expiry_date);
CREATE INDEX idx_policy_holder ON policies(policyholder_name);
CREATE INDEX idx_policy_lob ON policies(line_of_business);
