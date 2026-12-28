package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import com.nitishjoshi.notificationsystem.repository.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Takes tickets from the outbox table and puts them on the rail.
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

    public OutboxRelay(OutboxRepository outbox, NotificationProducer producer) {
        this.outbox = outbox;
        this.producer = producer;
    }

    @Scheduled(fixedDelayString = "${app.outbox.every-ms}")
    @Transactional
    public void publishWaiting() {
        List<OutboxMessage> batch = outbox.lockNextBatch(BATCH);
        if (batch.isEmpty()) {
            return;
        }
        try {
            CompletableFuture<?>[] confirmations = batch.stream().map(producer::send).toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(confirmations).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception e) {
            log.warn("Kafka did not confirm {} tickets, they stay in the outbox: {}", batch.size(), e.toString());
            return;
        }
        outbox.markPublished(batch.stream().map(OutboxMessage::getId).toList());
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void clearOldTickets() {
        outbox.deletePublishedBefore(7);
    }
}
