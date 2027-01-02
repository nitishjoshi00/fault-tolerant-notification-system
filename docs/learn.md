# Learning this project

Twelve steps, about 40 minutes each. For every step: read the file, break it, then say the answer out loud without looking.

## 1. The trip of one message
Read `NotificationController`, then `NotificationConsumer`.
Do: run it, send one, find it with `GET /notifications/{id}`.
**Question:** Why does the API answer 202 and not 200?
**Answer:** 202 means "I have it and will deal with it". At that moment nothing has been sent yet, so 200 would promise too much.

## 2. The outbox
Read `NotificationService.accept` and `OutboxRelay`.
Break it: `docker stop kafka`, send three, look at the `outbox` table, `docker start kafka`.
**Question:** What was wrong with saving to Postgres and then sending to Kafka?
**Answer:** The app can die between the two. The row says PENDING, Kafka never hears about it, and nobody notices. Now the row and the ticket are saved in one transaction, and a separate loop sends the ticket until Kafka confirms it.
**Then they ask:** And if Kafka confirms it and then loses its disk? **Answer:** Postgres still has the row. `Rescuer` looks every minute for messages without progress for 30 minutes and writes them a new ticket. If the old one turns up too, the claim drops the second.

## 3. The claim
Read `NotificationRepository.claim` slowly. It is the most important query here.
Break it: send the same id to Kafka twice.
**Question:** The old code read the status and then sent. Why wasn't that enough?
**Answer:** Two consumers can both read PENDING before either writes SENT. One UPDATE with the old status in its WHERE does the check and the change in one step, and Postgres lets only one of them match.
**Then they ask:** And if that consumer dies? **Answer:** The claim runs out after 13 seconds and another consumer takes over. It is 13 because a provider may take 12 and all the retry waits together are 14. `AppSettings` refuses to start with a number outside that.

## 4. Retries and the DLQ
Read `WithRetries`.
Break it: switch EMAIL off, send five, watch them for 14 seconds.
**Question:** What changed from your first version, where the consumer waited 2, 4 and 8 seconds itself?
**Answer:** That blocked the partition: one bad address held up everybody behind it. Now a failed message waits in its own retry topic and the main one keeps moving. The price is order: a later message can overtake an earlier one. For notifications that is fine.

## 5. Which failures to retry
Read `ProviderHttp.failure`.
**Question:** Which errors do you retry?
**Answer:** The ones that time can fix: timeouts, 429, 5xx. A wrong address stays wrong, so it goes straight to the DLQ after one try. A wrong API key is my fault and not the message's, so I keep those.

## 6. Breaker, rate limit, caps
Read `Breakers`, `token-bucket.lua`, `RateLimiter`, `UsageLimits`.
**Question:** Redis goes down. What happens?
**Answer:** The rate limiter lets messages through, because sending a bit fast beats sending nothing. The caps refuse, because without a counter one person could run up a bill.
**Question:** Why a Lua script? **Answer:** Reading the tokens and taking one must be one step, or two consumers take the same token.
**Question:** Tell me about a bug you found in your own design.
**Answer:** My rate limiter put healthy messages on the DLQ. A message that waited more than 3 seconds for a slot counted as failed, and after four of those it was dead. I sent 200 texts at once to a provider that worked fine, and 25 ended up there. Now each message takes a number, like at a deli counter, and waiting is never a failure. The same 200 all arrive.
**Then they ask:** Why wait before the claim and not after? **Answer:** The claim runs out after 13 seconds and the line can be longer than that.

## 7. The honest one
**Question:** Is it exactly-once?
**Answer:** No, and with an outside provider it can't be. If we die after Twilio sent the text and before we saved that, we can't know. It is at-least-once delivery with a claim that removes duplicates, and for email the provider removes the last ones by id.

**Then they ask:** What do you do when Twilio answers 200 but the body is broken? **Answer:** It said yes, so the text is on its way and I mark it as sent. My first version tried to read the id, failed, and sent the text again.

## 8. Strangers
Read `Verifications` and `AdminKeyCheck`.
**Question:** Why does a visitor need a code before the first message?
**Answer:** Otherwise anybody could type a stranger's number and make me send texts to it, at my cost. The token that comes back works for one address and one day.
**Question:** Tell me about a bug your tests caught.
**Answer:** The admin key check was a servlet filter that compared the path itself. In one test the path was empty where the filter looked, so it let the call through without a key. Now Spring matches the path with the same rules it uses to pick the controller, so the two can't disagree.

## 9. What the caller can get wrong
Read `NotificationService.findEarlier` and `SmsText`.
Break it: send two different messages with the same `Idempotency-Key`.
**Question:** What is the key for, and what if it comes back with a different message?
**Answer:** A caller that got no answer can safely ask again: same key, same message, one notification. A different message under an old key is the caller's mistake, so it gets a 422. Before, it got "accepted" and the message was dropped without a word.
**Question:** Why do you refuse long texts?
**Answer:** A text of 1000 characters is billed as up to 15. My cap counted it as one, so the cap didn't protect the bill.

## 10. Who may write to whom
Read `Receivers.add`, `Receivers.answer` and `Receivers.checkStillYes`.
Break it: add somebody, say yes, switch EMAIL off, send, press stop, switch EMAIL on.
**Question:** Somebody says stop while a message to them is waiting. What happens?
**Answer:** It isn't sent. The yes is read from the database again right before the message leaves, not only when it was accepted. It ends on the DLQ with "They said stop".
**Then they ask:** Why does the invitation link not say yes by itself? **Answer:** Mail programs open every link to look for viruses. So opening it only shows the question, and a button sends the answer.
**Then they ask:** Why can't the sender see the link? **Answer:** They could press yes for somebody else.

## 11. One message to fifty people
Read `Mailings.send`, `NotificationService.requeueMailing` and `HookSignatures`.
**Question:** One of fifty addresses is wrong. What happens to the other 49?
**Answer:** Nothing. Each person has a row, a ticket and retries of their own. The sender sees 49 sent and one failed with the reason, and "again" only touches that one.
**Question:** Twilio said yes, and an hour later the text turns out never to have arrived. How do you know?
**Answer:** Twilio calls my webhook. I check the signature, because anybody could call that address, set the message to BOUNCED, and send nothing more to a number that doesn't exist.
**Question:** You let an AI write to people?
**Answer:** It writes a draft and can't send. It never sees names or addresses. Every time, date, number and link that the person didn't type is marked, and a plain regular expression does that check, not another AI.

## 12. What a review of my own code found
Read `NotificationRepository.markFailed`, `OutboxRelay.publishWaiting`, `V7__claim_owner_and_outbox_index.sql` and `Gauges`.
Break it: take the line `claimed_by = :claim` out of `markFailed` and run the tests.
**Question:** Tell me about a bug that only happens when two things go wrong at once.
**Answer:** A consumer claims a message, and then it hangs for longer than its 13 seconds, for example because Java is cleaning up its memory. A second consumer takes over and starts sending. Then the first one wakes up and reports "failed", and that used to release the claim of the second. A third consumer could send the same text again. Now every claim has an id, and you can only give back your own. The general name for that is a fencing token.
**Question:** How do you find a slow query before your users do?
**Answer:** The cleanup every night deletes old messages, and their tickets in the outbox go with them. Postgres doesn't make an index for a foreign key by itself, so for each deleted message it read the whole outbox. With 200,000 rows, deleting 2,000 took 16 seconds. With an index it takes 16 milliseconds. A test now asks Postgres for every foreign key without an index.
**Question:** Where was the bottleneck?
**Answer:** In the outbox. The API accepted up to 525 messages a second, and the relay moved 100 tickets in each round of 200 milliseconds, so less than 500. In a rush the tickets waited there for seconds. Now it goes on until the outbox is empty.
**Then they ask:** Why is `publishBatch` not `@Transactional`? **Answer:** Spring puts a proxy around the class, and the annotation only works for calls that come through it. A method that calls another one in the same class goes around the proxy. So I use `TransactionOperations` and say where the transaction begins and ends.
**Question:** What would you put an alarm on?
**Answer:** The age of the oldest ticket in the outbox. A thousand waiting tickets can be fine if they leave within a second. One that has waited for a minute means that Kafka or the relay is in trouble.
**Question:** Did you find a security problem?
**Answer:** The metrics were meant to be private. The proxy refused `/actuator/*`, but it let `/actuator;x/prometheus` through, and Spring ignores what comes after a semicolon. Two programs read the same address in two ways. Now the metrics have a port of their own that isn't open to the outside at all.

**Question:** Postgres is away for a few minutes. What happens to the messages that are on their way?
**Answer:** The consumers keep them and ask every two seconds until Postgres is back. Before, each of them used up its four tries against a dead database and ended on the DLQ, although no provider had done anything wrong. One message with a problem steps aside, but a problem of everybody makes the whole line wait.
**Then they ask:** How do you tell the two apart? **Answer:** By what the database driver says inside of the exception. Spring turns the same broken connection into different exceptions, depending on the moment. Read `DatabaseAwayException.isReasonOf`.

## Quick ones
- **Why Kafka and not RabbitMQ?** RabbitMQ would do this job too, and has delayed retries through plugins or TTL queues. I wanted Kafka's log: messages stay after they are read, so I can replay them, and consumer groups scale by partition.
- **What is a rebalance?** Consumers join or leave a group and Kafka shares the partitions out again. A message in progress can be delivered a second time, and the claim catches it.
- **Why only the id in Kafka?** One place knows the truth. And no phone numbers or emails sit in Kafka's log for days.
- **Why three topics?** So a slow SMS provider can't hold up emails, and each can have its own number of consumers.
- **When is the offset committed?** After the listener returns, one message at a time. Never before the send.
