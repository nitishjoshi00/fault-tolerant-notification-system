# Fault-tolerant notification system

[![Tests](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml/badge.svg)](https://github.com/nitishjoshi00/fault-tolerant-notification-system/actions/workflows/tests.yml)

Sends email, SMS and push messages, and keeps every one of them when something breaks: a provider, a consumer, Kafka itself.

Java 25, Spring Boot 4.2, Kafka, PostgreSQL, Redis, Docker.

**Try it: [gate-22.netlify.app](https://gate-22.netlify.app).** The demo runs in your browser and sends nothing real. The service behind it is written and tested, and [docs/go-live.md](docs/go-live.md) lists what has to be bought before it can write to real people.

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
  C -->|"too late to be of use"| X["EXPIRED"]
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
- **The route:** three messages travel through a map of every part by themselves, and at each stop a small drawing shows what happens there. Click a part to stay, read more, see the code behind it or switch it off, and flip to the setup that a big company would run. On a phone the camera goes along with the messages.
- **Under the floor:** the same rules as trays on belts, one step at a time, with switches at the end.
- **Send your own:** a demo account with a list of people. They have to say yes first, a draft is checked for things you never said, and one wrong number doesn't touch the others. In the demo this runs in the browser (`web/accounts.js`). With the service behind the page, the same screen uses `/my`.
- **Walk me through:** nine stops with the arrow keys, for showing the project to somebody.
- **Day and night:** the switch in the header. The big pictures are darkened in the shader, where lamps, windows and signs stay lit.
- **`/admin.html`:** the dashboard. Counts, breakers, every try, switches, and putting messages back. It asks for the admin key.

The code that the page shows is cut out of the real files by `e2e/snippets.py`, and the tests fail if the two differ.

The page is plain HTML, CSS and JavaScript without a build step. Its scenes were modelled and rendered in Blender.

## Accounts

- **Login:** a demo account needs a name, and its messages take the whole way and stop just before the real provider. A real account needs an email address and the code that arrives there. There are no passwords. The cookie is `HttpOnly` and `SameSite=Strict`.
- **Receivers:** adding somebody sends them one fixed question. Only their own yes opens the way, and the same link says stop later. `DeliveryService` asks once more right before a message leaves.
- **Groups:** one message to up to 50 people is one row and one ticket for each of them, saved in one transaction. The sender sees who didn't get it and why, and can try again for those only.
- **Drafts:** the AI gets the wish and no names or addresses. It can't send. Every time, date, number and link that the person didn't type is marked. Without a key a few plain rules stand in.
- **Bounces:** Resend and Twilio report messages that never arrived. The signature is checked, the message becomes `BOUNCED`, and a dead address gets nothing more from anybody.
- **Limits:** 100 messages and 20 drafts a day for each account, 4 messages a day for each address, and the monthly caps on top.

## API

| Call | What it does |
|---|---|
| `POST /notifications` | Accepts one. `validMinutes` says how long it is of use: after that it becomes `EXPIRED` and is not sent. Send an `Idempotency-Key` header and a repeated request returns the first one. The same key with a different message is a 422 |
| `POST /verifications` | Sends a six digit code to an address |
| `POST /verifications/confirm` | Swaps the code for a token. Send it as `X-Recipient-Token` |
| `GET /notifications/{id}` | Status and every try. The recipient is masked |
| `GET /notifications?ids=a,b` | The same for up to 30 at once |
| `POST /login/demo`, `POST /login`, `DELETE /login` | In with a name, in with an email and its code, out |
| `GET`, `POST /my/receivers`, `DELETE /my/receivers/{id}` | The people on your list |
| `GET`, `POST /invitations/{secret}` | What the invited person sees, and their yes or no |
| `POST /my/drafts` | A draft, with everything marked that you never said |
| `GET`, `POST /my/messages` | One message to several people, and what became of it. `Idempotency-Key` is required |
| `POST /my/messages/{id}/retry` | Again, for the people who didn't get it |
| `DELETE /my/account` | Forgets the account with its list and messages |
| `POST /hooks/resend`, `POST /hooks/twilio` | Where the two report that something came back |
| `GET /board` | Counts and breaker states |
| `GET /admin/board` | The same, plus the newest 30 messages |
| `GET /admin/notifications/{id}` | One message with every try, also from an account |
| `POST /admin/notifications/{id}/requeue` | Puts one back from the DLQ |
| `POST /admin/channels/{channel}/requeue` | Puts back everything a channel lost |
| `PUT /admin/channels/{channel}` | Switches a provider off or on |
| `GET /admin/audit` | Who was moved, put back or switched |
| `GET /actuator/prometheus` | Metrics: deliveries, the DLQ, how many tickets wait in the outbox and for how long, open breakers. On a server they have their own port, 9090, which isn't open to the outside |

## How it is tested

Every push runs two jobs on GitHub:

1. 87 tests with a real Postgres and Redis and an in-memory Kafka. A provider that keeps failing, a message that arrives twice, a consumer that dies while sending, a consumer that comes back after its claim has run out, a lost ticket, a message that has become useless during an outage, wrong codes, bad settings, and the exact requests that Resend, Twilio, Claude and the push services get. For the accounts: nobody is written to before their yes, a stop counts for a message that is already waiting, one account can't see or touch another's, a second tap sends nothing twice, and a forged webhook is refused.
2. The files in `deploy/` start the whole service, and a real browser asks for a code, sends a message, switches email off, watches the DLQ, puts the message back, opens a demo account, answers an invitation and stops it again. `e2e/frames_test.py` looks at all 64 pictures of the flight and presses every button, on a laptop and a phone size. Then `e2e/kill_test.py` takes away Kafka, Redis, Postgres for a whole minute, and the app itself, each time with messages on the way. All 650 have to arrive, and a new caller has to hear within seconds that something is down.

The workflow "Load test" runs only when somebody starts it. 50 callers hand in 5,000 messages at the same moment, `e2e/load_test.py` measures how fast they get their 202, and then counts in Postgres that none is missing.

| 1 January 2027, one GitHub machine with 4 cores for everything | |
|---|---|
| Accepted | 5,000 of 5,000, all of them in Postgres |
| Speed | 649 a second, from 50 callers |
| Answer time | half within 71 ms, 95% within 133 ms, 99% within 179 ms |
| Longest wait in the outbox | 380 ms. It was 2.6 seconds before the relay emptied the whole outbox in each round |

This is how fast it takes messages in. How fast they go out is set by the limits of the email, text and push companies.

No test sends a real email, text or push. That needs keys.

## What it promises, and what it doesn't

- As long as Postgres has it, an accepted notification ends as `SENT`, as `DLQ` where you can see it, or as `EXPIRED` if the caller said how long it is of use and an outage took longer. Losing Kafka or the app in the middle doesn't change that. Losing the Postgres disk does, so back it up. While Postgres is only away, the consumers wait for it, and a new caller gets a 503.
- A message that is being sent at the moment it expires may still arrive a few seconds late.
- A duplicate message from Kafka is not sent twice.
- It is **not** exactly-once. If a provider sends a message and we never hear the yes, because we died or the answer took over 10 seconds, the message is sent again. For email, Resend recognises the id and drops the second one. Twilio has nothing like that, so one person could get the same text twice.
- One SMS is one paid text: 160 characters, or 70 with emoji or special letters. Longer ones are refused.
- After a crash, Kafka waits 45 seconds before it gives the messages of a dead consumer to another one.
- Addresses and messages are deleted after 7 days, also the ones on the DLQ.
- The channel switches and breakers live in memory, so each copy of the app has its own.
- One Kafka broker and one Redis here. Surviving the loss of a broker needs three, and a second region needs MirrorMaker. [docs/scaling.md](docs/scaling.md) explains how; it isn't built.

What happens when each part is down, with the test that proves it, and how AI was used: [docs/interview.md](docs/interview.md).
