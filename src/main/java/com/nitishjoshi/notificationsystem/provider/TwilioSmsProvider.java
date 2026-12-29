package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.client.RestClient;

/**
 * Twilio has no idempotency key for texts. If it accepts one and we never hear the answer, because the line broke
 * or because this app died in that moment, the next try sends a second text.
 */
@Component
@ConditionalOnProperty(name = "app.provider.sms", havingValue = "twilio")
@EnableConfigurationProperties(TwilioSmsProvider.Settings.class)
public class TwilioSmsProvider implements ChannelProvider {

    @Validated
    @ConfigurationProperties("app.twilio")
    public record Settings(@NotBlank String url, @NotBlank String accountSid, @NotBlank String authToken, @NotBlank String from,
            @NotNull String statusCallback) {
    }

    private final RestClient http;
    private final Settings settings;

    public TwilioSmsProvider(Settings settings) {
        this.http = ProviderHttp.client(settings.url());
        this.settings = settings;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public String send(Notification n) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", n.getRecipient());
        form.add("From", settings.from());
        form.add("Body", n.getContent());
        if (settings.statusCallback().startsWith("https:")) {
            // "Accepted" isn't "arrived". Twilio calls this address when it knows more, see HookController.
            form.add("StatusCallback", settings.statusCallback());
        }
        return ProviderHttp.send("Twilio", http.post()
                .uri("/2010-04-01/Accounts/{sid}/Messages.json", settings.accountSid())
                .headers(h -> h.setBasicAuth(settings.accountSid(), settings.authToken()))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form), "sid");
    }
}
