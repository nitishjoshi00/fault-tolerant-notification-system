package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Subscription;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.security.GeneralSecurityException;
import java.security.Security;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Browser push. The recipient is the subscription JSON that the browser gave us when the visitor said yes. */
@Component
@ConditionalOnProperty(name = "app.provider.push", havingValue = "webpush")
@EnableConfigurationProperties(WebPushProvider.Settings.class)
public class WebPushProvider implements ChannelProvider {

    @Validated
    @ConfigurationProperties("app.push")
    public record Settings(@NotBlank String publicKey, @NotBlank String privateKey, @NotBlank String subject) {
    }

    private final PushService pushService;
    private final JsonMapper json;

    public WebPushProvider(JsonMapper json, Settings settings) throws GeneralSecurityException {
        Security.addProvider(new BouncyCastleProvider());
        this.json = json;
        this.pushService = new PushService(settings.publicKey(), settings.privateKey(), settings.subject());
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.PUSH;
    }

    @Override
    @SuppressWarnings("deprecation")
    public String send(Notification n) {
        int status;
        try {
            Subscription browser = json.readValue(n.getRecipient(), Subscription.class);
            String payload = json.writeValueAsString(Map.of(
                    "id", n.getId().toString(),
                    "title", n.getSubject() == null ? "A message for you" : n.getSubject(),
                    "body", n.getContent()));
            // The library's own send() has no time limit, and a claim lasts only 13 seconds.
            status = pushService.sendAsync(new nl.martijndwars.webpush.Notification(browser, payload), Encoding.AES128GCM)
                    .get(5, TimeUnit.SECONDS).getStatusLine().getStatusCode();
        } catch (JacksonException | GeneralSecurityException e) {
            throw new PermanentDeliveryException("The push subscription can't be read");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RetryableDeliveryException("Interrupted while sending the push");
        } catch (Exception e) {
            throw new RetryableDeliveryException("The push service could not be reached");
        }
        if (status == 404 || status == 410) {
            throw new AddressGoneException("They switched push off in their browser");
        }
        if (status >= 300) {
            throw ProviderHttp.failure("The push service", status);
        }
        return "push-" + n.getId();
    }
}
