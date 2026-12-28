-- Null until payment-service opened a checkout page; always null with the mock provider.
ALTER TABLE booking ADD COLUMN payment_url VARCHAR(2048);
