# Fault-tolerant notification system

[![Tests](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml/badge.svg)](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml)

Sends email, SMS and push messages, and keeps every one of them when something breaks: a provider, a consumer, Kafka itself.

Java 17, Spring Boot 3.5, Kafka, PostgreSQL, Redis, Docker.

## The idea, as a pizza shop

| In the shop | In the code |
|---|---|
| The person on the phone writes the order down | `NotificationController` saves the row, answers 202 |
| The spike where new tickets wait | the `outbox` table and `OutboxRelay` |
| The ticket rails, one per oven | the topics `notifications.email`, `.sms`, `.push` |
| The chefs | `NotificationConsumer`, three per channel |
| "Mine!" | `claim()`, one UPDATE that only one chef can win |
| The order screen everyone trusts | Postgres |
| The tray for orders that went wrong | the DLQ topics and status `DLQ` |
| The manager who puts them back | `POST /admin/channels/EMAIL/requeue` |

## What happens to a message

```mermaid
flowchart LR
  API["POST /notifications"] -->|row + ticket in one transaction| DB[(Postgres)]
  DB -->|OutboxRelay| T["notifications.email / .sms / .push"]
  T --> C["claim, rate limit, circuit breaker, send"]
  C -->|worked| S["SENT"]
  C -->|failed| R["retry topics: 2 s, 4 s, 8 s"]
  R --> C
  C -->|4 failures, or can never work| D["DLQ + alert"]
  D -->|requeue| DB
```

## Run it

```bash
docker compose --profile app up --build
```

Then open http://localhost:8080.

```bash
curl -i localhost:8080/notifications -H 'Content-Type: application/json' \
  -d '{"channel":"EMAIL","recipient":"sam@example.com","template":"order-ready","data":{"name":"Sam","order":"42"}}'
```

Nothing is really sent: all three providers start as `simulated` and write to the log.

If you ran an older version, clear its database first with `docker compose down -v`.

### Break it on purpose

```bash
K='X-Admin-Key: local-admin'
curl -X PUT  localhost:8080/admin/channels/EMAIL -H "$K" -H 'Content-Type: application/json' -d '{"up":false}'
# send a few emails, then watch them go PENDING, RETRYING, DLQ
curl localhost:8080/board
curl -X PUT  localhost:8080/admin/channels/EMAIL -H "$K" -H 'Content-Type: application/json' -d '{"up":true}'
curl -X POST localhost:8080/admin/channels/EMAIL/requeue -H "$K"
```

## Send for real

[docs/go-live.md](docs/go-live.md) goes from an empty server to real email, push and texts. Everything it needs is in `deploy/`.

## The page

The app serves the page in `web/` itself, at `localhost:8080`.

- **Practice:** a computer, a phone and a tablet get demo messages from a copy of the rules in the browser. You can break each service. Nothing is sent.
- **For real:** your own inbox, phone and browser. You prove with a six digit code that an address is yours.
- **How it works:** the same system told as a pizza kitchen on a Friday night.
- **`/admin.html`:** the dashboard. Counts, breakers, every try, switches, and putting messages back. It asks for the admin key.

## API

| Call | What it does |
|---|---|
| `POST /notifications` | Accepts one. Send an `Idempotency-Key` header and a repeated request returns the first one |
| `POST /verifications` | Sends a six digit code to an address |
| `POST /verifications/confirm` | Swaps the code for a token. Send it as `X-Recipient-Token` |
| `GET /notifications/{id}` | Status and every try. The recipient is masked |
| `GET /notifications?ids=a,b` | The same for up to 30 at once |
| `GET /board` | Counts and breaker states |
| `GET /admin/board` | The same, plus the newest 30 messages |
| `POST /admin/notifications/{id}/requeue` | Puts one back from the DLQ |
| `POST /admin/channels/{channel}/requeue` | Puts back everything a channel lost |
| `PUT /admin/channels/{channel}` | Switches a provider off or on |
| `GET /admin/audit` | Who was moved, put back or switched |
| `GET /actuator/prometheus` | Metrics |

## How it is tested

Every push runs two jobs on GitHub:

1. 36 tests with a real Postgres and Redis and an in-memory Kafka. A provider that keeps failing, a message that arrives twice, a broken message, wrong codes, and the exact requests that Resend, Twilio and the push services get.
2. The files in `deploy/` start the whole service, and a real browser asks for a code, sends a message, switches email off, watches the DLQ, and puts the message back.

No test sends a real email, text or push. That needs keys.

## What it promises, and what it doesn't

- An accepted notification is never lost. It ends as `SENT`, or as `DLQ` where you can see it.
- A duplicate message from Kafka is not sent twice.
- It is **not** exactly-once. If a consumer dies after the provider said yes and before Postgres heard about it, the message is sent again. For email, Resend recognises the id and drops the second one. Twilio has nothing like that, so one person could get the same text twice.
- Addresses and messages are deleted after 7 days.
- The channel switches and breakers live in memory, so each copy of the app has its own.
- One Kafka broker and one Redis here. Surviving the loss of a broker needs three, and a second region needs MirrorMaker. [docs/scaling.md](docs/scaling.md) explains how; it isn't built.
