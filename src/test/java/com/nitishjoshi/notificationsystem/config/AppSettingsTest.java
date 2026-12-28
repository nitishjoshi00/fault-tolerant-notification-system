package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.ResendEmailProvider;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/** Starts with the real application.properties, then breaks one value at a time. */
class AppSettingsTest {

    @Configuration
    @EnableConfigurationProperties(AppSettings.class)
    @Import(ResendEmailProvider.class)
    static class JustTheSettings {
    }

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(JustTheSettings.class);

    @Test
    void theSettingsAsTheyAreInTheFileWork() {
        app.run(context -> {
            AppSettings settings = context.getBean(AppSettings.class);
            assertThat(settings.rate().get(NotificationChannel.SMS)).isEqualTo(new AppSettings.Rate(1, 5));
            assertThat(settings.limits().perMonth()).containsEntry(NotificationChannel.SMS, 50L);
            assertThat(settings.retry().allWaitsMs()).isEqualTo(14_000);
        });
    }

    @Test
    void aClaimThatEndsBeforeASlowProviderAnswersIsRefused() {
        startsNotWith("app.delivery.claim-seconds=10", "claim-seconds must be longer");
        startsNotWith("app.delivery.claim-seconds=14", "claim-seconds must be longer");
    }

    @Test
    void aProviderWithoutItsKeyIsRefused() {
        // It used to start, and then every single email failed with "Resend answered 401".
        startsNotWith("app.provider.email=resend", "apiKey");
        app.withPropertyValues("app.provider.email=resend", "app.resend.api-key=re_1", "app.resend.from=me@example.com")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ResendEmailProvider.class));
    }

    @Test
    void aSpeedOfZeroIsRefused() {
        startsNotWith("app.rate.sms.per-second=0", "perSecond");
    }

    private void startsNotWith(String setting, String reason) {
        app.withPropertyValues(setting).run(context -> assertThat(context).getFailure()
                .rootCause().hasMessageContaining(reason));
    }
}
