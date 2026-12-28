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

Set these as environment variables. Keys never go in the code.

| Channel | Variables |
|---|---|
| Email | `EMAIL_PROVIDER=resend`, `RESEND_API_KEY`, `RESEND_FROM` |
| SMS | `SMS_PROVIDER=twilio`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_FROM` |
| Push | `PUSH_PROVIDER=webpush`, `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` |

Also set `LIMITS_ENABLED=true`. It allows 3 messages a day per person and 50 texts a month, and only Irish mobile numbers are accepted.

## The front end

`web/` is a plain HTML page. At the top a computer, a phone and a tablet receive demo messages, and each service can be broken. Below that it tells the story of one Friday night and lets you run the kitchen. Open it with any static server, for example `python3 -m http.server 5173 -d web`.

By itself it runs a copy of the rules in the browser (`web/kitchen.js`) and sends nothing. The three devices always stay in demo mode. To run the kitchen on the real service, put its address in `<meta name="api" content="http://localhost:8080">` in `web/index.html`. Switching ovens and putting orders back need the admin key, and the page has no way to enter one yet.

## API

| Call | What it does |
|---|---|
| `POST /notifications` | Accepts one. Send an `Idempotency-Key` header and a repeated request returns the first one |
| `GET /notifications/{id}` | Status and every try. The recipient is masked |
| `GET /board` | Counts, breaker states and the newest 30 |
| `POST /admin/notifications/{id}/requeue` | Puts one back from the DLQ |
| `POST /admin/channels/{channel}/requeue` | Puts back everything a channel lost |
| `PUT /admin/channels/{channel}` | Switches a provider off or on |
| `GET /admin/audit` | Who was moved, put back or switched |
| `GET /actuator/prometheus` | Metrics |

## What it promises, and what it doesn't

- An accepted notification is never lost. It ends as `SENT`, or as `DLQ` where you can see it.
- A duplicate message from Kafka is not sent twice.
- It is **not** exactly-once. If a consumer dies after the provider said yes and before Postgres heard about it, the message is sent again. For email, Resend recognises the id and drops the second one. Twilio has nothing like that, so one person could get the same text twice.
- The channel switches and breakers live in memory, so each copy of the app has its own.
- One Kafka broker and one Redis here. Surviving the loss of a broker needs three, and a second region needs MirrorMaker. [docs/scaling.md](docs/scaling.md) explains how; it isn't built.
