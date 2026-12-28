package com.nitishjoshi.notificationsystem;

import com.jayway.jsonpath.JsonPath;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.ChannelRouter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The rules for strangers: prove the address is yours, and don't overdo it. */
@SpringBootTest(properties = {"app.verify.enabled=true", "app.limits.enabled=true", "app.kafka.partitions=1",
        "app.limits.codes-per-visitor-per-day=6"})
class PublicServiceTest extends RealStack {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    NotificationRepository notifications;

    @MockitoBean
    ChannelRouter channelRouter;

    @Test
    void nothingIsSentToAnAddressThatNobodyConfirmed() throws Exception {
        message("stranger@example.com", null).andExpect(status().isForbidden());
        message("stranger@example.com", "made-up-token").andExpect(status().isForbidden());
    }

    @Test
    void theRightCodeOpensOneAddressAndNoOther() throws Exception {
        askForCode("me@example.com").andExpect(status().isAccepted());
        String code = lastCode("me@example.com");
        String wrong = code.equals("000000") ? "000001" : "000000";

        confirm("me@example.com", wrong).andExpect(status().isForbidden());
        String token = JsonPath.read(confirm("me@example.com", code).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");

        message("me@example.com", token).andExpect(status().isAccepted());
        message("somebody.else@example.com", token).andExpect(status().isForbidden());
        confirm("me@example.com", code).andExpect(status().isForbidden()); // a code works once
    }

    @Test
    void fiveWrongGuessesKillTheCode() throws Exception {
        askForCode("guess@example.com").andExpect(status().isAccepted());
        String code = lastCode("guess@example.com");
        for (int i = 0; i < 5; i++) {
            confirm("guess@example.com", code.equals("111111") ? "222222" : "111111").andExpect(status().isForbidden());
        }
        confirm("guess@example.com", code).andExpect(status().isForbidden());
    }

    @Test
    void oneVisitorCannotSendCodesToAWholeList() throws Exception {
        for (int i = 0; i < 6; i++) {
            askForCodeFrom("203.0.113.9", "list" + i + "@example.com").andExpect(status().isAccepted());
        }
        askForCodeFrom("203.0.113.9", "list7@example.com").andExpect(status().isTooManyRequests());
    }

    @Test
    void aHomeWithIpv6CannotTakeANewAddressForEveryCode() throws Exception {
        for (int i = 1; i <= 6; i++) {
            askForCodeFrom("2001:db8:1:1::" + i, "home" + i + "@example.com").andExpect(status().isAccepted());
        }
        askForCodeFrom("2001:db8:1:1:ffff::7", "home7@example.com").andExpect(status().isTooManyRequests());
        askForCodeFrom("2001:db8:1:2::1", "neighbour@example.com").andExpect(status().isAccepted());
    }

    @Test
    void visitorsDontSeeOtherPeoplesOrders() throws Exception {
        mockMvc.perform(get("/board")).andExpect(status().isOk()).andExpect(jsonPath("$.newest").isEmpty());
        mockMvc.perform(get("/admin/board")).andExpect(status().isUnauthorized());
    }

    @Test
    void thePageIsServedByTheSameApp() throws Exception {
        mockMvc.perform(get("/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/service")).andExpect(status().isOk()).andExpect(jsonPath("$.codeNeeded").value(true))
                .andExpect(jsonPath("$.real.EMAIL").value(false));
    }

    private ResultActions askForCode(String email) throws Exception {
        return askForCodeFrom("198.51.100." + (email.hashCode() & 127), email);
    }

    private ResultActions askForCodeFrom(String ip, String email) throws Exception {
        return mockMvc.perform(post("/verifications").with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }).contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"EMAIL\",\"recipient\":\"%s\"}".formatted(email)));
    }

    private ResultActions confirm(String email, String code) throws Exception {
        return mockMvc.perform(post("/verifications/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"EMAIL\",\"recipient\":\"%s\",\"code\":\"%s\"}".formatted(email, code)));
    }

    private ResultActions message(String email, String token) throws Exception {
        var request = post("/notifications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"EMAIL\",\"recipient\":\"%s\",\"content\":\"Hello\"}".formatted(email));
        return mockMvc.perform(token == null ? request : request.header("X-Recipient-Token", token));
    }

    private String lastCode(String email) {
        String content = notifications.findNewest(30).stream().filter(n -> n.getRecipient().equals(email))
                .findFirst().orElseThrow().getContent();
        assertThat(content).matches("Your code is \\d{6}\\..*");
        return content.substring(13, 19);
    }
}
