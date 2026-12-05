package com.composerai.api.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    private static final int MAX_IPV4_OCTET = 255;
    private static final int IPV4_OCTET_GROUPS = 3;
    private static final int BRACKETED_HOST_MIN_LENGTH = 3;
    private static final Pattern IPV4_LOOPBACK_PATTERN =
            Pattern.compile("^127\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");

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

        String trimmed = baseUrl.trim();
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        URI uri = parseUri(trimmed);
        String scheme = uri != null && uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : null;
        String host = uri != null && uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : null;
        ProviderType type;

        if ("https".equals(scheme) && host != null && ("." + host + ".").contains(SHARED_GATEWAY_HOST_LABEL)) {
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
     * Validates that a configured OpenAI-compatible base URL is well-formed and uses HTTPS,
     * allowing plaintext HTTP only for explicit loopback addresses.
     *
     * @param baseUrl configured base URL, or null/blank for the HTTPS default
     */
    public static void requireSafeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return;
        }
        URI uri;
        try {
            uri = new URI(baseUrl.trim());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Configured OpenAI base URL is invalid", e);
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Configured OpenAI base URL must include a host");
        }
        if ("https".equalsIgnoreCase(scheme)) {
            return;
        }
        if ("http".equalsIgnoreCase(scheme) && isLoopbackHost(host)) {
            return;
        }
        throw new IllegalArgumentException("Non-loopback OpenAI base URL must use HTTPS");
    }

    private static URI parseUri(String raw) {
        try {
            return new URI(raw);
        } catch (URISyntaxException e) {
            logger.debug("Malformed OpenAI base URL configured", e);
            return null;
        }
    }

    private static boolean isLoopbackHost(String host) {
        String candidate = host.trim();
        if (candidate.startsWith("[") && candidate.endsWith("]") && candidate.length() >= BRACKETED_HOST_MIN_LENGTH) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        String normalized = candidate.toLowerCase(Locale.ROOT);
        if ("localhost".equals(normalized) || "::1".equals(normalized) || "0:0:0:0:0:0:0:1".equals(normalized)) {
            return true;
        }
        Matcher matcher = IPV4_LOOPBACK_PATTERN.matcher(normalized);
        if (!matcher.matches()) {
            return false;
        }
        for (int group = 1; group <= IPV4_OCTET_GROUPS; group++) {
            if (Integer.parseInt(matcher.group(group)) > MAX_IPV4_OCTET) {
                return false;
            }
        }
        return true;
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
