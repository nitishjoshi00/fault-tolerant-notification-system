package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

/** Turns down a recipient that can never work before it costs a ticket. */
@Component
public class RecipientRules {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>,;]{1,64}@[^\\s@<>,;]+\\.[^\\s@<>,;.]{2,}");
    /** Irish mobiles only. Texts to other countries can cost many times more. */
    private static final Pattern IRISH_MOBILE = Pattern.compile("\\+3538\\d{8}");
    /**
     * A push subscription holds a web address that this server will call. Only the browsers' own push services
     * are allowed, otherwise anyone could make the server call any address they like.
     */
    private static final List<String> PUSH_HOSTS = List.of("fcm.googleapis.com", "push.services.mozilla.com",
            "notify.windows.com", "push.apple.com");

    private final ObjectMapper json;

    public RecipientRules(ObjectMapper json) {
        this.json = json;
    }

    /** Returns what is wrong, or null if it is fine. */
    public String problem(NotificationChannel channel, String recipient) {
        return switch (channel) {
            case EMAIL -> recipient.length() <= 254 && EMAIL.matcher(recipient).matches()
                    ? null : "That doesn't look like an email address";
            case SMS -> IRISH_MOBILE.matcher(recipient).matches()
                    ? null : "Use an Irish mobile number like +353871234567";
            case PUSH -> isPushSubscription(recipient)
                    ? null : "That isn't a push subscription from a browser";
        };
    }

    private boolean isPushSubscription(String recipient) {
        try {
            JsonNode subscription = json.readTree(recipient);
            URI endpoint = URI.create(subscription.path("endpoint").asText());
            String host = String.valueOf(endpoint.getHost());
            return "https".equals(endpoint.getScheme())
                    && endpoint.getPort() == -1
                    && PUSH_HOSTS.stream().anyMatch(allowed -> host.equals(allowed) || host.endsWith("." + allowed))
                    && !subscription.path("keys").path("p256dh").asText().isEmpty()
                    && !subscription.path("keys").path("auth").asText().isEmpty();
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return false;
        }
    }
}
