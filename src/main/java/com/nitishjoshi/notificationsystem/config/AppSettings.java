package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Everything that starts with "app." in application.properties. A value that is missing or can't work stops
 * the app while it starts, with a line that says which one, and not at night with a message in its hands.
 *
 * The keys of Resend, Twilio and web push are next to their providers, because they only matter if those are used.
 */
@Validated
@ConfigurationProperties("app")
public record AppSettings(
        @Min(1) int keepDays,
        @NotNull @Valid Kafka kafka,
        @NotNull @Valid Retry retry,
        @NotNull @Valid Delivery delivery,
        @NotNull @Valid Rescue rescue,
        @NotNull Map<NotificationChannel, @Valid Rate> rate,
        @NotNull @Valid Limits limits,
        @NotNull Map<NotificationChannel, String> provider,
        @NotNull @Valid Push push,
        @NotNull @Valid Verify verify,
        @NotNull @Valid Admin admin,
        @NotNull @Valid Alerts alerts,
        @NotNull @Valid Web web) {

    /** The longest a provider may take: 2 seconds to connect and 10 to answer. See ProviderHttp. */
    private static final int SLOWEST_PROVIDER_SECONDS = 12;

    public record Kafka(@Min(1) int partitions) {
    }

    public record Retry(@Min(2) int attempts, @Min(1) long firstWaitMs) {

        /** With 4 tries and a first wait of 2 seconds: 2 + 4 + 8. */
        long allWaitsMs() {
            return firstWaitMs * ((1L << (attempts - 1)) - 1);
        }
    }

    public record Delivery(@Min(1) int claimSeconds) {
    }

    public record Rescue(@Min(1) int afterMinutes) {
    }

    public record Rate(@Min(1) int perSecond, @Min(1) int burst) {
    }

    public record Limits(boolean enabled, @Min(1) long perRecipientPerDay, @Min(1) long codesPerVisitorPerDay,
            @NotNull Map<NotificationChannel, @Min(0) Long> perMonth) {
    }

    /** The public half of the key pair. The page needs it to ask the browser for permission. */
    public record Push(@NotNull String publicKey) {
    }

    public record Verify(boolean enabled) {
    }

    /** Empty means that nobody gets into /admin. */
    public record Admin(@NotNull String key) {
    }

    public record Alerts(@NotNull String webhookUrl) {
    }

    public record Web(@NotNull String origin) {
    }

    @AssertTrue(message = "app.delivery.claim-seconds must be longer than the slowest provider (12 s), or a second "
            + "consumer sends the same message, and shorter than all the retry waits together, or it ends on the DLQ")
    public boolean isClaimLongEnoughAndNotTooLong() {
        return delivery == null || retry == null
                || delivery.claimSeconds() > SLOWEST_PROVIDER_SECONDS && delivery.claimSeconds() * 1000L < retry.allWaitsMs();
    }

    @AssertTrue(message = "app.rate, app.limits.per-month and app.provider each need a value for email, sms and push")
    public boolean isEveryChannelThere() {
        Set<NotificationChannel> all = Set.of(NotificationChannel.values());
        return rate == null || provider == null || limits == null || limits.perMonth() == null
                || Stream.of(rate, provider, limits.perMonth()).allMatch(map -> map.keySet().containsAll(all));
    }
}
