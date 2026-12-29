package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.model.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/** Tells a person that something is on the DLQ: always in the log, and in Slack or Discord if a webhook is set. */
@Component
public class DlqAlerter {

    private static final Logger log = LoggerFactory.getLogger(DlqAlerter.class);

    private final String webhookUrl;
    private final RestClient http;

    public DlqAlerter(AppSettings settings) {
        this.webhookUrl = settings.alerts().webhookUrl();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public void alert(Notification n) {
        // No recipient and no content here. Logs and chat rooms are not the place for them.
        String text = "%s notification %s is on the DLQ after %d tries: %s"
                .formatted(n.getChannel(), n.getId(), n.getRetryCount(), n.getLastError());
        log.error(text);
        if (webhookUrl.isBlank() || n.isSimulated()) {
            return;
        }
        try {
            // Slack reads "text", Discord reads "content".
            http.post().uri(webhookUrl).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text, "content", text)).retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("The alert could not be sent: {}", e.toString());
        }
    }
}
