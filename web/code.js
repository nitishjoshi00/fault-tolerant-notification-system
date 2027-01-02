/* Made by e2e/snippets.py from the real files. Don't edit it here. */
window.Gate = window.Gate || {};
window.Gate.CODE = {
 "door": {
  "title": "The front door",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/controller/NotificationController.java",
  "from": 53,
  "to": 79,
  "code": "/** 202 Accepted: \"we have it\", not \"it has arrived\". */\n@PostMapping\npublic ResponseEntity<NotificationView> create(@Valid @RequestBody NotificationRequest request,\n        @RequestHeader(name = \"Idempotency-Key\", required = false) String key,\n        @RequestHeader(name = \"X-Recipient-Token\", required = false) String token) {\n    if (key != null && (key.isBlank() || key.length() > 80)) {\n        throw new IllegalArgumentException(\"The Idempotency-Key must have 1 to 80 characters\");\n    }\n    Optional<Notification> earlier = service.findEarlier(key, request);\n    if (earlier.isPresent()) {\n        return accepted(earlier.get());\n    }\n    String problem = recipientRules.problem(request.channel(), request.recipient());\n    if (problem != null) {\n        throw new IllegalArgumentException(problem);\n    }\n    bounces.check(request.channel(), request.recipient());\n    service.check(request);\n    verifications.require(request.channel(), request.recipient(), token);\n    usageLimits.check(request.channel(), request.recipient());\n    try {\n        return accepted(service.accept(request, key));\n    } catch (DataIntegrityViolationException e) {\n        // The same key arrived twice at the same moment and the other one won. Answer with that one.\n        return accepted(service.findEarlier(key, request).orElseThrow(() -> e));\n    }\n}",
  "notes": [
   [
    1,
    "Spring turns the JSON into a NotificationRequest and checks it before this method starts."
   ],
   [
    8,
    "Seen this key before? Then the answer is the first message again, and nothing new is made."
   ],
   [
    12,
    "An address that can never work is refused here, before it costs anything."
   ],
   [
    18,
    "Only somebody who typed the code from that inbox may write to it."
   ],
   [
    21,
    "Saved. The caller gets 202, which means \"we have it\" and not \"it has arrived\"."
   ]
  ]
 },
 "save": {
  "title": "One transaction, two rows",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/NotificationService.java",
  "from": 118,
  "to": 127,
  "code": "/** The row and its ticket, always together. A mailing calls this once for each receiver, all in one transaction. */\n@Transactional\npublic Notification save(Notification.NotificationBuilder message) {\n    Instant now = Instant.now();\n    // Flush now: the outbox row points at this one, so Postgres has to know it first.\n    Notification saved = notifications.saveAndFlush(message.id(UUID.randomUUID()).status(NotificationStatus.PENDING)\n            .createdAt(now).updatedAt(now).build());\n    writeTicket(saved.getId(), saved.getChannel());\n    return saved;\n}",
  "notes": [
   [
    1,
    "Both rows are saved or neither is."
   ],
   [
    5,
    "The message itself. PENDING means that nobody has it in hand yet."
   ],
   [
    7,
    "The ticket in the outbox table. It says: Kafka still has to hear about this one."
   ]
  ]
 },
 "relay": {
  "title": "From the outbox to Kafka",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/kafka/OutboxRelay.java",
  "from": 48,
  "to": 66,
  "code": "/** Returns how many tickets Kafka has confirmed. */\nprivate int publishBatch() {\n    List<OutboxMessage> batch = outbox.lockNextBatch(BATCH);\n    if (batch.isEmpty()) {\n        return 0;\n    }\n    try {\n        CompletableFuture<?>[] confirmations = batch.stream().map(producer::send).toArray(CompletableFuture[]::new);\n        CompletableFuture.allOf(confirmations).get(5, TimeUnit.SECONDS);\n    } catch (InterruptedException e) {\n        Thread.currentThread().interrupt();\n        return 0;\n    } catch (Exception e) {\n        log.warn(\"Kafka did not confirm {} tickets, they stay in the outbox: {}\", batch.size(), e.toString());\n        return 0;\n    }\n    outbox.markPublished(batch.stream().map(OutboxMessage::getId).toList());\n    return batch.size();\n}",
  "notes": [
   [
    1,
    "Runs every 200 milliseconds, and again at once as long as a whole batch comes back."
   ],
   [
    2,
    "Two copies of the app can run this at the same time. SKIP LOCKED gives them different tickets."
   ],
   [
    8,
    "Waits until Kafka says that it has them."
   ],
   [
    13,
    "Kafka is down? Then nothing is lost, and the next round tries again."
   ],
   [
    16,
    "Crossed off only after Kafka has confirmed."
   ]
  ]
 },
 "belts": {
  "title": "One listener for each belt",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/kafka/NotificationConsumer.java",
  "from": 21,
  "to": 29,
  "code": "@WithRetries\n@KafkaListener(topics = Topics.EMAIL, groupId = \"email-senders\", concurrency = \"${app.kafka.partitions}\")\npublic void email(String message) {\n    orWait(() -> deliveryService.deliver(UUID.fromString(message)));\n}\n\n@WithRetries\n@KafkaListener(topics = Topics.SMS, groupId = \"sms-senders\", concurrency = \"${app.kafka.partitions}\")\npublic void sms(String message) {",
  "notes": [
   [
    1,
    "Emails have a topic and consumers of their own. Three consumers, because the topic has three partitions."
   ],
   [
    3,
    "Only the id was on the belt. The rest is read from PostgreSQL."
   ],
   [
    7,
    "When texts are slow, only this one waits."
   ]
  ]
 },
 "bucket": {
  "title": "The token bucket, inside Redis",
  "file": "src/main/resources/redis/token-bucket.lua",
  "from": 7,
  "to": 22,
  "code": "local rate, burst = tonumber(ARGV[1]), tonumber(ARGV[2])\nlocal time = redis.call('TIME')\nlocal now = time[1] * 1000 + math.floor(time[2] / 1000)\n\nlocal bucket = redis.call('HMGET', KEYS[1], 'tokens', 'at')\nlocal tokens = tonumber(bucket[1]) or burst\nlocal at = tonumber(bucket[2]) or now\ntokens = math.min(burst, tokens + math.max(0, now - at) * rate / 1000) - 1\n\nredis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', now)\n-- Forget the bucket once it would be full again anyway.\nredis.call('PEXPIRE', KEYS[1], math.ceil((burst - tokens) * 1000 / rate) + 1000)\nif tokens >= 0 then\n    return 0\nend\nreturn math.ceil(-tokens * 1000 / rate)",
  "notes": [
   [
    0,
    "Texts: one a second, five in a burst. Email and push may go faster."
   ],
   [
    1,
    "The clock of Redis, so every copy of the app agrees what time it is."
   ],
   [
    7,
    "Fill up for the time that has passed, then take one."
   ],
   [
    13,
    "Go now."
   ],
   [
    15,
    "Or wait this many milliseconds. Your place in the line is safe."
   ]
  ]
 },
 "claim": {
  "title": "Only one may send it",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/repository/NotificationRepository.java",
  "from": 22,
  "to": 40,
  "code": "/**\n * Returns 1 if this consumer may send the notification, 0 if it is finished or somebody else has it.\n *\n * @param claim a new id for every try, so that markFailed can tell whose claim it gives back\n */\n@Transactional\n@Modifying(clearAutomatically = true)\n@Query(nativeQuery = true, value = \"\"\"\n        update notifications\n           set status = 'PROCESSING',\n               claimed_by = :claim,\n               locked_until = now() + make_interval(secs => :claimSeconds),\n               updated_at = now()\n         where id = :id\n           and (status in ('PENDING', 'RETRYING')\n                or (status = 'PROCESSING' and locked_until < now()))\n           and (expires_at is null or expires_at > now())\n        \"\"\")\nint claim(UUID id, UUID claim, int claimSeconds);",
  "notes": [
   [
    9,
    "Whoever changes the row first has it."
   ],
   [
    10,
    "With a name on it. A consumer that comes back too late can't give away the claim of the next one."
   ],
   [
    11,
    "The claim lasts 13 seconds. If its owner dies, somebody else may take it after that."
   ],
   [
    14,
    "The second consumer finds PROCESSING here, so its update changes 0 rows and it stops."
   ],
   [
    18,
    "1 means mine, 0 means somebody else's."
   ]
  ]
 },
 "deliver": {
  "title": "What a consumer does with a message",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/DeliveryService.java",
  "from": 42,
  "to": 75,
  "code": "/** Throws when the send failed. Spring Kafka sees the exception and moves the message to a retry topic. */\npublic void deliver(UUID id) {\n    Notification notification = notifications.findById(id)\n            .orElseThrow(() -> new IllegalArgumentException(\"No notification with id \" + id));\n    if (isFinished(notification.getStatus())) {\n        log.info(\"Notification {} is already {}, skipping the duplicate\", id, notification.getStatus());\n        return;\n    }\n    // Before the claim, because a claim runs out and the line for a slot can be long.\n    rateLimiter.waitForTurn(notification.getChannel());\n    if (ledger.expired(notification)) {\n        log.info(\"Notification {} is too late to be of use, not sending it\", id);\n        return;\n    }\n    UUID claim = UUID.randomUUID();\n    if (notifications.claim(id, claim, claimSeconds) == 0) {\n        finishedOrBusy(id);\n        return;\n    }\n    long start = System.nanoTime();\n    String receipt;\n    try {\n        receivers.checkStillYes(notification);\n        receipt = router.route(notification);\n    } catch (RuntimeException e) {\n        ledger.failed(notification, claim, e, millisSince(start));\n        if (e instanceof AddressGoneException) {\n            bounces.gone(notification, e.getMessage());\n        }\n        throw e;\n    }\n    // Outside the try: if only this write fails, the message did go out and must not be logged as a failed send.\n    ledger.sent(notification, receipt, millisSince(start));\n}",
  "notes": [
   [
    4,
    "Kafka may hand out a message twice. A finished one is skipped."
   ],
   [
    9,
    "Waits for a free slot. That isn't a failure and uses up no try."
   ],
   [
    10,
    "Is it still of use? \"Your gate has changed\" helps nobody once the plane is gone."
   ],
   [
    15,
    "Takes it, or finds out that somebody else has."
   ],
   [
    22,
    "The last look: has this person said stop while the message was waiting?"
   ],
   [
    23,
    "Now it goes to the email, text or push company."
   ],
   [
    29,
    "The exception tells Kafka to put the message on a retry topic."
   ],
   [
    32,
    "Written down after the company said yes. If the app dies right before this line, the message goes out twice."
   ]
  ]
 },
 "breaker": {
  "title": "When to stop calling",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/Breakers.java",
  "from": 19,
  "to": 27,
  "code": "private final CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()\n        .slidingWindowSize(20)\n        .minimumNumberOfCalls(10)\n        .failureRateThreshold(50)\n        .waitDurationInOpenState(Duration.ofSeconds(5))\n        .permittedNumberOfCallsInHalfOpenState(2)\n        // A wrong address is the message's fault, the provider is fine.\n        .ignoreExceptions(PermanentDeliveryException.class)\n        .build());",
  "notes": [
   [
    1,
    "Looks at the last 20 calls,"
   ],
   [
    2,
    "but says nothing before it has seen 10."
   ],
   [
    3,
    "Half of them failed? Then the breaker opens."
   ],
   [
    4,
    "Nobody calls that company for 5 seconds."
   ],
   [
    5,
    "Then two messages go ahead and test the line."
   ],
   [
    7,
    "A wrong address doesn't count. That's not the company's fault."
   ]
  ]
 },
 "retry": {
  "title": "Four tries, and then the cage",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/kafka/WithRetries.java",
  "from": 22,
  "to": 31,
  "code": "@RetryableTopic(\n        attempts = \"${app.retry.attempts}\",\n        backOff = @BackOff(delayString = \"${app.retry.first-wait-ms}\", multiplier = 2),\n        exclude = {PermanentDeliveryException.class, IllegalArgumentException.class},\n        numPartitions = \"${app.kafka.partitions}\",\n        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,\n        retryTopicSuffix = \"-retry\",\n        dltTopicSuffix = \"-dlq\",\n        kafkaTemplate = \"kafkaTemplate\")\npublic @interface WithRetries {",
  "notes": [
   [
    1,
    "Four in all."
   ],
   [
    2,
    "Waits 2 seconds, then 4, then 8. A company that has just come back isn't hit by everybody at once."
   ],
   [
    3,
    "Some failures can't be fixed by waiting. Those go straight to the dead letter queue."
   ],
   [
    6,
    "The message waits on a topic of its own, so the ones behind it carry on."
   ],
   [
    7,
    "The last stop."
   ]
  ]
 },
 "dead": {
  "title": "Given up, and written down",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/DeliveryLedger.java",
  "from": 63,
  "to": 74,
  "code": "/** Returns the notification if this call moved it to the DLQ, so that somebody can be told. */\n@Transactional\npublic Optional<Notification> dead(UUID id) {\n    if (notifications.markDead(id) == 0) {\n        return Optional.empty(); // it was sent after all, or it is on the DLQ already\n    }\n    Notification n = notifications.findById(id).orElseThrow();\n    audit.save(AuditEntry.builder().action(\"MOVED_TO_DLQ\").notificationId(id).detail(n.getLastError())\n            .createdAt(Instant.now()).build());\n    metrics.counter(\"notifications.dlq\", \"channel\", n.getChannel().name()).increment();\n    return Optional.of(n);\n}",
  "notes": [
   [
    3,
    "A late copy of a message that did arrive changes nothing here."
   ],
   [
    7,
    "What happened, when and why."
   ],
   [
    9,
    "The number that a dashboard or an alarm would watch."
   ],
   [
    10,
    "The caller now sends me the alert."
   ]
  ]
 },
 "again": {
  "title": "Again, but only where it failed",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/NotificationService.java",
  "from": 140,
  "to": 144,
  "code": "/** For the sender: tries again for the people who didn't get it, and leaves everybody else in peace. */\n@Transactional\npublic int requeueMailing(UUID mailingId) {\n    return (int) notifications.findDeadOfMailing(mailingId).stream().filter(this::requeue).count();\n}",
  "notes": [
   [
    2,
    "One tap by the sender, or an admin call for a whole channel."
   ],
   [
    3,
    "Only the ones that got stuck, and only people who still want them. Everybody else is left in peace."
   ]
  ]
 },
 "mailing": {
  "title": "One message, many tickets",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/Mailings.java",
  "from": 81,
  "to": 90,
  "code": "Mailing saved = mailings.saveAndFlush(Mailing.builder().id(UUID.randomUUID()).accountId(account.getId())\n        .subject(request.subject()).content(request.content()).requestKey(key).requestHash(hash(request))\n        .createdAt(Instant.now()).build());\nfor (Receiver r : to) {\n    service.save(Notification.builder().mailingId(saved.getId()).receiverId(r.getId())\n            .recipient(r.getAddress()).channel(r.getChannel())\n            .subject(subjectFor(account, request)).content(contentFor(r, account, request))\n            .simulated(account.isDemo()));\n}\nreturn saved;",
  "notes": [
   [
    1,
    "Unique together with the account. A second tap on Send finds this row and stops."
   ],
   [
    3,
    "Everybody gets a row, a ticket and retries of their own,"
   ],
   [
    4,
    "so one wrong address can't hold up the others."
   ],
   [
    6,
    "Each with a stop link that works for this one person."
   ],
   [
    7,
    "From a demo account everything happens except the very last step."
   ]
  ]
 },
 "yes": {
  "title": "Asked again at the last moment",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/Receivers.java",
  "from": 128,
  "to": 136,
  "code": "public void checkStillYes(Notification n) {\n    if (n.getReceiverId() == null) {\n        return; // not from an account's list\n    }\n    Answer now = receivers.findById(n.getReceiverId()).map(Receiver::getAnswer).orElse(Answer.NO);\n    if (now != Answer.YES) {\n        throw new PermanentDeliveryException(now == Answer.BOUNCED ? \"This address doesn't work any more\" : \"They said stop\");\n    }\n}",
  "notes": [
   [
    4,
    "Read from the database now, not when the message was written."
   ],
   [
    6,
    "They said stop while it was waiting, so it doesn't go."
   ]
  ]
 },
 "answer": {
  "title": "Looking is not agreeing",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/controller/InvitationController.java",
  "from": 46,
  "to": 54,
  "code": "@GetMapping\npublic Invitation look(@PathVariable String invite) {\n    return view(receivers.invited(invite));\n}\n\n@PostMapping\npublic Invitation answer(@PathVariable String invite, @Valid @RequestBody Reply reply) {\n    return view(receivers.answer(invite, reply.yes(), reply.subscription()));\n}",
  "notes": [
   [
    0,
    "Opening the link changes nothing. Mail programs open every link to check it for viruses,"
   ],
   [
    5,
    "so the answer has its own request, and only a button makes it."
   ]
  ]
 },
 "draft": {
  "title": "The writer is checked",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/service/Drafts.java",
  "from": 42,
  "to": 54,
  "code": "/** A demo account always gets the plain rules, because anybody can open one and each real draft costs money. */\npublic Suggestion suggest(Account account, String wish) {\n    limits.checkDraft(account.getId());\n    DraftWriter.Draft draft = (account.isDemo() ? rules : writer).write(wish);\n    return new Suggestion(draft.channel(), draft.subject(), draft.text(), added(wish, draft.text()));\n}\n\nstatic List<String> added(String wish, String text) {\n    Set<String> said = facts(wish).map(fact -> fact.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());\n    return facts(text).filter(fact -> !said.contains(fact.toLowerCase(Locale.ROOT))).distinct().toList();\n}\n\nprivate static Stream<String> facts(String text) {",
  "notes": [
   [
    2,
    "A cap for each person and one for the whole month."
   ],
   [
    3,
    "It gets the wish and nothing else. No names, no addresses."
   ],
   [
    4,
    "Every time, date, number and link that you didn't type yourself is marked on the page."
   ]
  ]
 },
 "cookie": {
  "title": "Staying logged in",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/controller/LoginController.java",
  "from": 90,
  "to": 94,
  "code": "/** HttpOnly: no script can read it, not even ours. SameSite=Strict: no other site can make the browser send it. */\nprivate static String cookie(String token, Duration life, HttpServletRequest http) {\n    return ResponseCookie.from(AccountCheck.COOKIE, token).httpOnly(true).secure(http.isSecure()).sameSite(\"Strict\")\n            .path(\"/\").maxAge(life).build().toString();\n}",
  "notes": [
   [
    2,
    "No script on the page can read it. No other website can use it."
   ],
   [
    3,
    "Seven days. The token is random, and Redis only keeps its hash."
   ]
  ]
 },
 "hook": {
  "title": "Is it really them?",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/provider/HookSignatures.java",
  "from": 27,
  "to": 42,
  "code": "public static boolean fromResend(String secret, String id, String timestamp, String signatures, byte[] body, Instant now) {\n    if (secret.isBlank() || id == null || timestamp == null || signatures == null) {\n        return false;\n    }\n    try {\n        // An old call that somebody recorded has a good signature too, so its age counts.\n        if (Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), now).abs().compareTo(MAX_AGE) > 0) {\n            return false;\n        }\n        byte[] key = Base64.getDecoder().decode(secret.substring(secret.indexOf('_') + 1));\n        String expected = \"v1,\" + sign(\"HmacSHA256\", key, (id + \".\" + timestamp + \".\").getBytes(StandardCharsets.UTF_8), body);\n        return Arrays.stream(signatures.split(\" \")).anyMatch(one -> same(expected, one));\n    } catch (IllegalArgumentException e) {\n        return false; // a timestamp that isn't a number, or a secret that isn't base64\n    }\n}",
  "notes": [
   [
    1,
    "No secret configured means that nobody is believed."
   ],
   [
    6,
    "A recorded call has a good signature too, so old ones are refused."
   ],
   [
    10,
    "Do the same sum with the secret that only Resend and we know,"
   ],
   [
    11,
    "and compare."
   ]
  ]
 },
 "rescue": {
  "title": "Looking for the lost ones",
  "file": "src/main/java/com/nitishjoshi/notificationsystem/repository/NotificationRepository.java",
  "from": 126,
  "to": 138,
  "code": "/**\n * Unfinished, untouched for a while, and with no ticket waiting in the outbox. A long line at a slow provider\n * looks the same, which does no harm: the extra ticket finds the message already sent and is dropped.\n */\n@Query(nativeQuery = true, value = \"\"\"\n        select * from notifications n\n         where status in ('PENDING', 'PROCESSING', 'RETRYING')\n           and updated_at < now() - make_interval(mins => :minutes)\n           and not exists (select 1 from outbox o where o.notification_id = n.id and o.published_at is null)\n         order by updated_at limit :max\n           for update of n skip locked\n        \"\"\")\nList<Notification> lockStuck(int minutes, int max);",
  "notes": [
   [
    6,
    "Not finished,"
   ],
   [
    7,
    "no progress for half an hour,"
   ],
   [
    8,
    "and no ticket waiting. Then it gets a new one."
   ],
   [
    10,
    "Two copies of the app never pick the same row."
   ]
  ]
 }
};
