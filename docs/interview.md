# Interview notes: the Kafka project

To practise, open this file with an AI and say: "Ask me one question from docs/interview.md, wait for my answer, and mark it out of 10." The steps behind the answers are in [learn.md](learn.md).

## The whole thing in one minute

"An API takes a notification, saves it in Postgres together with a ticket, and answers 202. A small loop hands the ticket to Kafka and repeats that until Kafka confirms it. There is one topic for email, one for texts and one for push, so a slow text company can't hold up emails. A consumer waits for its turn, claims the message with one UPDATE, sends it, and writes down what happened. If the sending fails, the message waits 2, 4 and 8 seconds in retry topics, and then it goes to a dead letter queue where a person can see it and send it again. The one promise is that an accepted message never disappears without a word."

## What happens when something is down

Every line has its proof next to it. A line without one is a guess, and I say so.

| What goes down | What the caller sees | Why no message is lost | Proof |
|---|---|---|---|
| Kafka | 202, as always | The ticket waits in the `outbox` table. `OutboxRelay` tries again until Kafka confirms it | `kill_test.py` sends 100 messages while Kafka is dead |
| The app itself | A broken connection, so they ask again | Rows and tickets are in Postgres. Kafka only moves on after a message is finished, so it hands the open ones out again | `kill_test.py` kills the app with messages on the way |
| One consumer, in the middle of sending | Nothing | Its claim runs out after 13 seconds and the next consumer takes over | `aConsumerThatDiesWhileSendingIsReplaced` |
| A consumer hangs and comes back late | Nothing | Every claim has an id, and you can only give back your own | `aConsumerThatComesBackTooLateCannotGiveAwayTheClaimOfTheNextOne` |
| Postgres | 503 within a few seconds | The consumers keep the message in their hand and ask every 2 seconds until Postgres is back. No try is used up | `kill_test.py` takes Postgres away for a minute |
| Redis | 503 for new messages, because nobody can count the spending caps | Messages on the way go out without a speed limit for a while | `kill_test.py` |
| The email or text company | 202, then `RETRYING`, then `DLQ` | Four tries, a circuit breaker that stops calling a dead company, and a button that sends everything again | `channelThatKeepsFailingIsTriedFourTimesThenSentToTheDlqAndCanBePutBack` |
| Kafka confirms a ticket and then loses its disk | Nothing | `Rescuer` looks for messages without progress for 30 minutes and writes a new ticket | `aMessageWhoseTicketGotLostIsFoundAndSent` |
| The caller gets no answer and asks again | The same notification | `Idempotency-Key` | `sameRequestSentTwiceBecomesOneNotification` |
| The Postgres disk dies | Errors | **Not covered.** Everything since the last backup is gone. It needs a second Postgres that gets every change | [scaling.md](scaling.md) |
| We die between the yes of the text company and our note of it | Nothing | **Not covered for texts.** The person may get it twice. For email the company drops the second one by its id | learn.md, step 7 |

**Why do a dead Postgres and a dead email company get different treatment?** If the email company fails, one message has a problem and the others should go on, so it steps aside into a retry topic. If Postgres is away, every message fails and none of them did anything wrong, so stepping aside would only push good messages to the dead letter queue. Then the whole line waits. In Spring Kafka these are called non-blocking and blocking retries. See `WithRetries` and `DatabaseAway`.

## How does it scale?

Begin with numbers, and say which ones are measured and which ones are assumed.

**In:** measured, 649 messages a second on one machine with 4 cores that also ran Kafka, Postgres and the 50 callers.

**Out:** set by me, to stay under the limits of the companies: 5 emails, 1 text and 20 push messages a second. That is 18,000 emails an hour.

**A million a day** is 12 a second on average. If a rush is ten times that, it is 120 a second.

1. Taking them in is fine, 120 is far below 649.
2. The contract with the email company is the first wall. No code helps there.
3. Then the consumers. If one sending takes 0.2 seconds (assumed), one consumer sends 5 a second. 120 a second needs 24 consumers, and that needs 24 partitions, because a partition has one consumer in a group. Today there are 3.
4. Then Postgres. One message is six writes: the row, the ticket, the ticket marked as sent, the claim, the result, the log of the try. 120 a second makes 720 writes, and one Postgres can do that. I would measure again at ten times as many.
5. A million rows a day, kept for 7 days, is 7 million rows. Deleting them one by one gets slow, so I would cut the table into one piece for each day and throw away whole pieces.

**What if two copies of the app run?** The speed limit still holds, because the bucket is in Redis. Two relays never take the same tickets, because of `FOR UPDATE SKIP LOCKED`. The weak spot is that the circuit breakers and the channel switches live in memory, so each copy has its own.

**What do you put an alarm on?** The age of the oldest ticket in the outbox. A thousand tickets that leave within a second are fine, one that has waited for a minute isn't.

## How I worked with AI on this

**Who wrote what.** I typed version 1 myself in June and July 2026: producer, consumer, retries, dead letter queue (commits `ef8422b` to `ee7ecc7`). An AI explained things and marked my answers, and my rule was that no line goes in that I can't explain. Then I had a list of what I would build next: an outbox, retries that don't block, real email and text companies, tests on every push. In December an AI agent wrote most of that from my list. I decided what it should do, what it must not touch, and when it was good enough.

**How I give instructions.** Three things, and then it knows when it is finished:

- What I want, as separate jobs: audit and refactor, a security audit, performance, automated tests.
- What has to stay as it is: the front end, unless something in it is broken.
- How we will know: the tests run, and I can see it work on my own computer.

And one rule that always holds: never change, drop or skip something I asked for without telling me. If you are stuck, ask.

**How I check what comes back.**

1. I ask for a proof and not for an opinion. "Is it reliable?" always gets a yes. "Kill Postgres for a minute and count" gets a number.
2. The test has to fail without the fix. Otherwise it tests nothing. For Postgres I ran the same test twice: with the fix all 200 messages arrived, without it 41 of them were on the dead letter queue.
3. I look for the sentence in the docs that no test backs up.
4. Before and after are measured in the same way.

**Three times the AI was wrong, and how it came out.**

| What looked right | What was wrong | How it came out |
|---|---|---|
| A rate limiter, with all tests green | Waiting for a turn counted as a failed try. 25 of 200 healthy texts ended on the dead letter queue | Sending 200 at once to a company that worked fine |
| A review of the whole project, finished and merged | Nobody had tried Postgres. With 4 minutes without it, 13 of 300 good messages were on the dead letter queue with zero tries, and a new caller waited 30 seconds for a 500. A comment in the code promised a 503 | Writing the table above. One line had no proof to put next to it |
| The fix for that, by listing the two exceptions of Spring | In the first moment a broken connection arrives as a third one, so the caller still got a 500 | The new test. Now one method looks at what the database driver said, see `DatabaseAwayException` |

**What I don't give to an AI:** keys and passwords, data of real people, code of my employer, and the decision to go live.

**When do you write it yourself?** When I want to learn it, and when it is so small that explaining takes longer. I let the AI write when I can check the result faster than I could write it.

## Questions to practise

1. Draw the way of one message, and say at every arrow what happens if it breaks there.
2. Why is saving to Postgres and then sending to Kafka not enough?
3. Two consumers get the same message. Walk me through the UPDATE that decides who sends it.
4. Postgres is away for four minutes. What do the callers see, and what do the consumers do?
5. Is it exactly once? Why not?
6. Ten times as many messages. What breaks first?
7. An AI wrote this class. How do you know that it is right?
8. Tell me about a time when the AI was wrong.
9. How would you find out why a message arrived twice?
10. What would you build next, and why that first?

What companies look at when AI is allowed in the interview: [Google and Meta](https://www.aced.io/blog/google-ai-coding-interview) let you work in existing code and watch how you ask, how you check the answer, and whether you understand it yourself.
