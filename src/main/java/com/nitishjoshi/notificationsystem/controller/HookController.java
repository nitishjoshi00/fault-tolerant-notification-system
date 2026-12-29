package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.HookSignatures;
import com.nitishjoshi.notificationsystem.service.Bounces;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Here Resend and Twilio tell us, minutes later, that a message they took never arrived. They may call twice or in
 * the wrong order. That does no harm, because only a SENT message can become BOUNCED.
 */
@RestController
@RequestMapping("/hooks")
public class HookController {

    private static final Logger log = LoggerFactory.getLogger(HookController.class);

    /** Twilio's codes for a number that doesn't exist, can't get texts, or has answered STOP. The others may pass. */
    private static final Set<String> NUMBER_IS_GONE = Set.of("30005", "30006", "21610");

    private final Bounces bounces;
    private final JsonMapper json;
    private final AppSettings.Hooks secrets;
    private final String twilioUrl;

    public HookController(Bounces bounces, JsonMapper json, AppSettings settings) {
        this.bounces = bounces;
        this.json = json;
        this.secrets = settings.hooks();
        this.twilioUrl = settings.site() + "/hooks/twilio";
    }

    /** The body comes as bytes, because the signature is for exactly these bytes and not for the same JSON written differently. */
    @PostMapping("/resend")
    public ResponseEntity<Void> resend(@RequestBody byte[] body,
            @RequestHeader(name = "svix-id", required = false) String id,
            @RequestHeader(name = "svix-timestamp", required = false) String timestamp,
            @RequestHeader(name = "svix-signature", required = false) String signature) {
        if (!HookSignatures.fromResend(secrets.resendSecret(), id, timestamp, signature, body, Instant.now())) {
            return refused("Resend");
        }
        JsonNode event = json.readTree(body);
        JsonNode data = event.path("data");
        String address = data.path("to").path(0).asString("");
        String receipt = data.path("email_id").asString("");
        switch (event.path("type").asString("")) {
            case "email.bounced" -> {
                bounces.cameBack(receipt, "The email came back");
                if ("Permanent".equals(data.path("bounce").path("type").asString(""))) {
                    bounces.gone(NotificationChannel.EMAIL, address, "The email came back");
                }
            }
            // It did arrive, and they pressed "spam". That is a louder no than our own button.
            case "email.complained" -> bounces.gone(NotificationChannel.EMAIL, address, "Marked as spam");
            default -> { }
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/twilio", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> twilio(@RequestParam Map<String, String> form,
            @RequestHeader(name = "X-Twilio-Signature", required = false) String signature) {
        if (!HookSignatures.fromTwilio(secrets.twilioToken(), twilioUrl, form, signature)) {
            return refused("Twilio");
        }
        String status = form.getOrDefault("MessageStatus", "");
        if (status.equals("undelivered") || status.equals("failed")) {
            String code = form.getOrDefault("ErrorCode", "");
            bounces.cameBack(form.getOrDefault("MessageSid", ""), "The text didn't arrive (" + code + ")");
            if (NUMBER_IS_GONE.contains(code)) {
                bounces.gone(NotificationChannel.SMS, form.getOrDefault("To", ""), "The text didn't arrive (" + code + ")");
            }
        }
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<Void> refused(String who) {
        log.warn("A call that claims to be from {} has no good signature", who);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
}
