package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.service.Verifications;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Tells the page what this copy of the service can do. The page stays in practice mode when nobody answers here. */
@RestController
public class ServiceController {

    public record Service(boolean codeNeeded, String pushKey, Map<String, Boolean> real) {
    }

    private final Service service;

    public ServiceController(Verifications verifications,
            @Value("${app.push.public-key}") String pushKey,
            @Value("${app.provider.email}") String email,
            @Value("${app.provider.sms}") String sms,
            @Value("${app.provider.push}") String push) {
        this.service = new Service(verifications.isEnabled(), pushKey,
                Map.of("EMAIL", isReal(email), "SMS", isReal(sms), "PUSH", isReal(push)));
    }

    @GetMapping("/service")
    public Service service() {
        return service;
    }

    private static boolean isReal(String provider) {
        return !"simulated".equals(provider);
    }
}
