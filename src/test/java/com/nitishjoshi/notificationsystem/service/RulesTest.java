package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import com.nitishjoshi.notificationsystem.provider.SimulatedDraftWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.databind.json.JsonMapper;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.Map;

import static com.nitishjoshi.notificationsystem.model.NotificationChannel.EMAIL;
import static com.nitishjoshi.notificationsystem.model.NotificationChannel.PUSH;
import static com.nitishjoshi.notificationsystem.model.NotificationChannel.SMS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The rules that need no Kafka and no database, so they run in milliseconds. */
class RulesTest {

    private final RecipientRules rules = new RecipientRules(new JsonMapper());

    @ParameterizedTest
    @ValueSource(strings = {"sam@example.com", "a.b+c@mail.example.ie"})
    void goodEmails(String email) {
        assertThat(rules.problem(EMAIL, email)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sam", "sam@", "@example.com", "sam@example", "a@b.com,c@d.com", "sam @example.com"})
    void badEmails(String email) {
        assertThat(rules.problem(EMAIL, email)).isNotNull();
    }

    @Test
    void onlyIrishMobiles() {
        assertThat(rules.problem(SMS, "+353871234567")).isNull();
        assertThat(rules.problem(SMS, "+35312345678")).isNotNull();   // a Dublin landline
        assertThat(rules.problem(SMS, "+447911123456")).isNotNull();
        assertThat(rules.problem(SMS, "0871234567")).isNotNull();
    }

    @Test
    void oneSmsIsOnePaidText() {
        assertThat(SmsText.problem("a".repeat(160))).isNull();
        assertThat(SmsText.problem("a".repeat(161))).contains("160").contains("161");
        assertThat(SmsText.problem("€".repeat(80))).isNull();       // takes the room of two
        assertThat(SmsText.problem("€".repeat(81))).contains("162");
        assertThat(SmsText.problem("🍕" + "a".repeat(68))).isNull(); // the emoji itself counts as two
        assertThat(SmsText.problem("🍕" + "a".repeat(69))).contains("70").contains("71");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://fcm.googleapis.com/fcm/send/x",
            "https://localhost/x",
            "https://169.254.169.254/latest/meta-data",
            "https://fcm.googleapis.com.evil.example/x",
            "https://evilfcm.googleapis.com.example/x",
            "https://fcm.googleapis.com@evil.example/x",
            "https://fcm.googleapis.com:8443/x"})
    void pushAddressMustBelongToABrowserMaker(String endpoint) {
        assertThat(rules.problem(PUSH, subscription(endpoint))).isNotNull();
    }

    @Test
    void realPushAddressesPass() {
        assertThat(rules.problem(PUSH, subscription("https://fcm.googleapis.com/fcm/send/abc"))).isNull();
        assertThat(rules.problem(PUSH, subscription("https://web.push.apple.com/abc"))).isNull();
        assertThat(rules.problem(PUSH, "not json")).isNotNull();
    }

    @Test
    void aNotificationInALogLineShowsNobodysAddress() {
        Notification n = Notification.builder().recipient("sam@example.com").content("Your code is 123456").build();

        assertThat("Could not send " + n).doesNotContain("sam@example.com").doesNotContain("123456");
    }

    @Test
    void oneHomeIsOneVisitor() {
        assertThat(UsageLimits.network("2001:db8:1:1::5")).isEqualTo(UsageLimits.network("2001:db8:1:1:aaaa:bbbb:cccc:dddd"));
        assertThat(UsageLimits.network("2001:db8:1:1::5")).isNotEqualTo(UsageLimits.network("2001:db8:1:2::5"));
        assertThat(UsageLimits.network("::ffff:203.0.113.9")).isEqualTo(UsageLimits.network("203.0.113.9"));
        assertThat(UsageLimits.network("not:an:address")).isEqualTo("not:an:address");
    }

    @Test
    void templatesAreFilledIn() {
        assertThat(TemplateRenderer.render("Hi {{name}}, order {{ order }} is ready", Map.of("name", "$1 Sam", "order", "42")))
                .isEqualTo("Hi $1 Sam, order 42 is ready");
        assertThatThrownBy(() -> TemplateRenderer.render("Hi {{name}}", Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
    }

    private static String subscription(String endpoint) {
        return "{\"endpoint\":\"" + endpoint + "\",\"keys\":{\"p256dh\":\"k\",\"auth\":\"a\"}}";
    }

    @Test
    void everythingThatThePersonDidNotTypeIsMarked() {
        assertThat(Drafts.added("training is at 7", "Training is at 7.")).isEmpty();
        assertThat(Drafts.added("training is at 7", "Training is at 19:00 on Tuesday.")).containsExactly("19:00", "Tuesday");
        assertThat(Drafts.added("the plan is at www.club.ie", "See www.club.ie.")).isEmpty();
        assertThat(Drafts.added("the plan is online", "See https://club.example/plan, or call 0871234567!"))
                .containsExactly("https://club.example/plan", "0871234567");
        assertThat(Drafts.added("bring 17 balls", "Bring 7 balls")).containsExactly("7"); // a part of 17, but not the same
    }

    @Test
    void theStandInWriterPicksAChannel() {
        SimulatedDraftWriter writer = new SimulatedDraftWriter();
        assertThat(writer.write("please tell everybody that the 9:30 class is cancelled").channel()).isEqualTo(SMS);
        assertThat(writer.write("tell the team the new kit is here, 20 euro").channel()).isEqualTo(PUSH);
        assertThat(writer.write("x ".repeat(100)).channel()).isEqualTo(EMAIL);
        assertThat(writer.write("Remind them to bring 2 euro").text()).isEqualTo("Bring 2 euro.");
    }

    @Test
    void aDatabaseThatIsAwayIsNotTheSameAsAWrongQuery() {
        assertThat(DatabaseAwayException.isReasonOf(new CannotCreateTransactionException("x",
                new SQLTransientConnectionException("timed out")))).isTrue();
        assertThat(DatabaseAwayException.isReasonOf(new JpaSystemException(new RuntimeException(
                new SQLException("terminating connection", "57P01"))))).isTrue();
        assertThat(DatabaseAwayException.isReasonOf(new JpaSystemException(new RuntimeException(
                new SQLException("Connection is closed"))))).isTrue();
        assertThat(DatabaseAwayException.isReasonOf(new DataIntegrityViolationException("x",
                new SQLException("duplicate key", "23505")))).isFalse();
        assertThat(DatabaseAwayException.isReasonOf(new RetryableDeliveryException("Twilio did not answer"))).isFalse();
    }
}
