CREATE TABLE seat_inventory (
    seat_id      BIGINT        PRIMARY KEY,
    concert_id   BIGINT        NOT NULL,
    seat_row     INTEGER       NOT NULL,
    seat_number  INTEGER       NOT NULL,
    price        NUMERIC(10,2) NOT NULL,
    status       VARCHAR(20)   NOT NULL CHECK (status IN ('AVAILABLE', 'HELD', 'SOLD')),
    booking_id   BIGINT,
    version      BIGINT        NOT NULL
);

CREATE INDEX idx_seat_inventory_concert_id ON seat_inventory (concert_id);