package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.provider.DraftWriter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Tells the page what this copy of the service can do. The page stays in practice mode when nobody answers here. */
@RestController
public class ServiceController {

    /** @param aiDrafts false means that the plain rules write the drafts, see SimulatedDraftWriter */
    public record Service(boolean codeNeeded, String pushKey, Map<String, Boolean> real, boolean aiDrafts) {
    }

    private final Service service;

    public ServiceController(AppSettings settings, Optional<DraftWriter> aiWriter) {
        Map<String, Boolean> real = new TreeMap<>();
        settings.provider().forEach((channel, provider) -> real.put(channel.name(), !"simulated".equals(provider)));
        this.service = new Service(settings.verify().enabled(), settings.push().publicKey(), real, aiWriter.isPresent());
    }

    @GetMapping("/service")
    public Service service() {
        return service;
    }
}
