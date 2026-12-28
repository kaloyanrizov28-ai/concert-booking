# Demo script

Takes about 15 minutes. Run the commands from the project root, in one Bash or Zsh terminal.
The same requests are in [`requests.http`](../requests.http) for the IntelliJ HTTP client.

This script uses the mock payment provider. If your `.env` sets `PAYMENT_PROVIDER=stripe`, change it to `mock` first.

## 0. Start

```bash
docker compose --profile apps up -d --build
docker compose --profile apps ps
```

Where to watch:

- **Kafka UI:** http://localhost:8090, then *Topics* → `booking-events` or `payment-events` → *Messages*
- **Logs**, in a second terminal:

```bash
docker compose --profile apps logs -f booking-service payment-service notification-service
```

These helpers keep the steps below short. `new_concert` creates a concert with 15 seats, `book 0` books its first seat,
`status` shows the latest booking.

```bash
json() { curl -s -H 'Content-Type: application/json' "$@"; }
new_concert() {
  VENUE=$(json localhost:8081/venues -d '{"name":"Arena Sofia","city":"Sofia","rows":3,"seatsPerRow":5}' | jq .id)
  CONCERT=$(json localhost:8081/concerts -d "{\"name\":\"Summer Night\",\"artist\":\"The Example Band\",\"date\":\"2035-07-01\",\"venueId\":$VENUE,\"ticketPrice\":49.99}" | jq .id)
  echo "concert $CONCERT"
}
book() {
  SEAT=$(curl -s "localhost:8081/concerts/$CONCERT/seats" | jq ".[$1].id")
  BOOKING=$(json localhost:8082/booking -d "{\"ConcertId\":$CONCERT,\"seatIds\":[$SEAT],\"customerEmail\":\"fan@example.com\"}" | jq .id)
  status
}
status() { curl -s "localhost:8082/booking/$BOOKING" | jq -c '{id, status, holdExpiresAt}'; }
```

They need `jq`. If `book` prints an error directly after `new_concert`, the seats have not arrived yet: repeat it.

## 1. Payment succeeds: CONFIRMED

```bash
PAYMENT_MOCK_FAILURE_RATE=0 docker compose --profile apps up -d payment-service
new_concert
book 0        # PENDING
sleep 10; status   # CONFIRMED
```

In `booking-events`: `BookingRequested`, then `BookingConfirmed`. In `payment-events`: `PaymentSucceeded`.
All of them have the booking id as key, so they are in one partition and stay in order.

## 2. Payment fails: CANCELLED

```bash
PAYMENT_MOCK_FAILURE_RATE=1 docker compose --profile apps up -d payment-service
book 1
sleep 15; status   # CANCELLED
```

This is the compensation: Booking releases the seat and publishes `BookingCanceled` with reason `PAYMENT_FAILED`.
Running `book 1` again works, because the seat is free.

## 3. Nobody pays in time: EXPIRED

```bash
BOOKING_HOLD_DURATION=10s BOOKING_EXPIRY_INTERVAL=PT5S docker compose --profile apps up -d booking-service
docker compose stop payment-service
sleep 10      # booking-service is starting
book 2
sleep 20; status   # EXPIRED
```

## 4. Payment arrives too late: PAID_AFTER_EXPIRY

Continue directly after step 3. The request for the expired booking is still waiting in Kafka.

```bash
PAYMENT_MOCK_FAILURE_RATE=0 docker compose --profile apps up -d payment-service
sleep 15; status   # still EXPIRED
docker compose logs --since 1m notification-service | grep "$BOOKING was canceled"
```

The seat may already belong to someone else, so the booking stays `EXPIRED` and Booking publishes
`BookingCanceled` with reason `PAID_AFTER_EXPIRY`. With Stripe, Payment refunds the customer when it receives this event.

Back to the defaults, but without random failures:

```bash
PAYMENT_MOCK_FAILURE_RATE=0 docker compose --profile apps up -d
sleep 10      # booking-service is starting
```

## 5. Chaos test: Kafka is down

```bash
docker compose stop kafka
book 3        # still works: PENDING
docker exec postgres-booking psql -U booking -c \
  "SELECT id, event_type, published_at FROM outbox_event ORDER BY id DESC LIMIT 1"
```

`published_at` is empty: the event was saved in the same transaction as the booking and waits in the outbox.

```bash
docker compose start kafka
sleep 40; status   # CONFIRMED
```

Nothing was lost. Repeat the query to see that `published_at` is now set.

## 6. Poison pill: dead letter topic

Send a record that the consumer cannot read, followed by a normal booking.

```bash
echo '1:this is not json' | docker exec -i kafka /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:9092 --topic payment-events \
  --reader-property parse.key=true --reader-property key.separator=:
book 4
sleep 10; status   # CONFIRMED: the bad record did not block the others
```

In Kafka UI the record is now in the topic `payment-events.DLT`. Its headers show the original topic,
partition and offset, and the exception. It went there without retries, because no retry can make it readable.

## Clean up

```bash
docker compose --profile apps down      # keeps the databases
docker compose --profile apps down -v   # deletes them too
```
