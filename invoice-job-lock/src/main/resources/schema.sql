CREATE TABLE invoice (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id integer NOT NULL,
    billing_month date NOT NULL CHECK (EXTRACT(DAY FROM billing_month) = 1),
    replica text NOT NULL,
    UNIQUE (customer_id, billing_month)
);

-- Baseline for NONE and LOCK. Only the generated invoice number is unique.
CREATE TABLE invoice_unchecked (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id integer NOT NULL,
    billing_month date NOT NULL CHECK (EXTRACT(DAY FROM billing_month) = 1),
    replica text NOT NULL
);

-- The experiment sends a separate tick to each scheduler for the same bill.
CREATE TABLE job_tick (
    replica text PRIMARY KEY,
    customer_id integer NOT NULL,
    billing_month date NOT NULL CHECK (EXTRACT(DAY FROM billing_month) = 1),
    mode text NOT NULL CHECK (mode IN ('NONE', 'LOCK', 'UNIQUE', 'BOTH'))
);

CREATE TABLE job_result (
    replica text PRIMARY KEY,
    jvm_pid bigint,
    backend_pid integer,
    lock_result text,
    outcome text
);

INSERT INTO job_result (replica) VALUES ('A'), ('B');
