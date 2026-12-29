package com.nitishjoshi.notificationsystem;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.repository.DeliveryAttemptRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.ChannelSwitches;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * People with an account: who may write to whom, and what happens to a message for several people.
 * Nothing is mocked here. The messages go through Kafka and end at the simulated providers.
 */
@SpringBootTest(properties = {"app.kafka.partitions=1", "app.verify.enabled=true", "app.limits.enabled=true",
        "app.limits.per-account-per-day=12", "app.limits.drafts-per-account-per-day=3", "app.site=https://gate.example.com",
        "app.hooks.resend-secret=whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw", "app.hooks.twilio-token=12345"})
class AccountsTest extends RealStack {

    private static final String SUBSCRIPTION = "{\\\"endpoint\\\":\\\"https://fcm.googleapis.com/fcm/send/%s\\\","
            + "\\\"keys\\\":{\\\"p256dh\\\":\\\"k\\\",\\\"auth\\\":\\\"a\\\"}}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    NotificationRepository notifications;

    @Autowired
    DeliveryAttemptRepository attempts;

    @Autowired
    ChannelSwitches switches;

    private record Person(String id, String invite) {
    }

    @AfterEach
    void everyChannelIsOnAgain() {
        for (NotificationChannel channel : NotificationChannel.values()) {
            switches.set(channel, true);
        }
    }

    // --- logging in

    @Test
    void aDemoAccountOpensTheDoorAndLoggingOutClosesIt() throws Exception {
        mockMvc.perform(get("/my/account")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/my/account").cookie(new Cookie("session", "made-up"))).andExpect(status().isUnauthorized());

        Cookie nitish = demo("Nitish");
        mockMvc.perform(get("/my/account").cookie(nitish)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nitish")).andExpect(jsonPath("$.demo").value(true));

        mockMvc.perform(delete("/login").cookie(nitish)).andExpect(status().isNoContent());
        mockMvc.perform(get("/my/account").cookie(nitish)).andExpect(status().isUnauthorized());
    }

    @Test
    void scriptsAndOtherSitesCannotUseTheCookie() throws Exception {
        String header = loginAsDemo("Nitish").andReturn().getResponse().getHeader("Set-Cookie");
        assertThat(header).contains("HttpOnly").contains("SameSite=Strict");
    }

    @Test
    void aNameCannotCarryALink() throws Exception {
        loginAsDemo("evil.example").andExpect(status().isBadRequest());
        loginAsDemo("Seán O'Brien-Müller").andExpect(status().isOk());
    }

    @Test
    void theCodeFromTheEmailLogsInToTheSameAccountEveryTime() throws Exception {
        Cookie first = realLogin("Owner@Example.com", "Nitish");
        add(first, "Mam", "EMAIL", "mam@example.com");

        Cookie second = realLogin("owner@example.com", "Nitish");
        mockMvc.perform(get("/my/receivers").cookie(second)).andExpect(jsonPath("$[0].name").value("Mam"));
    }

    // --- receivers

    @Test
    void nobodyGetsAMessageBeforeTheirOwnYesAndStopEndsIt() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = add(nitish, "Aoife", "EMAIL", "aoife@example.com");

        send(nitish, "Training is at 7", aoife).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Aoife hasn't said yes"));
        answer(aoife, true).andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("YES"));

        String mailing = idOf(send(nitish, "Training is at 7", aoife).andExpect(status().isAccepted()));
        awaitLine(mailing, NotificationStatus.SENT);
        assertThat(messagesOf(mailing).getFirst().getContent())
                .contains("Training is at 7").contains("Nitish").contains("https://gate.example.com/i#" + aoife.invite());

        answer(aoife, false).andExpect(jsonPath("$.answer").value("NO"));
        send(nitish, "And tomorrow?", aoife).andExpect(status().isBadRequest());
    }

    @Test
    void openingTheLinkSaysNothingYet() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = add(nitish, "Aoife", "EMAIL", "aoife2@example.com");

        mockMvc.perform(get("/invitations/" + aoife.invite())).andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("Nitish")).andExpect(jsonPath("$.answer").value("INVITED"))
                .andExpect(jsonPath("$.address").value("a***@example.com"));
        mockMvc.perform(get("/invitations/AAAAAAAAAAAAAAAA")).andExpect(status().isNotFound());
    }

    @Test
    void aRealAccountNeverSeesTheLinkSoItCannotSayYesForSomebodyElse() throws Exception {
        Cookie owner = realLogin("real@example.com", "Nitish");
        mockMvc.perform(addRequest(owner, "Aoife", "EMAIL", "Aoife3@Example.com ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value("aoife3@example.com"))
                .andExpect(jsonPath("$.invite").isEmpty());
        assertThat(sentTo("aoife3@example.com").getFirst().getContent())
                .startsWith("Nitish would like to send you messages. Yes or no? https://gate.example.com/i#");
    }

    @Test
    void removingAndAddingAgainIsNoWayToPesterSomebody() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = add(nitish, "Aoife", "EMAIL", "aoife4@example.com");
        mockMvc.perform(delete("/my/receivers/" + aoife.id()).cookie(nitish)).andExpect(status().isNoContent());
        mockMvc.perform(get("/my/receivers").cookie(nitish)).andExpect(jsonPath("$").isEmpty());

        assertThat(add(nitish, "Aoife", "EMAIL", "aoife4@example.com")).isEqualTo(aoife);
        assertThat(sentTo("aoife4@example.com")).hasSize(1);

        answer(aoife, false);
        mockMvc.perform(delete("/my/receivers/" + aoife.id()).cookie(nitish)).andExpect(status().isNoContent());
        mockMvc.perform(addRequest(nitish, "Aoife", "EMAIL", "aoife4@example.com")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("They said no")));
    }

    @Test
    void pushOpensOnlyWithTheirOwnBrowser() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = add(nitish, "Aoife", "PUSH", null);

        answer(aoife, true).andExpect(status().isBadRequest());
        reply(aoife, "{\"yes\":true,\"subscription\":\"" + SUBSCRIPTION.formatted("abc") + "\"}").andExpect(status().isOk());

        awaitLine(idOf(send(nitish, "Training is at 7", aoife)), NotificationStatus.SENT);
    }

    @Test
    void stopCountsEvenForAMessageThatIsAlreadyWaiting() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "aoife5@example.com");
        switches.set(NotificationChannel.EMAIL, false);
        String mailing = idOf(send(nitish, "Training is at 7", aoife));
        awaitLine(mailing, NotificationStatus.RETRYING);

        answer(aoife, false);
        switches.set(NotificationChannel.EMAIL, true);

        awaitLine(mailing, NotificationStatus.DLQ);
        assertThat(messagesOf(mailing).getFirst().getLastError()).isEqualTo("They said stop");
        retry(nitish, mailing).andExpect(jsonPath("$.again").value(0));
    }

    // --- one message to several people

    @Test
    void oneWrongAddressDoesNotTouchTheOthersAndTheSenderIsTold() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "aoife6@example.com");
        Person ravi = addWithYes(nitish, "Ravi", "SMS", "+353871110001");
        Person ghost = addWithYes(nitish, "Ghost", "EMAIL", "nobody@example.com");

        ResultActions accepted = send(nitish, "Training is at 7", aoife, ravi, ghost).andExpect(status().isAccepted());
        List<String> order = JsonPath.read(accepted.andReturn().getResponse().getContentAsString(), "$.lines[*].name");
        awaitStatuses(idOf(accepted), NotificationStatus.SENT, NotificationStatus.SENT, NotificationStatus.DLQ);

        mockMvc.perform(get("/my/messages").cookie(nitish))
                .andExpect(jsonPath("$[0].lines[*].name").value(order))
                .andExpect(jsonPath("$[0].lines[?(@.name=='Ghost')].problem").value("This address doesn't exist"))
                .andExpect(jsonPath("$[0].lines[?(@.name=='Ravi')].status").value("SENT"));
        mockMvc.perform(get("/my/receivers").cookie(nitish))
                .andExpect(jsonPath("$[?(@.name=='Ghost')].answer").value("BOUNCED"));
    }

    @Test
    void retryGoesOnlyToThePeopleWhoGotNothing() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "aoife7@example.com");
        Person ravi = addWithYes(nitish, "Ravi", "SMS", "+353871110002");
        switches.set(NotificationChannel.SMS, false);
        String mailing = idOf(send(nitish, "Training is at 7", aoife, ravi));
        awaitStatuses(mailing, NotificationStatus.SENT, NotificationStatus.DLQ);

        switches.set(NotificationChannel.SMS, true);
        retry(nitish, mailing).andExpect(status().isOk()).andExpect(jsonPath("$.again").value(1));

        awaitStatuses(mailing, NotificationStatus.SENT, NotificationStatus.SENT);
        Notification email = messagesOf(mailing).stream().filter(n -> n.getChannel() == NotificationChannel.EMAIL).findFirst().orElseThrow();
        assertThat(attempts.findByNotificationIdOrderById(email.getId())).hasSize(1);
    }

    @Test
    void aSecondTapOnSendChangesNothing() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "aoife8@example.com");

        String first = idOf(sendWithKey(nitish, "tap", "Training is at 7", aoife));
        assertThat(idOf(sendWithKey(nitish, "tap", "Training is at 7", aoife))).isEqualTo(first);
        assertThat(messagesOf(first)).hasSize(1);
        sendWithKey(nitish, "tap", "Training is at 8", aoife).andExpect(status().isUnprocessableContent());

        // The key belongs to one account. Somebody else may use the same word for something else.
        Cookie ravi = demo("Ravi");
        Person sean = addWithYes(ravi, "Sean", "EMAIL", "sean@example.com");
        assertThat(idOf(sendWithKey(ravi, "tap", "Match is off", sean).andExpect(status().isAccepted()))).isNotEqualTo(first);
    }

    @Test
    void anotherAccountSeesNothingAndCanTouchNothing() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "aoife9@example.com");
        String mailing = idOf(send(nitish, "Training is at 7", aoife));
        Cookie stranger = demo("Stranger");

        mockMvc.perform(get("/my/receivers").cookie(stranger)).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/my/messages").cookie(stranger)).andExpect(jsonPath("$").isEmpty());
        send(stranger, "Buy this", aoife).andExpect(status().isBadRequest());
        mockMvc.perform(delete("/my/receivers/" + aoife.id()).cookie(stranger)).andExpect(status().isNotFound());
        retry(stranger, mailing).andExpect(status().isNotFound());

        // Not through the public lookup either, even with the right id.
        UUID message = messagesOf(mailing).getFirst().getId();
        mockMvc.perform(get("/notifications/" + message)).andExpect(status().isNotFound());
        mockMvc.perform(get("/notifications").param("ids", message.toString())).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void oneAccountCannotSendWithoutEnd() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "PUSH", "endless");
        for (int i = 0; i < 12; i++) {
            send(nitish, "Number " + i, aoife).andExpect(status().isAccepted());
        }
        send(nitish, "Number 13", aoife).andExpect(status().isTooManyRequests());
    }

    @Test
    void aTextHasToFitTogetherWithItsStopLink() throws Exception {
        Cookie nitish = demo("Nitish");
        Person ravi = addWithYes(nitish, "Ravi", "SMS", "+353871110003");
        send(nitish, "a".repeat(110), ravi).andExpect(status().isAccepted());
        send(nitish, "a".repeat(120), ravi).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("with the stop link")));
    }

    // --- drafts

    @Test
    void whatTheWriterMadeUpIsMarked() throws Exception {
        Cookie nitish = demo("Nitish");
        draft(nitish, "Tell everyone that training is at 7").andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Training is at 7.")).andExpect(jsonPath("$.added").isEmpty());
        draft(nitish, "Tell everyone that training is off").andExpect(jsonPath("$.added[0]").value("18:00"));
        draft(nitish, "Third").andExpect(status().isOk());
        draft(nitish, "Fourth").andExpect(status().isTooManyRequests());
        mockMvc.perform(get("/my/messages").cookie(nitish)).andExpect(jsonPath("$").isEmpty());
    }

    // --- messages that come back

    @Test
    void resendTellsUsThatAnEmailCameBack() throws Exception {
        Cookie nitish = demo("Nitish");
        Person aoife = addWithYes(nitish, "Aoife", "EMAIL", "moved.away@example.com");
        String mailing = idOf(send(nitish, "Training is at 7", aoife));
        awaitLine(mailing, NotificationStatus.SENT);
        String event = """
                {"type":"email.bounced","data":{"email_id":"%s","to":["moved.away@example.com"],"bounce":{"type":"Permanent"}}}"""
                .formatted(messagesOf(mailing).getFirst().getProviderMessageId());
        String now = String.valueOf(Instant.now().getEpochSecond());
        String longAgo = String.valueOf(Instant.now().minusSeconds(3600).getEpochSecond());

        fromResend(event, now, "v1,Zm9yZ2Vk").andExpect(status().isUnauthorized());
        fromResend(event, longAgo, signed(longAgo, event)).andExpect(status().isUnauthorized());
        assertThat(messagesOf(mailing).getFirst().getStatus()).isEqualTo(NotificationStatus.SENT);

        fromResend(event, now, signed(now, event)).andExpect(status().isNoContent());
        fromResend(event, now, signed(now, event)).andExpect(status().isNoContent()); // they may say it twice

        assertThat(messagesOf(mailing).getFirst().getStatus()).isEqualTo(NotificationStatus.BOUNCED);
        send(nitish, "Are you there?", aoife).andExpect(status().isBadRequest());
        mockMvc.perform(addRequest(demo("Ravi"), "Aoife", "EMAIL", "moved.away@example.com")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("came back")));
    }

    @Test
    void twilioTellsUsThatANumberDoesNotExist() throws Exception {
        Cookie nitish = demo("Nitish");
        Person ravi = addWithYes(nitish, "Ravi", "SMS", "+353871110009");
        String mailing = idOf(send(nitish, "Training is at 7", ravi));
        awaitLine(mailing, NotificationStatus.SENT);
        String receipt = messagesOf(mailing).getFirst().getProviderMessageId();

        String data = "https://gate.example.com/hooks/twilio" + "ErrorCode30005" + "MessageSid" + receipt
                + "MessageStatusundelivered" + "To+353871110009";
        fromTwilio(receipt, "Zm9yZ2Vk").andExpect(status().isUnauthorized());
        fromTwilio(receipt, hmac("HmacSHA1", "12345".getBytes(), data)).andExpect(status().isNoContent());

        assertThat(messagesOf(mailing).getFirst().getStatus()).isEqualTo(NotificationStatus.BOUNCED);
        mockMvc.perform(get("/my/receivers").cookie(nitish)).andExpect(jsonPath("$[0].answer").value("BOUNCED"));
    }

    // --- helpers

    private ResultActions loginAsDemo(String name) throws Exception {
        return mockMvc.perform(fromSomewhere(post("/login/demo")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\"}".formatted(name)));
    }

    private Cookie demo(String name) throws Exception {
        return loginAsDemo(name).andExpect(status().isOk()).andReturn().getResponse().getCookie("session");
    }

    private Cookie realLogin(String email, String name) throws Exception {
        mockMvc.perform(fromSomewhere(post("/verifications")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"EMAIL\",\"recipient\":\"%s\"}".formatted(email))).andExpect(status().isAccepted());
        String code = sentTo(email).getFirst().getContent().substring(13, 19);
        return mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"code\":\"%s\",\"name\":\"%s\"}".formatted(email, code, name)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.demo").value(false)).andReturn().getResponse().getCookie("session");
    }

    /** Every call from its own address, so that the tests don't use up each other's limits. */
    private static MockHttpServletRequestBuilder fromSomewhere(MockHttpServletRequestBuilder request) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return request.with(r -> {
            r.setRemoteAddr("10.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
            return r;
        });
    }

    private static MockHttpServletRequestBuilder addRequest(Cookie who, String name, String channel, String address) {
        return post("/my/receivers").cookie(who).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"channel\":\"%s\",\"address\":%s}".formatted(name, channel,
                        address == null ? "null" : "\"" + address + "\""));
    }

    private Person add(Cookie who, String name, String channel, String address) throws Exception {
        String answer = mockMvc.perform(addRequest(who, name, channel, address)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Person(JsonPath.read(answer, "$.id"), JsonPath.read(answer, "$.invite"));
    }

    private Person addWithYes(Cookie who, String name, String channel, String address) throws Exception {
        boolean push = channel.equals("PUSH");
        Person person = add(who, name, channel, push ? null : address);
        reply(person, push ? "{\"yes\":true,\"subscription\":\"" + SUBSCRIPTION.formatted(address) + "\"}" : "{\"yes\":true}")
                .andExpect(status().isOk());
        return person;
    }

    private ResultActions answer(Person person, boolean yes) throws Exception {
        return reply(person, "{\"yes\":" + yes + "}");
    }

    private ResultActions reply(Person person, String body) throws Exception {
        return mockMvc.perform(post("/invitations/" + person.invite()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(Cookie who, String text, Person... to) throws Exception {
        return sendWithKey(who, UUID.randomUUID().toString(), text, to);
    }

    private ResultActions sendWithKey(Cookie who, String key, String text, Person... to) throws Exception {
        String ids = Stream.of(to).map(p -> "\"" + p.id() + "\"").collect(Collectors.joining(","));
        return mockMvc.perform(post("/my/messages").cookie(who).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content("{\"receivers\":[%s],\"content\":\"%s\"}".formatted(ids, text)));
    }

    private ResultActions retry(Cookie who, String mailing) throws Exception {
        return mockMvc.perform(post("/my/messages/" + mailing + "/retry").cookie(who));
    }

    private ResultActions draft(Cookie who, String wish) throws Exception {
        return mockMvc.perform(post("/my/drafts").cookie(who).contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"%s\"}".formatted(wish)));
    }

    private ResultActions fromResend(String event, String timestamp, String signature) throws Exception {
        return mockMvc.perform(post("/hooks/resend").contentType(MediaType.APPLICATION_JSON).content(event)
                .header("svix-id", "msg_1").header("svix-timestamp", timestamp).header("svix-signature", signature));
    }

    private ResultActions fromTwilio(String receipt, String signature) throws Exception {
        return mockMvc.perform(post("/hooks/twilio").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("MessageSid", receipt).param("MessageStatus", "undelivered").param("ErrorCode", "30005")
                .param("To", "+353871110009").header("X-Twilio-Signature", signature));
    }

    private static String signed(String timestamp, String event) throws Exception {
        return "v1," + hmac("HmacSHA256", Base64.getDecoder().decode("MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw"), "msg_1." + timestamp + "." + event);
    }

    private static String hmac(String algorithm, byte[] key, String text) throws Exception {
        Mac mac = Mac.getInstance(algorithm);
        mac.init(new SecretKeySpec(key, algorithm));
        return Base64.getEncoder().encodeToString(mac.doFinal(text.getBytes()));
    }

    private static String idOf(ResultActions sent) throws Exception {
        return JsonPath.read(sent.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private List<Notification> messagesOf(String mailing) {
        return notifications.findByMailingIdInOrderByCreatedAtAscIdAsc(List.of(UUID.fromString(mailing)));
    }

    private List<Notification> sentTo(String address) {
        return notifications.findNewest(200).stream().filter(n -> n.getRecipient().equals(address)).toList();
    }

    private void awaitLine(String mailing, NotificationStatus status) {
        awaitStatuses(mailing, status);
    }

    private void awaitStatuses(String mailing, NotificationStatus... expected) {
        await().atMost(Duration.ofSeconds(40)).untilAsserted(() -> assertThat(messagesOf(mailing))
                .extracting(Notification::getStatus).containsExactlyInAnyOrder(expected));
    }
}
