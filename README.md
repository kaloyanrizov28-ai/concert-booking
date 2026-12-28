# concert-booking
[![CI](https://github.com/kaloyanrizov28-ai/concert-booking/actions/workflows/ci.yml/badge.svg)](https://github.com/kaloyanrizov28-ai/concert-booking/actions/workflows/ci.yml)

An event driven system for booking concert seats

Java 21, Spring Boot 4.2, Apache Kafka, PostgreSQL. The services share no database and never call each other:
they communicate only through Kafka events. A booking is a saga in which every step reacts to the event before it.

## Architecture

```mermaid
flowchart LR
    Client([Client])

    subgraph Services
        Catalog[catalog-service<br/>:8081]
        Booking[booking-service<br/>:8082]
        Payment[payment-service<br/>:8083]
        Notification[notification-service]
    end

    CatalogDb[(catalog)]
    BookingDb[(booking<br/>outbox_event<br/>processed_event)]
    PaymentDb[(payment<br/>outbox_event)]

    CE{{catalog_events}}
    BE{{booking-events}}
    PE{{payment-events}}

    Client -->|venues, concerts| Catalog
    Client -->|bookings| Booking
    Catalog --- CatalogDb
    Booking --- BookingDb
    Payment --- PaymentDb

    Catalog --> CE
    CE --> Booking
    CE --> Notification
    Booking -->|via outbox| BE
    BE --> Payment
    BE --> Notification
    Payment -->|via outbox| PE
    PE --> Booking
```

Every topic also has a dead letter topic, named `<topic>.DLT`.

### Events
The event classes are in the `common-events` module, in sub-packages of `com.kaloyan.events`.

| Topic | Key | Events | Published by |
|---|---|---|---|
| `catalog_events` | concert id | `catalog.ConcertCreated` | Catalog |
| `booking-events` | booking id | `booking.BookingRequested`, `BookingConfirmed`, `BookingCanceled`, `BookingExpired` | Booking |
| `payment-events` | booking id | `payment.PaymentSessionCreated` (Stripe only), `PaymentSucceeded`, `PaymentFailed` | Payment |

`BookingCanceled` has a `CancellationReason`: `PAYMENT_FAILED` or `PAID_AFTER_EXPIRY`.

### The booking saga

```mermaid
sequenceDiagram
    actor Client
    participant B as booking-service
    participant P as payment-service
    participant N as notification-service

    Client->>B: POST /booking
    Note over B: PENDING, seats HELD
    B-->>P: BookingRequested
    opt payment.provider = stripe
        P-->>B: PaymentSessionCreated
        Note over B: stores paymentUrl
        Client->>P: pays on the Stripe page (result by webhook)
    end
    alt payment succeeds
        P-->>B: PaymentSucceeded
        Note over B: CONFIRMED, seats SOLD
        B-->>N: BookingConfirmed
    else payment fails
        P-->>B: PaymentFailed
        Note over B: CANCELLED, seats AVAILABLE
        B-->>N: BookingCanceled (PAYMENT_FAILED)
    else no result before the hold ends
        Note over B: EXPIRED, seats AVAILABLE
        B-->>N: BookingExpired
        opt the payment succeeds after all
            P-->>B: PaymentSucceeded
            B-->>N: BookingCanceled (PAID_AFTER_EXPIRY)
            B-->>P: BookingCanceled (PAID_AFTER_EXPIRY)
            Note over P: Stripe payments are refunded
        end
    end
```

## Getting started
You need Docker with Compose. To run the services from the IDE you also need JDK 21.

### Everything in Docker

```bash
docker compose --profile apps up -d --build
```

### Infrastructure in Docker, services in the IDE

```bash
docker compose up -d
```

Then start the four `*ServiceApplication` classes in any order. Their default configuration points to `localhost`.
Both modes use the same ports, so stop the containers of the services first:
`docker compose --profile apps stop catalog-service booking-service payment-service notification-service`

### Addresses

| What | Where |
|---|---|
| Catalog API | http://localhost:8081/swagger-ui.html |
| Booking API | http://localhost:8082/swagger-ui.html |
| Payment (Stripe webhook) | http://localhost:8083 |
| Kafka UI | http://localhost:8090 |
| Kafka | `localhost:9092` |
| PostgreSQL | `localhost:5433` (catalog), `5434` (booking), `5435` (payment); user, password and database have the same name |

### Try it
Run [`requests.http`](requests.http) in IntelliJ from top to bottom, or follow [`docs/DEMO.md`](docs/DEMO.md), which also shows
every saga path, a Kafka outage and a poison pill.

### Settings
Copy `.env.example` to `.env` to change the defaults in Docker. In the IDE, use environment variables in the run
configuration. To see the SQL of a service that runs in the IDE, start it with `SPRING_JPA_SHOW_SQL=true`.

Stop with `docker compose --profile apps down`. Add `-v` to delete the databases as well.

## Payment providers
`payment.provider` selects how bookings are paid:

- `mock` (default): an instant random result, no setup needed.
- `stripe`: Stripe Checkout in test mode. `GET /booking/{id}` returns a `paymentUrl` where the customer pays, and
  the result arrives through the webhook `POST /webhooks/stripe` on port 8083. See `.env.example` for the settings.

## Reliability

- **Transactional outbox** (Booking, Payment): an event is saved to `outbox_event` in the same transaction as the change
  it describes. A scheduled job sends the rows in order and retries until Kafka accepts them, so an outage delays
  events but does not lose them.
- **Idempotent consumers:** Kafka and the outbox can deliver an event more than once.
  - Booking records each payment event id in `processed_event`, in the same transaction as the effect.
  - Payment allows one row per booking id, and calls the provider with an idempotency key made from the booking id.
    A repeated request publishes the stored result again, with the same event id.
  - Notification remembers the last 10,000 event ids in memory. It has no database, so a restart forgets them.
- **Retries with backoff:** a failed record is retried after 1, 2 and 4 seconds.
- **Dead letter topics:** after the last retry the record moves to `<topic>.DLT`, so it cannot block its partition.
  Errors that a retry cannot fix go there immediately.
- **Poison pills:** `ErrorHandlingDeserializer` turns unreadable records into such an error. Without it the consumer
  would fail on the same record forever.
- **Concurrent bookings:** optimistic locking on the seats lets only one of two simultaneous bookings win.

## Testing

```bash
./mvnw verify
```

Docker must be running, because the integration tests start their own PostgreSQL and Kafka with Testcontainers.
They don't touch the containers of `docker compose`, and no test calls Stripe.

- **Booking:** the saga paths, duplicates, outbox rollback, concurrent bookings, expiry and poison pills.
- **Payment:** one charge per booking, lost provider answers, and the Stripe flow with a mocked adapter.
- **Notification:** consuming events, including duplicates.
- **Catalog:** unit and controller tests only.

One module: `./mvnw -pl booking-service -am verify`

GitHub Actions runs the same command and builds the Docker images on every push and pull request.

## Known limitations

### Event tables grow without limit
Three tables gain rows with every event, and nothing deletes them yet:

- `processed_event` in Booking: ids of the payment events already handled, used to skip duplicates.
- `outbox_event` in Booking and in Payment: events sent to Kafka. Rows are kept after they are published.

A scheduled cleanup job should eventually delete old rows:

- `processed_event`: only delete rows older than the retention of the `payment-events` topic (7 days by default in
  Kafka). If an id is deleted while its event can still be redelivered, the duplicate would be processed again.
- `outbox_event`: only delete rows where `published_at` is set. The others are still waiting to be sent.

### Other
- Catalog has no outbox. If Kafka is down while a concert is created, `ConcertCreated` can be lost, and the concert's
  seats then can't be booked.
- Nothing reads the dead letter topics. Their records have to be checked and sent again by hand.
- Only one instance of Booking and of Payment should run. Two outbox jobs would send events twice and out of order.
- Notification only writes to its log.
- There is no authentication: anyone who knows a booking id can read the booking.
- Kafka has no named volume. `docker compose down` deletes its topics, but not the databases.

## Roadmap
- Cleanup job for `processed_event` and `outbox_event`
- Outbox in Catalog
- A way to replay records from the dead letter topics
- Real notifications by email
- Health endpoints in Booking and Payment (Catalog already has one)
