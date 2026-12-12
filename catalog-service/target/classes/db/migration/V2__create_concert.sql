CREATE TABLE concert (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    artist        VARCHAR(100) NOT NULL,
    concert_date  DATE         NOT NULL,
    venue_id      BIGINT       NOT NULL REFERENCES venue (id)
);

CREATE INDEX idx_concert_venue_id ON concert (venue_id);