package com.nitishjoshi.notificationsystem;

import com.nitishjoshi.notificationsystem.kafka.NotificationProducer;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.provider.PermanentDeliveryException;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import com.nitishjoshi.notificationsystem.repository.DeliveryAttemptRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.ChannelRouter;
import com.nitishjoshi.notificationsystem.service.DeliveryService;
import com.nitishjoshi.notificationsystem.service.Rescuer;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the whole service: the real controller, outbox, Kafka listeners, retry topics and SQL, with an
 * in-memory Kafka broker and a real Postgres and Redis in Docker. Only the ChannelRouter is replaced,
 * because behind it are the real email, SMS and push companies.
 */
@SpringBootTest(properties = {"app.admin.key=test-key", "app.kafka.partitions=1",
        "app.rate.push.per-second=4", "app.rate.push.burst=1"})
class NotificationPipelineTest extends RealStack {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    NotificationRepository repository;

    @Autowired
    DeliveryAttemptRepository attempts;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    EmbeddedKafkaBroker broker;

    @Autowired
    DeliveryService deliveryService;

    @Autowired
    Rescuer rescuer;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MeterRegistry metrics;

    @MockitoSpyBean
    NotificationProducer producer;

    @MockitoBean
    ChannelRouter channelRouter;

    @BeforeEach
    void everyProviderWorks() {
        doReturn("receipt-1").when(channelRouter).route(any());
    }

    @Test
    void acceptedNotificationIsDeliveredAndMarkedSent() throws Exception {
        UUID id = submit("priya@example.com", "EMAIL", "Your order has shipped");

        awaitStatus(id, NotificationStatus.SENT);
        verify(channelRouter).route(argThat(n -> n.getId().equals(id)
                && n.getRecipient().equals("priya@example.com")
                && n.getContent().equals("Your order has shipped")));
        assertThat(repository.findById(id).orElseThrow().getProviderMessageId()).isEqualTo("receipt-1");
    }

    @Test
    void sameIdDeliveredTwiceIsSentOnlyOnce() throws Exception {
        UUID first = submit("+353871234567", "SMS", "Your table is ready");
        awaitStatus(first, NotificationStatus.SENT);

        kafkaTemplate.send("notifications.sms", first.toString(), first.toString());
        // One partition keeps messages in order, so once this one is sent the duplicate has been read.
        UUID next = submit("+353879876543", "SMS", "Your table is ready");
        awaitStatus(next, NotificationStatus.SENT);

        verify(channelRouter, times(1)).route(argThat(n -> n.getId().equals(first)));
    }

    @Test
    void sameRequestSentTwiceBecomesOneNotification() throws Exception {
        UUID first = submit("lena@example.com", "EMAIL", "Your ticket", "order-4711");
        UUID second = submit("lena@example.com", "EMAIL", "Your ticket", "order-4711");

        assertThat(second).isEqualTo(first);
    }

    @Test
    void sameKeyForADifferentMessageIsRefused() throws Exception {
        submit("anna@example.com", "EMAIL", "Your table is ready", "order-4712");

        for (String[] other : new String[][] {{"ben@example.com", "Your table is ready"}, {"anna@example.com", "It's late"}}) {
            request(other[0], "EMAIL", other[1], "order-4712").andExpect(status().isUnprocessableEntity());
        }
    }

    @Test
    void aTextThatWouldBeBilledAsSeveralIsRefused() throws Exception {
        request("+353871234567", "SMS", "a".repeat(161), UUID.randomUUID().toString()).andExpect(status().isBadRequest());
        request("sam@example.com", "EMAIL", "a".repeat(161), UUID.randomUUID().toString()).andExpect(status().isAccepted());
    }

    @Test
    void channelThatKeepsFailingIsTriedFourTimesThenSentToTheDlqAndCanBePutBack() throws Exception {
        doThrow(new RetryableDeliveryException("Resend answered 503"))
                .when(channelRouter).route(argThat(to("bounce@example.com")));

        try (KafkaConsumer<String, String> dlq = consumerOf("notifications.email-dlq")) {
            UUID id = submit("bounce@example.com", "EMAIL", "Reset your password");

            // The waits are 2 s, 4 s and 8 s between the four tries.
            awaitStatus(id, NotificationStatus.DLQ, Duration.ofSeconds(60));
            assertThat(repository.findById(id).orElseThrow().getRetryCount()).isEqualTo(4);
            assertThat(attempts.findByNotificationIdOrderById(id)).hasSize(4);
            awaitOn(dlq, id.toString());

            doReturn("receipt-2").when(channelRouter).route(argThat(to("bounce@example.com")));
            mockMvc.perform(post("/admin/notifications/{id}/requeue", id).header("X-Admin-Key", "test-key"))
                    .andExpect(status().isAccepted());
            awaitStatus(id, NotificationStatus.SENT);
        }
    }

    @Test
    void messageThatCanNeverWorkSkipsTheRetries() throws Exception {
        doThrow(new PermanentDeliveryException("Twilio answered 400"))
                .when(channelRouter).route(argThat(to("+353850000000")));

        UUID id = submit("+353850000000", "SMS", "Hello");

        // Well before the first 2 s wait and the ones after it could have passed.
        awaitStatus(id, NotificationStatus.DLQ, Duration.ofSeconds(10));
        verify(channelRouter, times(1)).route(argThat(n -> n.getId().equals(id)));
    }

    @Test
    void aMessageThatIsTooLateIsNotSentAnyMore() throws Exception {
        doThrow(new RetryableDeliveryException("Twilio answered 503"))
                .when(channelRouter).route(argThat(to("+353851112222")));
        UUID id = submitValidFor(5, "+353851112222", "Your gate is now 22");
        awaitStatus(id, NotificationStatus.RETRYING);

        // The outage takes longer than the message is worth. Then the company is back.
        jdbc.update("update notifications set expires_at = now() - interval '1 second' where id = ?", id);
        doReturn("receipt-3").when(channelRouter).route(argThat(to("+353851112222")));

        awaitStatus(id, NotificationStatus.EXPIRED, Duration.ofSeconds(20));
        assertThat(repository.findById(id).orElseThrow().getSentAt()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'EXPIRED' and notification_id = ?",
                Integer.class, id)).isEqualTo(1);
        // It is finished: no consumer can take it, and it doesn't count as lost.
        assertThat(repository.claim(id, UUID.randomUUID(), 3)).isZero();
        assertThat(repository.markDead(id)).isZero();
    }

    @Test
    void aMessageThatIsStillInTimeIsSent() throws Exception {
        UUID id = submitValidFor(5, "+353851113333", "Your gate is now 22");

        awaitStatus(id, NotificationStatus.SENT);
        assertThat(repository.findById(id).orElseThrow().getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    void aMessageCannotBeWorthlessFromTheStart() throws Exception {
        for (int minutes : new int[] {0, -5, 10_081}) {
            validFor(minutes, "+353851114444", "Your gate is now 22").andExpect(status().isBadRequest());
        }
    }

    private UUID submitValidFor(int minutes, String recipient, String content) throws Exception {
        String body = validFor(minutes, recipient, content).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private ResultActions validFor(int minutes, String recipient, String content) throws Exception {
        return mockMvc.perform(post("/notifications").contentType(MediaType.APPLICATION_JSON).content("""
                {"recipient":"%s","channel":"SMS","content":"%s","validMinutes":%d}
                """.formatted(recipient, content, minutes)));
    }

    @Test
    void aFailingMessageDoesNotHoldUpTheOneBehindIt() throws Exception {
        doThrow(new RetryableDeliveryException("timeout"))
                .when(channelRouter).route(argThat(to("stuck@example.com")));

        UUID stuck = submit("stuck@example.com", "EMAIL", "First");
        UUID next = submit("sam@example.com", "EMAIL", "Second");

        awaitStatus(next, NotificationStatus.SENT, Duration.ofSeconds(10));
        assertThat(repository.findById(stuck).orElseThrow().getStatus()).isNotEqualTo(NotificationStatus.DLQ);
    }

    @Test
    void malformedMessageGoesToTheDlqWithoutBlockingTheNextNotification() throws Exception {
        try (KafkaConsumer<String, String> dlq = consumerOf("notifications.email-dlq")) {
            kafkaTemplate.send("notifications.email", "not-an-id");
            UUID id = submit("sam@example.com", "EMAIL", "Your parcel is at the door");

            awaitStatus(id, NotificationStatus.SENT, Duration.ofSeconds(30));
            awaitOn(dlq, "not-an-id");
        }
    }

    @Test
    void waitingForAFreeSlotIsNotAFailedTry() throws Exception {
        // 16 consumers at once and 4 slots a second, so the last one stands in line for almost 4 seconds.
        List<UUID> ids = Stream.generate(this::rowWithoutATicket).limit(16).toList();
        ExecutorService consumers = Executors.newFixedThreadPool(16);
        long start = System.nanoTime();
        ids.forEach(id -> consumers.submit(() -> deliveryService.deliver(id)));
        consumers.shutdown();
        assertThat(consumers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThan(Duration.ofMillis(3500));
        assertThat(ids).allSatisfy(id -> {
            assertThat(repository.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationStatus.SENT);
            assertThat(attempts.findByNotificationIdOrderById(id)).hasSize(1);
        });
    }

    @Test
    void aMessageWhoseTicketGotLostIsFoundAndSent() {
        UUID lost = rowWithoutATicket();
        UUID fresh = rowWithoutATicket();
        jdbc.update("update notifications set updated_at = now() - interval '31 minutes' where id = ?", lost);

        rescuer.rescue();

        awaitStatus(lost, NotificationStatus.SENT);
        assertThat(repository.findById(fresh).orElseThrow().getStatus()).isEqualTo(NotificationStatus.PENDING);
        rescuer.rescue(); // nothing left to find
        verify(channelRouter, times(1)).route(argThat(n -> n.getId().equals(lost)));
    }

    @Test
    void aConsumerThatDiesWhileSendingIsReplaced() {
        UUID id = rowWithoutATicket();
        // This consumer took the message for 3 seconds and was never heard of again.
        assertThat(repository.claim(id, UUID.randomUUID(), 3)).isEqualTo(1);

        kafkaTemplate.send("notifications.push", id.toString(), id.toString());

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertThat(repository.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationStatus.PROCESSING));
        awaitStatus(id, NotificationStatus.SENT);
        verify(channelRouter, times(1)).route(argThat(n -> n.getId().equals(id)));
    }

    @Test
    void aConsumerThatComesBackTooLateCannotGiveAwayTheClaimOfTheNextOne() {
        UUID id = rowWithoutATicket();
        UUID slow = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        assertThat(repository.claim(id, slow, 1)).isEqualTo(1);
        await().atMost(Duration.ofSeconds(5)).until(() -> repository.claim(id, next, 60) == 1);

        // The first one wakes up and reports a failure, while the second one is in the middle of sending.
        repository.markFailed(id, slow, "timeout");

        assertThat(repository.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationStatus.PROCESSING);
        assertThat(repository.claim(id, UUID.randomUUID(), 60)).isZero();
        // The second one may give back its own.
        repository.markFailed(id, next, "timeout");
        assertThat(repository.findById(id).orElseThrow().getRetryCount()).isEqualTo(2);
        assertThat(repository.claim(id, UUID.randomUUID(), 60)).isEqualTo(1);
    }

    @Test
    void ticketsStayInTheOutboxWhileKafkaIsAway() throws Exception {
        doReturn(CompletableFuture.failedFuture(new IOException("no broker"))).when(producer).send(any());
        UUID id = submit("sam@example.com", "EMAIL", "Written while Kafka was away");

        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select count(*) from outbox where notification_id = ? and published_at is null", Long.class, id)).isEqualTo(1));
        assertThat(metrics.get("notifications.outbox.waiting").gauge().value()).isPositive();
        assertThat(metrics.get("notifications.outbox.oldest.seconds").gauge().value()).isGreaterThan(0.9);
        doCallRealMethod().when(producer).send(any());

        awaitStatus(id, NotificationStatus.SENT);
    }

    /** Postgres makes no index for a foreign key by itself. Without one, deleting a row reads the whole other table. */
    @Test
    void everyForeignKeyHasAnIndex() {
        assertThat(jdbc.queryForList("""
                select c.conrelid::regclass || '.' || a.attname
                  from pg_constraint c join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                 where c.contype = 'f' and not exists (
                       select 1 from pg_index i where i.indrelid = c.conrelid and i.indkey[0] = c.conkey[1])
                """, String.class)).isEmpty();
    }

    @Test
    void adminCallsNeedTheKey() throws Exception {
        mockMvc.perform(post("/admin/channels/EMAIL/requeue")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/admin/channels/EMAIL/requeue").header("X-Admin-Key", "wrong"))
                .andExpect(status().isUnauthorized());
    }

    /** A row that Kafka knows nothing about. */
    private UUID rowWithoutATicket() {
        return repository.save(Notification.builder().id(UUID.randomUUID()).recipient("a browser")
                .channel(NotificationChannel.PUSH).content("Hello").status(NotificationStatus.PENDING)
                .createdAt(Instant.now()).updatedAt(Instant.now()).build()).getId();
    }

    private static org.mockito.ArgumentMatcher<Notification> to(String recipient) {
        return n -> n != null && n.getRecipient().equals(recipient);
    }

    private UUID submit(String recipient, String channel, String content) throws Exception {
        return submit(recipient, channel, content, UUID.randomUUID().toString());
    }

    private UUID submit(String recipient, String channel, String content, String idempotencyKey) throws Exception {
        String body = request(recipient, channel, content, idempotencyKey)
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private ResultActions request(String recipient, String channel, String content, String idempotencyKey)
            throws Exception {
        return mockMvc.perform(post("/notifications")
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"recipient": "%s", "channel": "%s", "content": "%s"}
                        """.formatted(recipient, channel, content)));
    }

    private void awaitStatus(UUID id, NotificationStatus expected) {
        awaitStatus(id, expected, Duration.ofSeconds(20));
    }

    private void awaitStatus(UUID id, NotificationStatus expected, Duration atMost) {
        await().atMost(atMost).untilAsserted(() ->
                assertThat(repository.findById(id).orElseThrow().getStatus()).isEqualTo(expected));
    }

    private KafkaConsumer<String, String> consumerOf(String topic) {
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
        consumer.subscribe(List.of(topic));
        return consumer;
    }

    private void awaitOn(KafkaConsumer<String, String> consumer, String value) {
        List<String> seen = new ArrayList<>();
        await().pollInSameThread().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            consumer.poll(Duration.ofMillis(500)).forEach(record -> seen.add(record.value()));
            assertThat(seen).contains(value);
        });
    }
}
