-- Every payment so far was made by the mock.
ALTER TABLE payment
    ADD COLUMN provider             VARCHAR(20)    NOT NULL DEFAULT 'MOCK'
                                    CHECK (provider IN ('MOCK', 'STRIPE')),
    ADD COLUMN provider_session_id  VARCHAR(255)   UNIQUE,
    ADD COLUMN checkout_url         VARCHAR(2048),
    ADD COLUMN expires_at           TIMESTAMPTZ,
    ADD COLUMN payment_intent_id    VARCHAR(255),
    ADD COLUMN refunded_at          TIMESTAMPTZ;

ALTER TABLE payment DROP CONSTRAINT payment_status_check;
ALTER TABLE payment ADD CONSTRAINT payment_status_check
    CHECK (status IN ('PROCESSING', 'AWAITING_CUSTOMER', 'SUCCEEDED', 'FAILED', 'REFUNDED'));
