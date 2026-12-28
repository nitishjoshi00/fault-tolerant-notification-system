package com.nitishjoshi.notificationsystem.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

import java.time.Duration;
import java.util.Map;

/** Shared by the providers that are a plain HTTP call: the timeouts, and one rule for what may be retried. */
final class ProviderHttp {

    private static final Logger log = LoggerFactory.getLogger(ProviderHttp.class);

    private ProviderHttp() {
    }

    static RestClient client(String baseUrl) {
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(2));
        // Long on purpose. After a timeout nobody knows if the message went out, and trying again may send it twice.
        http.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(http).build();
    }

    /**
     * Sends the request and returns the provider's id for the message.
     *
     * @param idField the field of the answer that holds the id
     */
    static String send(String provider, RestClient.RequestHeadersSpec<?> request, String idField) {
        try {
            return request.exchange((sent, answer) -> {
                if (!answer.getStatusCode().is2xxSuccessful()) {
                    throw failure(provider, answer.getStatusCode().value());
                }
                return idIn(answer, idField);
            });
        } catch (ResourceAccessException e) {
            throw new RetryableDeliveryException(provider + " did not answer");
        }
    }

    /** The provider has said yes, so the message is on its way. An answer that we can't read is no reason to send it again. */
    private static String idIn(ConvertibleClientHttpResponse answer, String field) {
        try {
            Map<?, ?> body = answer.bodyTo(Map.class);
            if (body != null && body.get(field) != null) {
                return body.get(field).toString();
            }
        } catch (RuntimeException e) {
            log.warn("The message was accepted, but the answer can't be read: {}", e.toString());
        }
        return "accepted without an id";
    }

    /** 408, 429 and 5xx pass with time. 401 and 403 mean our key is wrong, so keep it for after the fix. The rest is a bad message. */
    static RuntimeException failure(String provider, int status) {
        boolean mayWorkLater = status == 401 || status == 403 || status == 408 || status == 429 || status >= 500;
        String text = provider + " answered " + status;
        return mayWorkLater ? new RetryableDeliveryException(text) : new PermanentDeliveryException(text);
    }
}
