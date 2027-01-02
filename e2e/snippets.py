"""Cuts the code that the page shows out of the real files, so that the two can't drift apart.

    python3 e2e/snippets.py           writes web/code.js
    python3 e2e/snippets.py --check   fails if web/code.js is not what the files say (runs on GitHub)
"""
import json
import pathlib
import sys
import textwrap

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA = "src/main/java/com/nitishjoshi/notificationsystem/"

# name: (file, first line contains, last line contains, title, notes). Each note sits next to the line that contains its key.
SNIPPETS = {
    "door": (JAVA + "controller/NotificationController.java", "/** 202 Accepted", "^    }", "The front door", {
        "@PostMapping": "Spring turns the JSON into a NotificationRequest and checks it before this method starts.",
        "service.findEarlier": "Seen this key before? Then the answer is the first message again, and nothing new is made.",
        "recipientRules.problem": "An address that can never work is refused here, before it costs anything.",
        "verifications.require": "Only somebody who typed the code from that inbox may write to it.",
        "return accepted(service.accept": "Saved. The caller gets 202, which means \"we have it\" and not \"it has arrived\".",
    }),
    "save": (JAVA + "service/NotificationService.java", "/** The row and its ticket, always together", "^    }", "One transaction, two rows", {
        "@Transactional": "Both rows are saved or neither is.",
        "status(NotificationStatus.PENDING)": "The message itself. PENDING means that nobody has it in hand yet.",
        "writeTicket": "The ticket in the outbox table. It says: Kafka still has to hear about this one.",
    }),
    "relay": (JAVA + "kafka/OutboxRelay.java", "/** Returns how many tickets", "^    }", "From the outbox to Kafka", {
        "private int publishBatch": "Runs every 200 milliseconds, and again at once as long as a whole batch comes back.",
        "lockNextBatch": "Two copies of the app can run this at the same time. SKIP LOCKED gives them different tickets.",
        "allOf(confirmations)": "Waits until Kafka says that it has them.",
        "they stay in the outbox": "Kafka is down? Then nothing is lost, and the next round tries again.",
        "markPublished": "Crossed off only after Kafka has confirmed.",
    }),
    "belts": (JAVA + "kafka/NotificationConsumer.java", "    @WithRetries", "sms(String message)", "One listener for each belt", {
        "Topics.EMAIL": "Emails have a topic and consumers of their own.",
        "concurrency": "Three consumers, because the topic has three partitions.",
        "Topics.SMS": "When texts are slow, only this one waits.",
        "deliver(UUID": "Only the id was on the belt. The rest is read from PostgreSQL.",
    }),
    "bucket": ("src/main/resources/redis/token-bucket.lua", "local rate, burst", "return math.ceil", "The token bucket, inside Redis", {
        "local rate, burst": "Texts: one a second, five in a burst. Email and push may go faster.",
        "redis.call('TIME')": "The clock of Redis, so every copy of the app agrees what time it is.",
        "math.min(burst": "Fill up for the time that has passed, then take one.",
        "return 0": "Go now.",
        "return math.ceil": "Or wait this many milliseconds. Your place in the line is safe.",
    }),
    "claim": (JAVA + "repository/NotificationRepository.java", "/**\n     * Returns 1 if this consumer may send", "int claim(", "Only one may send it", {
        "set status = 'PROCESSING'": "Whoever changes the row first has it.",
        "claimed_by = :claim": "With a name on it. A consumer that comes back too late can't give away the claim of the next one.",
        "locked_until = now()": "The claim lasts 13 seconds. If its owner dies, somebody else may take it after that.",
        "status in ('PENDING', 'RETRYING')": "The second consumer finds PROCESSING here, so its update changes 0 rows and it stops.",
        "int claim(": "1 means mine, 0 means somebody else's.",
    }),
    "deliver": (JAVA + "service/DeliveryService.java", "/** Throws when the send failed", "^    }", "What a consumer does with a message", {
        "isFinished(notification": "Kafka may hand out a message twice. A finished one is skipped.",
        "waitForTurn": "Waits for a free slot. That isn't a failure and uses up no try.",
        "ledger.expired": "Is it still of use? \"Your gate has changed\" helps nobody once the plane is gone.",
        "notifications.claim": "Takes it, or finds out that somebody else has.",
        "checkStillYes": "The last look: has this person said stop while the message was waiting?",
        "router.route": "Now it goes to the email, text or push company.",
        "throw e;": "The exception tells Kafka to put the message on a retry topic.",
        "ledger.sent(": "Written down after the company said yes. If the app dies right before this line, the message goes out twice.",
    }),
    "breaker": (JAVA + "service/Breakers.java", "private final CircuitBreakerRegistry", ".build());", "When to stop calling", {
        "slidingWindowSize(20)": "Looks at the last 20 calls,",
        "minimumNumberOfCalls(10)": "but says nothing before it has seen 10.",
        "failureRateThreshold(50)": "Half of them failed? Then the breaker opens.",
        "ofSeconds(5)": "Nobody calls that company for 5 seconds.",
        "InHalfOpenState(2)": "Then two messages go ahead and test the line.",
        "ignoreExceptions": "A wrong address doesn't count. That's not the company's fault.",
    }),
    "retry": (JAVA + "kafka/WithRetries.java", "@RetryableTopic(", "public @interface", "Four tries, and then the cage", {
        "attempts =": "Four in all.",
        "backOff =": "Waits 2 seconds, then 4, then 8. A company that has just come back isn't hit by everybody at once.",
        "exclude =": "Some failures can't be fixed by waiting. Those go straight to the dead letter queue.",
        "retryTopicSuffix": "The message waits on a topic of its own, so the ones behind it carry on.",
        "dltTopicSuffix": "The last stop.",
    }),
    "dead": (JAVA + "service/DeliveryLedger.java", "/** Returns the notification if this call moved it", "^    }", "Given up, and written down", {
        "markDead(id) == 0": "A late copy of a message that did arrive changes nothing here.",
        "MOVED_TO_DLQ": "What happened, when and why.",
        "metrics.counter": "The number that a dashboard or an alarm would watch.",
        "return Optional.of(n)": "The caller now sends me the alert.",
    }),
    "again": (JAVA + "service/NotificationService.java", "/** For the sender: tries again", "^    }", "Again, but only where it failed", {
        "requeueMailing": "One tap by the sender, or an admin call for a whole channel.",
        "findDeadOfMailing": "Only the ones that got stuck, and only people who still want them. Everybody else is left in peace.",
    }),
    "mailing": (JAVA + "service/Mailings.java", "Mailing saved = mailings.saveAndFlush", "return saved;", "One message, many tickets", {
        "requestKey(key)": "Unique together with the account. A second tap on Send finds this row and stops.",
        "for (Receiver r : to)": "Everybody gets a row, a ticket and retries of their own,",
        "service.save(": "so one wrong address can't hold up the others.",
        "contentFor(r": "Each with a stop link that works for this one person.",
        "simulated(account.isDemo())": "From a demo account everything happens except the very last step.",
    }),
    "yes": (JAVA + "service/Receivers.java", "public void checkStillYes", "^    }", "Asked again at the last moment", {
        "receivers.findById": "Read from the database now, not when the message was written.",
        "They said stop": "They said stop while it was waiting, so it doesn't go.",
    }),
    "answer": (JAVA + "controller/InvitationController.java", "    @GetMapping", "^    }", "Looking is not agreeing", {
        "@GetMapping": "Opening the link changes nothing. Mail programs open every link to check it for viruses,",
        "@PostMapping": "so the answer has its own request, and only a button makes it.",
    }, 2),
    "draft": (JAVA + "service/Drafts.java", "/** A demo account always gets the plain rules", "private static Stream<String> facts", "The writer is checked", {
        "limits.checkDraft": "A cap for each person and one for the whole month.",
        ".write(wish)": "It gets the wish and nothing else. No names, no addresses.",
        "added(wish": "Every time, date, number and link that you didn't type yourself is marked on the page.",
    }),
    "cookie": (JAVA + "controller/LoginController.java", "/** HttpOnly", "^    }", "Staying logged in", {
        "httpOnly(true)": "No script on the page can read it.",
        "sameSite(\"Strict\")": "No other website can use it.",
        "maxAge(life)": "Seven days. The token is random, and Redis only keeps its hash.",
    }),
    "hook": (JAVA + "provider/HookSignatures.java", "public static boolean fromResend", "^    }", "Is it really them?", {
        "secret.isBlank()": "No secret configured means that nobody is believed.",
        "MAX_AGE": "A recorded call has a good signature too, so old ones are refused.",
        "sign(\"HmacSHA256\"": "Do the same sum with the secret that only Resend and we know,",
        "anyMatch": "and compare.",
    }),
    "rescue": (JAVA + "repository/NotificationRepository.java", "/**\n     * Unfinished, untouched", "List<Notification> lockStuck", "Looking for the lost ones", {
        "status in": "Not finished,",
        "updated_at <": "no progress for half an hour,",
        "not exists": "and no ticket waiting. Then it gets a new one.",
        "skip locked": "Two copies of the app never pick the same row.",
    }),
}


def cut(text, start, end, times=1):
    at = text.index(start) if "\n" in start else text.rindex("\n", 0, text.index(start)) + 1
    if "\n" in start:
        at = text.rindex("\n", 0, at) + 1
    lines, out, found = text[at:].split("\n"), [], 0
    for line in lines:
        out.append(line)
        if line.startswith(end[1:]) if end.startswith("^") else end in line:
            found += 1
            if found == times:
                break
    else:
        raise ValueError(f"no end: {end}")
    first = text[:at].count("\n") + 1
    return textwrap.dedent("\n".join(out)), first, first + len(out) - 1


def build():
    all_ = {}
    for name, (file, start, end, title, notes, *times) in SNIPPETS.items():
        code, a, b = cut((ROOT / file).read_text(), start, end, *times)
        lines = code.split("\n")
        rows = []
        for key, note in notes.items():
            at = next((i for i, line in enumerate(lines) if key in line), None)
            if at is None:
                raise ValueError(f"{name}: no line has {key!r}")
            same = next((row for row in rows if row[0] == at), None)
            if same:
                same[1] += " " + note
            else:
                rows.append([at, note])
        all_[name] = {"title": title, "file": file, "from": a, "to": b, "code": code, "notes": sorted(rows)}
    return "/* Made by e2e/snippets.py from the real files. Don't edit it here. */\nwindow.Gate = window.Gate || {};\nwindow.Gate.CODE = " + json.dumps(all_, ensure_ascii=False, indent=1) + ";\n"


if __name__ == "__main__":
    target = ROOT / "web/code.js"
    new = build()
    if "--check" in sys.argv:
        if not target.exists() or target.read_text() != new:
            sys.exit("The page shows code that is not in the files any more. Run python3 e2e/snippets.py")
        print("The code on the page is the code in the files: ok")
    else:
        target.write_text(new)
        print(f"{len(SNIPPETS)} pieces, {len(new) // 1024} KB")
