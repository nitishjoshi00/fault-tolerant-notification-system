package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import com.nitishjoshi.notificationsystem.repository.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Takes tickets from the outbox table and sends them to Kafka.
 *
 * The API can't save to Postgres and send to Kafka as one action: if it died in between, the row would
 * wait for ever. So the API writes the row and the ticket in one database transaction, and this class
 * sends the ticket afterwards, again and again until Kafka confirms it.
 */
@Service
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 100;

    private final OutboxRepository outbox;
    private final NotificationProducer producer;
    private final TransactionOperations transaction;

    public OutboxRelay(OutboxRepository outbox, NotificationProducer producer, TransactionOperations transaction) {
        this.outbox = outbox;
        this.producer = producer;
        this.transaction = transaction;
    }

    /** Batch after batch until nothing is waiting. With one batch for each round, a rush piled up behind a fixed speed. */
    @Scheduled(fixedDelayString = "${app.outbox.every-ms}")
    public void publishWaiting() {
        Integer sent;
        do {
            // Not @Transactional: Spring's proxy doesn't see a call from inside the same class, so it would do nothing here.
            sent = transaction.execute(status -> publishBatch());
        } while (sent != null && sent == BATCH);
    }

    /** Returns how many tickets Kafka has confirmed. */
    private int publishBatch() {
        List<OutboxMessage> batch = outbox.lockNextBatch(BATCH);
        if (batch.isEmpty()) {
            return 0;
        }
        try {
            CompletableFuture<?>[] confirmations = batch.stream().map(producer::send).toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(confirmations).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (Exception e) {
            log.warn("Kafka did not confirm {} tickets, they stay in the outbox: {}", batch.size(), e.toString());
            return 0;
        }
        outbox.markPublished(batch.stream().map(OutboxMessage::getId).toList());
        return batch.size();
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void clearOldTickets() {
        outbox.deletePublishedBefore(7);
    }
}
