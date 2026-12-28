package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.provider.email", havingValue = "resend")
public class ResendEmailProvider implements ChannelProvider {

    private final RestClient http;
    private final String apiKey;
    private final String from;

    public ResendEmailProvider(@Value("${app.resend.url}") String url, @Value("${app.resend.api-key}") String apiKey,
            @Value("${app.resend.from}") String from) {
        this.http = ProviderHttp.client(url);
        this.apiKey = apiKey;
        this.from = from;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public String send(Notification n) {
        Map<?, ?> answer = ProviderHttp.call("Resend", () -> http.post().uri("/emails")
                .header("Authorization", "Bearer " + apiKey)
                // If we crash after sending and try again, Resend sees the same key and doesn't send a second email.
                .header("Idempotency-Key", n.getId().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "from", from,
                        "to", List.of(n.getRecipient()),
                        "subject", n.getSubject() == null ? "A message for you" : n.getSubject(),
                        "text", n.getContent()))
                .retrieve().body(Map.class));
        return String.valueOf(answer.get("id"));
    }
}
