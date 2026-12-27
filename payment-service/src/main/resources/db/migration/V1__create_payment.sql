CREATE TABLE payment (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id      BIGINT         NOT NULL UNIQUE,
    amount          NUMERIC(10,2)  NOT NULL,
    status          VARCHAR(20)    NOT NULL
                    CHECK (status IN ('PROCESSING', 'SUCCEEDED', 'FAILED')),
    reference       VARCHAR(255),
    failure_reason  VARCHAR(255),
    created_at      TIMESTAMPTZ    NOT NULL,
    completed_at    TIMESTAMPTZ,
    version         BIGINT         NOT NULL
);
