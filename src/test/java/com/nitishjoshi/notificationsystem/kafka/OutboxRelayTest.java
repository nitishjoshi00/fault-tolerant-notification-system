package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import com.nitishjoshi.notificationsystem.repository.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.LongStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final NotificationProducer producer = mock(NotificationProducer.class);
    private final OutboxRelay relay = new OutboxRelay(outbox, producer, TransactionOperations.withoutTransaction());

    @Test
    void oneRoundEmptiesTheOutboxHoweverFullItIs() {
        when(outbox.lockNextBatch(anyInt())).thenReturn(tickets(100), tickets(100), tickets(30));
        doReturn(CompletableFuture.completedFuture(null)).when(producer).send(any());

        relay.publishWaiting();

        verify(producer, times(230)).send(any());
        verify(outbox, times(3)).markPublished(anyList());
    }

    @Test
    void whileKafkaIsAwayItTriesOnceForEachRoundAndCrossesNothingOff() {
        when(outbox.lockNextBatch(anyInt())).thenReturn(tickets(100));
        doReturn(CompletableFuture.failedFuture(new IOException("no broker"))).when(producer).send(any());

        relay.publishWaiting();

        verify(outbox, times(1)).lockNextBatch(anyInt());
        verify(outbox, never()).markPublished(anyList());
    }

    private static List<OutboxMessage> tickets(int count) {
        return LongStream.range(0, count).mapToObj(id -> OutboxMessage.builder().id(id).build()).toList();
    }
}
