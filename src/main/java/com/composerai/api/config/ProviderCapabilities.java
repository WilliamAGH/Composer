package com.composerai.api.config;

import java.net.URI;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Detects OpenAI-compatible provider type and defines non-generation capabilities.
 *
 * Providers include: OpenAI (official), OpenRouter, Groq, LM Studio, vLLM, llama.cpp, etc.
 * Different providers support different auxiliary features such as tracing and embeddings.
 */
public class ProviderCapabilities {

    private static final Logger logger = LoggerFactory.getLogger(ProviderCapabilities.class);
    private static final String SHARED_GATEWAY_HOST_LABEL = ".llm-gateway.";

    private final ProviderType type;
    private final String baseUrl;

    /**
     * Known OpenAI-compatible provider types.
     */
    public enum ProviderType {
        /** Official OpenAI API - full feature support */
        OPENAI,
        /** Composer's shared OpenAI-compatible gateway */
        SHARED_GATEWAY,
        /** OpenRouter - multi-model router, supports embeddings */
        OPENROUTER,
        /** Groq - fast inference, basic chat only */
        GROQ,
        /** LM Studio - local inference server */
        LM_STUDIO,
        /** vLLM - optimized inference engine */
        VLLM,
        /** llama.cpp - local C++ inference */
        LLAMACPP,
        /** Generic OpenAI-compatible endpoint */
        GENERIC
    }

    private ProviderCapabilities(ProviderType type, String baseUrl) {
        this.type = type;
        this.baseUrl = baseUrl;
    }

    /**
     * Detect provider type from base URL.
     *
     * @param baseUrl the API base URL (e.g., "https://api.openai.com/v1")
     * @return provider capabilities instance
     */
    public static ProviderCapabilities detect(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            logger.info("No base URL provided, assuming OpenAI");
            return new ProviderCapabilities(ProviderType.OPENAI, "https://api.openai.com/v1");
        }

        String normalized = baseUrl.toLowerCase(Locale.ROOT);
        String host = URI.create(normalized.trim()).getHost();
        ProviderType type;

        if (host != null && ("." + host + ".").contains(SHARED_GATEWAY_HOST_LABEL)) {
            type = ProviderType.SHARED_GATEWAY;
        } else if (normalized.contains("api.openai.com")) {
            type = ProviderType.OPENAI;
        } else if (normalized.contains("openrouter.ai")) {
            type = ProviderType.OPENROUTER;
        } else if (normalized.contains("groq.com")) {
            type = ProviderType.GROQ;
        } else if (normalized.contains("localhost") || normalized.contains("127.0.0.1")) {
            // Local servers - could be LM Studio, vLLM, or llama.cpp
            if (normalized.contains(":1234") || normalized.contains("lmstudio")) {
                type = ProviderType.LM_STUDIO;
            } else if (normalized.contains("vllm")) {
                type = ProviderType.VLLM;
            } else if (normalized.contains(":8080") || normalized.contains("llama")) {
                type = ProviderType.LLAMACPP;
            } else {
                type = ProviderType.GENERIC;
            }
        } else {
            type = ProviderType.GENERIC;
        }

        logger.info("Detected provider: {} from baseUrl: {}", type, baseUrl);
        return new ProviderCapabilities(type, baseUrl);
    }

    /**
     * Whether this provider supports OpenAI's tracing/observability features.
     * Only official OpenAI API supports tracing.
     *
     * @return true if tracing is supported
     */
    public boolean supportsTracing() {
        return type == ProviderType.OPENAI;
    }

    /**
     * Whether this provider supports embeddings API.
     * Only OpenAI supports embeddings; most other providers (OpenRouter, Groq, local) don't.
     *
     * @return true if embeddings are supported
     */
    public boolean supportsEmbeddings() {
        return type == ProviderType.OPENAI;
    }

    /**
     * Whether this provider is the official OpenAI endpoint.
     *
     * @return true if this is OpenAI
     */
    public boolean isOpenAI() {
        return type == ProviderType.OPENAI;
    }

    /**
     * Get the provider type.
     *
     * @return provider type enum
     */
    public ProviderType getType() {
        return type;
    }

    /**
     * Get the base URL for this provider.
     *
     * @return base URL string
     */
    public String getBaseUrl() {
        return baseUrl;
    }

    @Override
    public String toString() {
        return String.format(
                "ProviderCapabilities{type=%s, baseUrl=%s, tracing=%s, embeddings=%s}",
                type, baseUrl, supportsTracing(), supportsEmbeddings());
    }
}
