package com.composerai.api.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProviderCapabilitiesTest {

    @Test
    void detectsOpenAiEndpoint() {
        ProviderCapabilities capabilities = ProviderCapabilities.detect("https://api.openai.com/v1");

        assertEquals(ProviderCapabilities.ProviderType.OPENAI, capabilities.getType());
    }

    @Test
    void detectsOpenRouterEndpoint() {
        ProviderCapabilities capabilities = ProviderCapabilities.detect("https://openrouter.ai/api/v1");

        assertEquals(ProviderCapabilities.ProviderType.OPENROUTER, capabilities.getType());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://api.llm-gateway.example.com/v1",
                " https://LLM-GATEWAY.example.test:8443/v1 ",
                "https://llm-gateway/v1"
            })
    void detectsSharedGatewayHostnameLabelOverHttps(String baseUrl) {
        assertEquals(
                ProviderCapabilities.ProviderType.SHARED_GATEWAY,
                ProviderCapabilities.detect(baseUrl).getType());
        assertDoesNotThrow(() -> ProviderCapabilities.requireSafeBaseUrl(baseUrl));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://api.llm-gateway.example.com/v1",
                "http://llm-gateway/v1",
                "https://models.example.test/v1",
                "https://not-llm-gateway.example.test/v1",
                "https://models.example.test/llm-gateway.example.com/v1",
                "https://llm-gateway.example.com@models.example.test/v1",
                "https://bad url/v1"
            })
    void keepsNonHttpsOrNonGatewayUrlsOutOfSharedGatewayWithoutThrowing(String baseUrl) {
        assertEquals(
                ProviderCapabilities.ProviderType.GENERIC,
                ProviderCapabilities.detect(baseUrl).getType());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://api.openai.com/v1",
                "http://localhost:1234/v1",
                "http://127.0.0.1:8080/v1",
                "http://[::1]:8080/v1"
            })
    void acceptsHttpsAndLoopbackBaseUrls(String baseUrl) {
        assertDoesNotThrow(() -> ProviderCapabilities.requireSafeBaseUrl(baseUrl));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://api.llm-gateway.example.com/v1",
                "http://api.example.com/v1",
                "https://bad url/v1",
                "ftp://api.example.com/v1"
            })
    void rejectsNonLoopbackHttpAndMalformedBaseUrls(String baseUrl) {
        assertThrows(IllegalArgumentException.class, () -> ProviderCapabilities.requireSafeBaseUrl(baseUrl));
    }

    @ParameterizedTest
    @CsvSource({"http://localhost:1234/v1, LM_STUDIO", "http://127.0.0.1:8080/v1, LLAMACPP"})
    void detectsLocalEndpoint(String baseUrl, ProviderCapabilities.ProviderType expectedType) {
        assertEquals(expectedType, ProviderCapabilities.detect(baseUrl).getType());
    }

    @Test
    void detectsGroqEndpoint() {
        ProviderCapabilities capabilities = ProviderCapabilities.detect("https://api.groq.com/openai/v1");

        assertEquals(ProviderCapabilities.ProviderType.GROQ, capabilities.getType());
    }
}
