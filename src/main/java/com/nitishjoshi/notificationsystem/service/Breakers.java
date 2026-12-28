package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.PermanentDeliveryException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * One circuit breaker per channel. When half of the last 20 calls failed, it stops calling the provider
 * for 5 seconds, then lets 2 calls through to see if it has recovered.
 */
@Component
public class Breakers {

    private final CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
            .slidingWindowSize(20)
            .minimumNumberOfCalls(10)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(5))
            .permittedNumberOfCallsInHalfOpenState(2)
            // A wrong address is the message's fault, the provider is fine.
            .ignoreExceptions(PermanentDeliveryException.class)
            .build());

    public CircuitBreaker of(NotificationChannel channel) {
        return registry.circuitBreaker(channel.name());
    }

    /** CLOSED means calls go through. OPEN means they don't. */
    public String state(NotificationChannel channel) {
        return of(channel).getState().name();
    }
}
