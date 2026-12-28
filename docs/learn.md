# Learning this project

Eight steps, about 40 minutes each. For every step: read the file, break it, then say the answer out loud without looking.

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

## 3. The claim
Read `NotificationRepository.claim` slowly. It is the most important query here.
Break it: send the same id to Kafka twice.
**Question:** The old code read the status and then sent. Why wasn't that enough?
**Answer:** Two consumers can both read PENDING before either writes SENT. One UPDATE with the old status in its WHERE does the check and the change in one step, and Postgres lets only one of them match.
**Then they ask:** And if that consumer dies? **Answer:** The claim runs out after 10 seconds and the next retry takes over.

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

## 7. The honest one
**Question:** Is it exactly-once?
**Answer:** No, and with an outside provider it can't be. If we die after Twilio sent the text and before we saved that, we can't know. It is at-least-once delivery with a claim that removes duplicates, and for email the provider removes the last ones by id.

## 8. Strangers
Read `Verifications` and `AdminKeyCheck`.
**Question:** Why does a visitor need a code before the first message?
**Answer:** Otherwise anybody could type a stranger's number and make me send texts to it, at my cost. The token that comes back works for one address and one day.
**Question:** Tell me about a bug your tests caught.
**Answer:** The admin key check was a servlet filter that compared the path itself. In one test the path was empty where the filter looked, so it let the call through without a key. Now Spring matches the path with the same rules it uses to pick the controller, so the two can't disagree.

## Quick ones
- **Why Kafka and not RabbitMQ?** RabbitMQ would do this job too, and has delayed retries through plugins or TTL queues. I wanted Kafka's log: messages stay after they are read, so I can replay them, and consumer groups scale by partition.
- **What is a rebalance?** Consumers join or leave a group and Kafka shares the partitions out again. A message in progress can be delivered a second time, and the claim catches it.
- **Why only the id in Kafka?** One place knows the truth. And no phone numbers or emails sit in Kafka's log for days.
- **Why three topics?** So a slow SMS provider can't hold up emails, and each can have its own number of consumers.
- **When is the offset committed?** After the listener returns, one message at a time. Never before the send.
