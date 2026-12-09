package com.composerai.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import com.composerai.api.config.AiFunctionCatalogProperties;
import com.composerai.api.config.AppProperties;
import com.composerai.api.testsupport.LogCapture;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(UiSessionController.class)
@Import(UiSessionControllerTest.TestConfig.class)
class UiSessionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper objectMapper;

    @Autowired
    private UiNonceService uiNonceService;

    private static final long EXPIRED_MINUTES = 16L;

    @Test
    void refreshNonce_returnsValue() throws Exception {
        MockHttpSession session = new MockHttpSession();
        try (LogCapture controllerLog = LogCapture.of(UiSessionController.class)) {
            mockMvc.perform(post("/ui/session/nonce")
                            .header("Origin", "http://localhost:8090")
                            .header("X-UI-Request", "nonce-old")
                            .session(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.uiNonce").isNotEmpty());

            org.junit.jupiter.api.Assertions.assertEquals(
                    1, controllerLog.events(Level.WARN).size());
        }
    }

    @Test
    void refreshNonce_rotatesEachCall() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String firstNonce = requestNonce(session);
        String secondNonce = requestNonce(session);
        org.junit.jupiter.api.Assertions.assertNotEquals(firstNonce, secondNonce);
    }

    @Test
    void validateNonce_rejectsExpiredNonce() {
        MockHttpSession session = new MockHttpSession();
        Instant now = Instant.now();
        // Use a fixed clock to simulate issuance time
        java.time.Clock fixedClock = java.time.Clock.fixed(now, java.time.ZoneId.systemDefault());
        UiNonceService serviceAtIssueTime = new UiNonceService(fixedClock);

        String issuedNonce = serviceAtIssueTime.issueSessionNonce(session);

        // Advance time by EXPIRED_MINUTES to simulate expiration
        java.time.Clock expiredClock = java.time.Clock.offset(fixedClock, Duration.ofMinutes(EXPIRED_MINUTES));
        UiNonceService serviceAtValidationTime = new UiNonceService(expiredClock);

        UiNonceService.UiNonceValidation validation = serviceAtValidationTime.validateNonce(session, issuedNonce);
        org.junit.jupiter.api.Assertions.assertFalse(validation.valid());
        org.junit.jupiter.api.Assertions.assertTrue(validation.expired());
    }

    @Test
    void refreshNonce_rejectsDisallowedOrigin() throws Exception {
        mockMvc.perform(post("/ui/session/nonce").header("Origin", "http://evil.test"))
                .andExpect(status().isForbidden());
    }

    private String requestNonce(MockHttpSession session) throws Exception {
        MvcResult mvcCall = mockMvc.perform(post("/ui/session/nonce")
                        .header("Origin", "http://localhost:8090")
                        .session(session))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bodyNode = objectMapper.readTree(mvcCall.getResponse().getContentAsString());
        return bodyNode.path("uiNonce").asString();
    }

    static class TestConfig {
        @Bean
        AppProperties appProperties() {
            AppProperties properties = new AppProperties();
            properties
                    .getCors()
                    .setAllowedOrigins("http://localhost:8090,http://localhost:5183,https://composer.email");
            return properties;
        }

        @Bean
        UiNonceService uiNonceService() {
            return new UiNonceService();
        }

        @Bean
        AiFunctionCatalogProperties aiFunctionCatalogProperties() {
            return new AiFunctionCatalogProperties();
        }
    }
}
