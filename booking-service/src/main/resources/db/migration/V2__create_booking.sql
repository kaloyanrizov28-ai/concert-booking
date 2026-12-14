CREATE TABLE booking (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    concert_id       BIGINT        NOT NULL,
    customer_email   VARCHAR(255)  NOT NULL,
    status           VARCHAR(20)   NOT NULL
                     CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')),
    total_price      NUMERIC(10,2) NOT NULL,
    created_at       TIMESTAMPTZ   NOT NULL,
    hold_expires_at  TIMESTAMPTZ   NOT NULL,
    version          BIGINT        NOT NULL
);

ALTER TABLE seat_inventory
    ADD CONSTRAINT fk_seat_inventory_booking FOREIGN KEY (booking_id) REFERENCES booking (id);

CREATE INDEX idx_seat_inventory_booking_id ON seat_inventory (booking_id);