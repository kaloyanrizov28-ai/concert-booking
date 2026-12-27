# concert-booking
An event driven system for booking concert seats

## Known limitations

### Event tables grow without limit
Two tables in `booking-service` gain rows with every event, and nothing deletes them yet:

- `processed_event`: ids of the payment events already handled, used to skip duplicates.
- `outbox_event`: booking events sent to Kafka. Rows are kept after they are published.

A scheduled cleanup job should eventually delete old rows:

- `processed_event`: only delete rows older than the retention of the `payment-events` topic (7 days by default in
  Kafka). If an id is deleted while its event can still be redelivered, the duplicate would be processed again.
- `outbox_event`: only delete rows where `published_at` is set. The others are still waiting to be sent.
