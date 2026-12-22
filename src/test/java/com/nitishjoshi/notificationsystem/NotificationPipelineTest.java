package com.nitishjoshi.notificationsystem;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.ChannelRouter;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the whole service: the real controller, the real Kafka listener and retry handler,
 * an in-memory Kafka broker and an in-memory database. Only the ChannelRouter is replaced,
 * because it stands in for the real email, SMS and push providers.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notifications;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc
@EmbeddedKafka(partitions = 1, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class NotificationPipelineTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    NotificationRepository repository;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    EmbeddedKafkaBroker broker;

    @MockitoBean
    ChannelRouter channelRouter;

    @Test
    void acceptedNotificationIsDeliveredAndMarkedSent() throws Exception {
        long id = submit("priya@example.com", "EMAIL", "Your order has shipped");

        verify(channelRouter, timeout(20_000)).route(argThat(n -> n.getId() == id
                && n.getRecipient().equals("priya@example.com")
                && n.getContent().equals("Your order has shipped")));
        awaitStatus(id, NotificationStatus.SENT);
    }

    @Test
    void sameIdDeliveredTwiceIsSentOnlyOnce() throws Exception {
        long first = submit("+353871234567", "SMS", "Your table is ready");
        awaitStatus(first, NotificationStatus.SENT);

        kafkaTemplate.send("notifications", String.valueOf(first));
        // One partition keeps messages in order, so once this one is sent the duplicate has been read.
        long next = submit("+353879876543", "SMS", "Your table is ready");
        awaitStatus(next, NotificationStatus.SENT);

        verify(channelRouter, times(1)).route(argThat(n -> n.getId() == first));
    }

    @Test
    void channelThatKeepsFailingIsTriedFourTimesThenSentToTheDlq() throws Exception {
        doThrow(new IllegalStateException("SMTP server unreachable"))
                .when(channelRouter).route(argThat(n -> n.getRecipient().equals("bounce@example.com")));

        try (KafkaConsumer<String, String> dlq = dlqConsumer()) {
            long id = submit("bounce@example.com", "EMAIL", "Reset your password");

            // Backoff is 2 s, 4 s, then 8 s between the four attempts.
            await().atMost(Duration.ofSeconds(45)).untilAsserted(() -> {
                Notification saved = repository.findById(id).orElseThrow();
                assertThat(saved.getStatus()).isEqualTo(NotificationStatus.DLQ);
                assertThat(saved.getRetryCount()).isEqualTo(4);
            });
            verify(channelRouter, times(4)).route(argThat(n -> n.getId() == id));
            awaitOnDlq(dlq, String.valueOf(id));
        }
    }

    @Test
    void malformedMessageGoesToTheDlqWithoutBlockingTheNextNotification() throws Exception {
        try (KafkaConsumer<String, String> dlq = dlqConsumer()) {
            kafkaTemplate.send("notifications", "not-a-number");
            long id = submit("sam@example.com", "PUSH", "Your parcel is at the door");

            awaitStatus(id, NotificationStatus.SENT, Duration.ofSeconds(30));
            awaitOnDlq(dlq, "not-a-number");
        }
    }

    private long submit(String recipient, String channel, String content) throws Exception {
        String body = mockMvc.perform(post("/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipient": "%s", "channel": "%s", "content": "%s"}
                                """.formatted(recipient, channel, content)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body);
    }

    private void awaitStatus(long id, NotificationStatus expected) {
        awaitStatus(id, expected, Duration.ofSeconds(20));
    }

    private void awaitStatus(long id, NotificationStatus expected, Duration atMost) {
        await().atMost(atMost).untilAsserted(() ->
                assertThat(repository.findById(id).orElseThrow().getStatus()).isEqualTo(expected));
    }

    private KafkaConsumer<String, String> dlqConsumer() {
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlq-check-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
        consumer.subscribe(List.of("notifications.dlq"));
        return consumer;
    }

    private void awaitOnDlq(KafkaConsumer<String, String> dlq, String value) {
        List<String> seen = new ArrayList<>();
        await().pollInSameThread().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            dlq.poll(Duration.ofMillis(500)).forEach(record -> seen.add(record.value()));
            assertThat(seen).contains(value);
        });
    }
}
