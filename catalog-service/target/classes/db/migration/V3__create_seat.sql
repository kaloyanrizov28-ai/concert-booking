CREATE TABLE seat (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    concert_id   BIGINT        NOT NULL REFERENCES concert (id),
    seat_row     INTEGER       NOT NULL,
    seat_number  INTEGER       NOT NULL,
    price        NUMERIC(10,2) NOT NULL CHECK (price > 0),
    UNIQUE (concert_id, seat_row, seat_number)
);