package com.nitishjoshi.notificationsystem.provider;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.function.Supplier;

/** Shared by the providers that are a plain HTTP call: short timeouts, and one rule for what may be retried. */
final class ProviderHttp {

    private ProviderHttp() {
    }

    static RestClient client(String baseUrl) {
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(2));
        http.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(http).build();
    }

    static <T> T call(String provider, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw failure(provider, e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new RetryableDeliveryException(provider + " could not be reached");
        }
    }

    /** 408, 429 and 5xx pass with time. 401 and 403 mean our key is wrong, so keep it for after the fix. The rest is a bad message. */
    static RuntimeException failure(String provider, int status) {
        boolean mayWorkLater = status == 401 || status == 403 || status == 408 || status == 429 || status >= 500;
        String text = provider + " answered " + status;
        return mayWorkLater ? new RetryableDeliveryException(text) : new PermanentDeliveryException(text);
    }
}
