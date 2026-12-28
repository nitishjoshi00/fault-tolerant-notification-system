package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;

/** Twilio has no idempotency key for texts. A crash in the moment between sending and saving can mean a second text. */
@Component
@ConditionalOnProperty(name = "app.provider.sms", havingValue = "twilio")
public class TwilioSmsProvider implements ChannelProvider {

    private final RestClient http;
    private final String accountSid;
    private final String authToken;
    private final String from;

    public TwilioSmsProvider(@Value("${app.twilio.url}") String url,
            @Value("${app.twilio.account-sid}") String accountSid,
            @Value("${app.twilio.auth-token}") String authToken,
            @Value("${app.twilio.from}") String from) {
        this.http = ProviderHttp.client(url);
        this.accountSid = accountSid;
        this.authToken = authToken;
        this.from = from;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public String send(Notification n) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", n.getRecipient());
        form.add("From", from);
        form.add("Body", n.getContent());
        Map<?, ?> answer = ProviderHttp.call("Twilio", () -> http.post()
                .uri("/2010-04-01/Accounts/{sid}/Messages.json", accountSid)
                .headers(h -> h.setBasicAuth(accountSid, authToken))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve().body(Map.class));
        return String.valueOf(answer.get("sid"));
    }
}
