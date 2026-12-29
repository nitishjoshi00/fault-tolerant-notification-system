# Fault-tolerant notification system

[![Tests](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml/badge.svg)](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml)

Sends email, SMS and push messages, and keeps every one of them when something breaks: a provider, a consumer, Kafka itself.

Java 25, Spring Boot 4.2, Kafka, PostgreSQL, Redis, Docker.

![The page: 180 seats on a plane fill up as their messages arrive](docs/page.webp)

## The idea, in one flight

A flight moves to gate 22, and 180 passengers have to hear about it: 90 by push, 60 by email and 30 by text. A lost message is an empty seat.

| On the page | In the code |
|---|---|
| The airline hands in 180 messages | `NotificationController` saves each row and answers 202 |
| The shelves where every message has a copy | Postgres, with the `outbox` table and `OutboxRelay` |
| The three belts | the topics `notifications.email`, `.sms`, `.push`, with three consumers each |
| The gate that lets one tray through at a time | `RateLimiter`, a token bucket in Redis |
| "This one is mine" | `claim()`, one UPDATE that only one consumer can win |
| The switch that stops calls to a dead company | `Breakers`, Resilience4j |
| The front belt: 2, 4 and 8 seconds | the retry topics, see `WithRetries` |
| The cage | the DLQ topics and status `DLQ` |
| "Send the 30 again" | `POST /admin/channels/SMS/requeue` |

## What happens to a message

```mermaid
flowchart LR
  API["POST /notifications"] -->|row + ticket in one transaction| DB[(Postgres)]
  DB -->|OutboxRelay| T["notifications.email / .sms / .push"]
  T --> C["wait for a slot, claim, circuit breaker, send"]
  C -->|worked| S["SENT"]
  C -->|failed| R["retry topics: 2 s, 4 s, 8 s"]
  R --> C
  C -->|4 failures, or can never work| D["DLQ + alert"]
  D -->|requeue| DB
  DB -->|"no progress for 30 minutes: new ticket"| T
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

- **The cabin:** tell 180 passengers that their gate changed, then switch off the text company, Kafka or the whole server and see who still gets the news. It runs a copy of the Java rules in the browser (`web/service.js`), and nothing is sent.
- **The devices:** a computer, a phone and a tablet. In practice they get demo messages. For real, it's your own inbox, phone and browser, after you have proved with a six digit code that an address is yours. A real message always says that it's a test and that no flight is behind it.
- **Under the floor:** the same rules as trays on belts, one step at a time, with switches at the end.
- **`/admin.html`:** the dashboard. Counts, breakers, every try, switches, and putting messages back. It asks for the admin key.

The page is plain HTML, CSS and JavaScript without a build step. Its scenes were modelled and rendered in Blender.

## API

| Call | What it does |
|---|---|
| `POST /notifications` | Accepts one. Send an `Idempotency-Key` header and a repeated request returns the first one. The same key with a different message is a 422 |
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

1. 52 tests with a real Postgres and Redis and an in-memory Kafka. A provider that keeps failing, a message that arrives twice, a consumer that dies while sending, a lost ticket, wrong codes, bad settings, and the exact requests that Resend, Twilio and the push services get.
2. The files in `deploy/` start the whole service, and a real browser asks for a code, sends a message, switches email off, watches the DLQ, and puts the message back. `e2e/frames_test.py` looks at all 64 pictures of the flight and presses every button, on a laptop and a phone size. Then `e2e/kill_test.py` kills Kafka and sends 100 messages, starts it again, sends 200 more and kills the app halfway. All 300 have to arrive.

No test sends a real email, text or push. That needs keys.

## What it promises, and what it doesn't

- As long as Postgres has it, an accepted notification ends as `SENT`, or as `DLQ` where you can see it. Losing Kafka or the app in the middle doesn't change that. Losing the Postgres disk does, so back it up.
- A duplicate message from Kafka is not sent twice.
- It is **not** exactly-once. If a provider sends a message and we never hear the yes, because we died or the answer took over 10 seconds, the message is sent again. For email, Resend recognises the id and drops the second one. Twilio has nothing like that, so one person could get the same text twice.
- One SMS is one paid text: 160 characters, or 70 with emoji or special letters. Longer ones are refused.
- After a crash, Kafka waits 45 seconds before it gives the messages of a dead consumer to another one.
- Addresses and messages are deleted after 7 days, also the ones on the DLQ.
- The channel switches and breakers live in memory, so each copy of the app has its own.
- One Kafka broker and one Redis here. Surviving the loss of a broker needs three, and a second region needs MirrorMaker. [docs/scaling.md](docs/scaling.md) explains how; it isn't built.
