package com.nitishjoshi.notificationsystem.provider;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/** What we really put on the wire for Resend, Twilio and the browsers' push services, caught by a small local server. */
class ProvidersTest {

    private HttpServer server;
    private volatile int answer = 200;
    private volatile String answerBody = "{\"id\":\"resend-1\",\"sid\":\"SM1\"}";
    private volatile long answerAfterMs = 0;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile String path;
    private volatile Headers headers;
    private volatile byte[] body;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path = exchange.getRequestURI().getPath();
            headers = exchange.getRequestHeaders();
            body = exchange.getRequestBody().readAllBytes();
            requests.incrementAndGet();
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(answerAfterMs));
            byte[] json = answerBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(answer, json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void emailGoesToResendWithTheNotificationIdAsIdempotencyKey() throws IOException {
        Notification n = notification(NotificationChannel.EMAIL, "sam@example.com");

        assertThat(new ResendEmailProvider(new ResendEmailProvider.Settings(url(), "re_test", "gate@example.com")).send(n)).isEqualTo("resend-1");

        assertThat(path).isEqualTo("/emails");
        assertThat(headers.getFirst("Authorization")).isEqualTo("Bearer re_test");
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo(n.getId().toString());
        JsonNode sent = new JsonMapper().readTree(body);
        assertThat(sent.path("to").get(0).asString()).isEqualTo("sam@example.com");
        assertThat(sent.path("text").asString()).isEqualTo("Your order is ready");
    }

    @Test
    void textGoesToTwilioAsAForm() {
        assertThat(twilio()
                .send(notification(NotificationChannel.SMS, "+353871234567"))).isEqualTo("SM1");

        assertThat(path).isEqualTo("/2010-04-01/Accounts/AC1/Messages.json");
        assertThat(headers.getFirst("Authorization")).startsWith("Basic ");
        assertThat(new String(body, StandardCharsets.UTF_8)).contains("To=%2B353871234567").contains("Body=Your+order+is+ready");
    }

    @Test
    void aYesThatCannotBeReadIsStillAYes() {
        TwilioSmsProvider sms = twilio();
        for (String unreadable : new String[] {"<html>OK</html>", "", "{}", "{\"sid\":"}) {
            answerBody = unreadable;
            assertThat(sms.send(notification(NotificationChannel.SMS, "+353871234567"))).isEqualTo("accepted without an id");
        }
        assertThat(requests).hasValue(4);
    }

    /** Java can send a POST a second time by itself when the line breaks. Twilio would take that as two texts. */
    @Test
    void aBrokenLineIsReportedAndNotRepeatedBehindOurBack() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try (ServerSocket rude = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            Thread.ofVirtual().start(() -> {
                while (!rude.isClosed()) {
                    try (Socket caller = rude.accept()) {
                        caller.getInputStream().read(new byte[8192]);
                        calls.incrementAndGet();
                    } catch (IOException e) {
                        return; // the test is over
                    }
                }
            });
            TwilioSmsProvider sms = new TwilioSmsProvider(new TwilioSmsProvider.Settings(
                    "http://127.0.0.1:" + rude.getLocalPort(), "AC1", "token", "+353861111111", ""));

            assertThatThrownBy(() -> sms.send(notification(NotificationChannel.SMS, "+353871234567")))
                    .isInstanceOf(RetryableDeliveryException.class);
            await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> calls.get() == 1);
        }
    }

    @Test
    void aSlowYesIsWaitedFor() {
        answerAfterMs = 4_000; // the old limit was 3 seconds, and the next try then sent the same text again

        assertThat(twilio()
                .send(notification(NotificationChannel.SMS, "+353871234567"))).isEqualTo("SM1");
    }

    @Test
    void pushIsEncryptedForTheBrowser() throws Exception {
        KeyPair ours = p256();
        KeyPair browser = p256();
        String subscription = "{\"endpoint\":\"%s/push/1\",\"keys\":{\"p256dh\":\"%s\",\"auth\":\"%s\"}}"
                .formatted(url(), publicKey(browser), base64(new byte[16]));
        WebPushProvider push = new WebPushProvider(new JsonMapper(),
                new WebPushProvider.Settings(publicKey(ours), privateKey(ours), "mailto:me@example.com"));

        push.send(notification(NotificationChannel.PUSH, subscription));

        assertThat(path).isEqualTo("/push/1");
        assertThat(headers.getFirst("Content-Encoding")).isEqualTo("aes128gcm");
        assertThat(headers.getFirst("Authorization")).isNotBlank();
        assertThat(new String(body, StandardCharsets.ISO_8859_1)).doesNotContain("Your order is ready");
    }

    @Test
    void onlyFailuresThatTimeCanFixAreRetried() {
        ResendEmailProvider email = new ResendEmailProvider(new ResendEmailProvider.Settings(url(), "re_test", "gate@example.com"));
        Notification n = notification(NotificationChannel.EMAIL, "sam@example.com");

        answer = 503;
        assertThatThrownBy(() -> email.send(n)).isInstanceOf(RetryableDeliveryException.class);
        answer = 429;
        assertThatThrownBy(() -> email.send(n)).isInstanceOf(RetryableDeliveryException.class);
        answer = 422;
        assertThatThrownBy(() -> email.send(n)).isInstanceOf(PermanentDeliveryException.class);
        server.stop(0);
        assertThatThrownBy(() -> email.send(n)).isInstanceOf(RetryableDeliveryException.class);
    }

    @Test
    void twilioIsToldWhereToReportWhatHappened() {
        twilio("https://gate.example.com/hooks/twilio").send(notification(NotificationChannel.SMS, "+353871234567"));
        assertThat(new String(body, StandardCharsets.UTF_8)).contains("StatusCallback=https%3A%2F%2Fgate.example.com%2Fhooks%2Ftwilio");

        // On a laptop there is no address that Twilio could reach, and it refuses a text with a bad one.
        twilio().send(notification(NotificationChannel.SMS, "+353871234567"));
        assertThat(new String(body, StandardCharsets.UTF_8)).doesNotContain("StatusCallback");
    }

    @Test
    void pushThatSomebodySwitchedOffIsNeverTriedAgain() throws Exception {
        String subscription = "{\"endpoint\":\"%s/push/1\",\"keys\":{\"p256dh\":\"%s\",\"auth\":\"%s\"}}"
                .formatted(url(), publicKey(p256()), base64(new byte[16]));
        KeyPair ours = p256();
        WebPushProvider push = new WebPushProvider(new JsonMapper(),
                new WebPushProvider.Settings(publicKey(ours), privateKey(ours), "mailto:me@example.com"));
        answer = 410;
        assertThatThrownBy(() -> push.send(notification(NotificationChannel.PUSH, subscription))).isInstanceOf(AddressGoneException.class);
    }

    @Test
    void claudeGetsTheWishAndAnswersInThreeFields() throws IOException {
        answerBody = """
                {"stop_reason":"end_turn","content":[{"type":"text",
                 "text":"{\\"channel\\":\\"SMS\\",\\"subject\\":\\"Training\\",\\"text\\":\\"Training is off tonight.\\"}"}]}""";

        DraftWriter.Draft draft = claude().write("tell them training is off tonight");

        assertThat(draft).isEqualTo(new DraftWriter.Draft(NotificationChannel.SMS, "Training", "Training is off tonight."));
        assertThat(path).isEqualTo("/v1/messages");
        assertThat(headers.getFirst("x-api-key")).isEqualTo("key-1");
        JsonNode sent = new JsonMapper().readTree(body);
        assertThat(sent.path("model").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(sent.path("messages").path(0).path("content").asString()).isEqualTo("tell them training is off tonight");
        assertThat(sent.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
    }

    @Test
    void withoutAUsableAnswerThereIsNoDraftInsteadOfHalfOfOne() {
        for (String bad : new String[] {"{\"stop_reason\":\"max_tokens\",\"content\":[{\"type\":\"text\",\"text\":\"{\\\"cha\"}]}",
                "{\"stop_reason\":\"refusal\",\"content\":[]}", "<html>", ""}) {
            answerBody = bad;
            assertThatThrownBy(() -> claude().write("hello")).isInstanceOf(DraftWriter.NoDraftException.class);
        }
        answer = 529;
        assertThatThrownBy(() -> claude().write("hello")).isInstanceOf(DraftWriter.NoDraftException.class);
    }

    /** The examples that Svix (which signs for Resend) and Twilio print in their own documentation. */
    @Test
    void webhookSignaturesMatchTheCompaniesOwnExamples() {
        String secret = "whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";
        String good = "v1,g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=";
        byte[] event = "{\"test\": 2432232314}".getBytes(StandardCharsets.UTF_8);
        Instant then = Instant.ofEpochSecond(1614265330);
        assertThat(HookSignatures.fromResend(secret, "msg_p5jXN8AQM9LWM0D4loKWxJek", "1614265330", "v1,b2xk " + good, event, then)).isTrue();
        assertThat(HookSignatures.fromResend(secret, "msg_another", "1614265330", good, event, then)).isFalse();
        assertThat(HookSignatures.fromResend(secret, "msg_p5jXN8AQM9LWM0D4loKWxJek", "1614265330", good, event, then.plusSeconds(301))).isFalse();
        assertThat(HookSignatures.fromResend("", "msg_p5jXN8AQM9LWM0D4loKWxJek", "1614265330", good, event, then)).isFalse();

        Map<String, String> form = Map.of("CallSid", "CA1234567890ABCDE", "Caller", "+12349013030", "Digits", "1234",
                "From", "+12349013030", "To", "+18005551212");
        String url = "https://mycompany.com/myapp.php?foo=1&bar=2";
        assertThat(HookSignatures.fromTwilio("12345", url, form, "0/KCTR6DLpKmkAf8muzZqo1nDgQ=")).isTrue();
        assertThat(HookSignatures.fromTwilio("12346", url, form, "0/KCTR6DLpKmkAf8muzZqo1nDgQ=")).isFalse();
        assertThat(HookSignatures.fromTwilio("", url, form, "0/KCTR6DLpKmkAf8muzZqo1nDgQ=")).isFalse();
    }

    private ClaudeDraftWriter claude() {
        return new ClaudeDraftWriter(new ClaudeDraftWriter.Settings(url(), "key-1", "claude-haiku-5-5"), new JsonMapper());
    }

    private TwilioSmsProvider twilio() {
        return twilio("http://localhost:8080/hooks/twilio");
    }

    private TwilioSmsProvider twilio(String statusCallback) {
        return new TwilioSmsProvider(new TwilioSmsProvider.Settings(url(), "AC1", "secret", "+15005550006", statusCallback));
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static Notification notification(NotificationChannel channel, String recipient) {
        return Notification.builder().id(UUID.randomUUID()).channel(channel).recipient(recipient)
                .content("Your order is ready").build();
    }

    private static KeyPair p256() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    private static String publicKey(KeyPair pair) {
        ECPublicKey key = (ECPublicKey) pair.getPublic();
        byte[] point = new byte[65];
        point[0] = 4;
        System.arraycopy(bytes32(key.getW().getAffineX()), 0, point, 1, 32);
        System.arraycopy(bytes32(key.getW().getAffineY()), 0, point, 33, 32);
        return base64(point);
    }

    private static String privateKey(KeyPair pair) {
        return base64(bytes32(((ECPrivateKey) pair.getPrivate()).getS()));
    }

    private static byte[] bytes32(BigInteger number) {
        byte[] raw = number.toByteArray();
        byte[] out = new byte[32];
        int from = Math.max(0, raw.length - 32);
        System.arraycopy(raw, from, out, 32 - (raw.length - from), raw.length - from);
        return out;
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
