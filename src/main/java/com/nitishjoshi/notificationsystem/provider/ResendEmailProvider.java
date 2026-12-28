package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.provider.email", havingValue = "resend")
@EnableConfigurationProperties(ResendEmailProvider.Settings.class)
public class ResendEmailProvider implements ChannelProvider {

    @Validated
    @ConfigurationProperties("app.resend")
    public record Settings(@NotBlank String url, @NotBlank String apiKey, @NotBlank String from) {
    }

    private final RestClient http;
    private final Settings settings;

    public ResendEmailProvider(Settings settings) {
        this.http = ProviderHttp.client(settings.url());
        this.settings = settings;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public String send(Notification n) {
        return ProviderHttp.send("Resend", http.post().uri("/emails")
                .header("Authorization", "Bearer " + settings.apiKey())
                // If we crash after sending and try again, Resend sees the same key and doesn't send a second email.
                .header("Idempotency-Key", n.getId().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "from", settings.from(),
                        "to", List.of(n.getRecipient()),
                        "subject", n.getSubject() == null ? "A message for you" : n.getSubject(),
                        "text", n.getContent())), "id");
    }
}
