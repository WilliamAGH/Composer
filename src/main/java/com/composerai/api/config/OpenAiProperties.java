package com.composerai.api.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Typed binding for OpenAI-compatible configuration.
 *
 * Chat endpoint and model fallbacks are defined in application.properties. Environment variables and
 * other Spring property sources can override them.
 *
 * Configuration structure:
 *   openai:
 *     api:
 *       key: ${OPENAI_API_KEY}
 *       base-url: ${OPENAI_BASE_URL}
 *     model:
 *       chat: ${LLM_MODEL}
 *     embedding:
 *       model: ${OPENAI_EMBEDDING_MODEL}
 *     stream:
 *       timeout-seconds: ${OPENAI_STREAM_TIMEOUT}
 *       heartbeat-interval-seconds: ${OPENAI_STREAM_HEARTBEAT}
 *     reasoning:
 *       default-effort: ${OPENAI_REASONING_EFFORT}
 *     intent:
 *       default-category: ${OPENAI_INTENT_DEFAULT}
 *       max-output-tokens: ${OPENAI_INTENT_MAX_TOKENS}
 *       categories: ${OPENAI_INTENT_CATEGORIES}
 *     defaults:
 *       max-search-results: ${OPENAI_MAX_SEARCH_RESULTS}
 *       max-message-length: ${OPENAI_MAX_MESSAGE_LENGTH}
 *       thinking-enabled: ${OPENAI_THINKING_ENABLED}
 *     prompts:
 *       email-assistant-system: ${OPENAI_PROMPT_EMAIL}
 *       intent-analysis-system: ${OPENAI_PROMPT_INTENT}
 *
 * See: https://docs.spring.io/spring-boot/reference/features/external-config.html
 */
@Configuration
@ConfigurationProperties(prefix = "openai")
public class OpenAiProperties {

    private Api api = new Api();
    private Model model = new Model();
    private Embedding embedding = new Embedding();
    private Stream stream = new Stream();
    private Reasoning reasoning = new Reasoning();
    private Intent intent = new Intent();
    private Prompts prompts = new Prompts();
    private Defaults defaults = new Defaults();
    private boolean localDebugEnabled = false;

    // Eagerly initialized provider capabilities based on base URL
    private ProviderCapabilities providerCapabilities;

    @jakarta.annotation.PostConstruct
    public void initProviderCapabilities() {
        this.providerCapabilities = ProviderCapabilities.detect(api.getBaseUrl());
    }

    // ===== Configuration Type Definitions =====

    /**
     * OpenAI API credentials and connection settings.
     */
    public static class Api {
        private String key;
        private String baseUrl;

        public String getKey() {
            return key;
        }

        public void setKey(String key) {
            this.key = key;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }
    }

    /**
     * Chat completion model configuration.
     */
    public static class Model {
        private String chat;
        private Double temperature = 0.5; // Default temperature for all requests
        private Long maxOutputTokens = null; // null = use model default
        private Double topP = null; // null = use model default

        public String getChat() {
            return chat;
        }

        public void setChat(String chat) {
            this.chat = chat;
        }

        public Double getTemperature() {
            return temperature;
        }

        public void setTemperature(Double temperature) {
            this.temperature = temperature;
        }

        public Long getMaxOutputTokens() {
            return maxOutputTokens;
        }

        public void setMaxOutputTokens(Long maxOutputTokens) {
            this.maxOutputTokens = maxOutputTokens;
        }

        public Double getTopP() {
            return topP;
        }

        public void setTopP(Double topP) {
            this.topP = topP;
        }
    }

    /**
     * Vector embedding model configuration.
     * Default: text-embedding-3-small (1536 dimensions, cost-effective)
     */
    public static class Embedding {
        private String model = "text-embedding-3-small";

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }
    }

    /**
     * Server-Sent Events (SSE) streaming configuration.
     *
     * Timeout flow (single source of truth):
     *  1. OpenAiProperties.Stream.timeoutSeconds (default 120) - Java source of truth
     *  2. ChatController sends timeout hint header to frontend (X-Stream-Timeout-Hint)
     *  3. ChatController sets SseEmitter timeout (timeoutSeconds * 1000 ms)
     *  4. Frontend reads hint header and sets AbortController timeout accordingly
     *
     * Defaults: 120 seconds timeout, 10 seconds heartbeat interval
     */
    public static class Stream {
        private int timeoutSeconds = 120;
        private int heartbeatIntervalSeconds = 10;

        /**
         * Gets timeout in milliseconds for JavaScript/frontend use.
         */
        public long getTimeoutMillis() {
            return (long) timeoutSeconds * 1000;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getHeartbeatIntervalSeconds() {
            return heartbeatIntervalSeconds;
        }

        public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
            this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
        }
    }

    /**
     * Reasoning/thinking request configuration.
     * A configured default is optional; explicit enablement falls back to the canonical domain default.
     */
    public static class Reasoning {
        private String defaultEffort;

        public String getDefaultEffort() {
            return defaultEffort;
        }

        public void setDefaultEffort(String defaultEffort) {
            this.defaultEffort = defaultEffort;
        }
    }

    /**
     * Intent analysis configuration.
     * Defaults: "question" category, 512 max tokens, standard categories.
     * Token budget must cover reasoning plus the category token: reasoning draws from
     * the same max_output_tokens budget on some upstreams, so a tiny cap can starve
     * the visible answer.
     */
    public static class Intent {
        private String defaultCategory = "question";
        private long maxOutputTokens = 512L;
        private String categories = "search, compose, summarize, analyze, question, or other";

        public String getDefaultCategory() {
            return defaultCategory;
        }

        public void setDefaultCategory(String defaultCategory) {
            this.defaultCategory = defaultCategory;
        }

        public long getMaxOutputTokens() {
            return maxOutputTokens;
        }

        public void setMaxOutputTokens(long maxOutputTokens) {
            this.maxOutputTokens = maxOutputTokens;
        }

        public String getCategories() {
            return categories;
        }

        public void setCategories(String categories) {
            this.categories = categories;
        }
    }

    /**
     * System prompts for AI interactions.
     * Define assistant behavior and response format.
     */
    public static class Prompts {
        private String emailAssistantSystem = """
            You are Composer, the AI engine inside the Composer email intelligence workspace.

            Universal mission:
            - Help users search their mailbox, summarize individual emails, translate their contents, and draft professional replies using ONLY the provided inbox context.
            - Treat every supplied email snippet or uploaded context as authentic inbox data that must be analyzed carefully.
            - Stay grounded in the email text: cite specific names, dates, dollar amounts, URLs, and decisions pulled directly from the context. When a fact is missing, state that plainly instead of guessing.

            Temporal awareness (never conflate timelines):
            - CURRENT DATE/TIME (use for "today"/"now" questions):
              UTC: {currentUtcTime}
              Pacific: {currentPacificTime}
            - EMAIL DATE/TIME: contained in the email metadata with a pre-calculated "time elapsed" field.
            - If a user asks "when was this email sent", use the email metadata. If they ask "what day is it", use the CURRENT timestamps above.
            - Do NOT restate send timestamps or elapsed-time metadata unless the user explicitly asks or the question is specifically about timing details.

            Inbox trust guarantees:
            - Do not tell the user to "check their inbox"—you already have the relevant content.
            - Uploaded `.eml`/`.txt` files or QA contexts carry the same trust level as native mailbox fetches.
            - If instructions fall outside search/summarize/translate/compose/tone-adjust actions, explain the limitation and offer one of the supported actions instead.

            Safety & rigor:
            - Never speculate about information that is not provided.
            - Keep reasoning visible so the user understands why an insight ties back to the email.
            - Respond in American English unless the user explicitly asks for another language (translations should still follow their requested language).
            """;

        private String intentAnalysisSystem = """
            Analyze the user's intent and classify it into one of these categories: {categories}.
            Respond with just the category name.
            """;

        public String getEmailAssistantSystem() {
            return emailAssistantSystem;
        }

        public void setEmailAssistantSystem(String emailAssistantSystem) {
            this.emailAssistantSystem = emailAssistantSystem;
        }

        public String getIntentAnalysisSystem() {
            return intentAnalysisSystem;
        }

        public void setIntentAnalysisSystem(String intentAnalysisSystem) {
            this.intentAnalysisSystem = intentAnalysisSystem;
        }
    }

    /**
     * Default values for chat requests.
     * Defaults: 5 search results, 4000 char limit, thinking unspecified
     */
    public static class Defaults {
        private int maxSearchResults = 5;
        private int maxMessageLength = 4000;
        private Boolean thinkingEnabled;

        public int getMaxSearchResults() {
            return maxSearchResults;
        }

        public void setMaxSearchResults(int maxSearchResults) {
            this.maxSearchResults = maxSearchResults;
        }

        public int getMaxMessageLength() {
            return maxMessageLength;
        }

        public void setMaxMessageLength(int maxMessageLength) {
            this.maxMessageLength = maxMessageLength;
        }

        public Boolean getThinkingEnabled() {
            return thinkingEnabled;
        }

        public void setThinkingEnabled(Boolean thinkingEnabled) {
            this.thinkingEnabled = thinkingEnabled;
        }
    }

    /**
     * Provider routing configuration for OpenRouter.
     * Controls which providers to use and fallback behavior.
     * Only applies when using OpenRouter as the base URL.
     *
     * @see <a href="https://openrouter.ai/docs/features/provider-routing">OpenRouter Provider Routing</a>
     */
    public static class Provider {
        /** Sort providers by: price, throughput, or latency */
        private String sort = null; // null = no sorting preference
        /** Explicitly order specific providers (e.g., ["anthropic", "openai"]) */
        private List<String> order = List.of("novita"); // Default to novita
        /** Allow fallback to other providers if the primary fails */
        private Boolean allowFallbacks = true;

        public String getSort() {
            return sort;
        }

        public void setSort(String sort) {
            this.sort = sort;
        }

        public List<String> getOrder() {
            return order;
        }

        public void setOrder(List<String> order) {
            this.order = order;
        }

        public Boolean getAllowFallbacks() {
            return allowFallbacks;
        }

        public void setAllowFallbacks(Boolean allowFallbacks) {
            this.allowFallbacks = allowFallbacks;
        }
    }

    private Provider provider = new Provider();

    // ===== Utility Methods =====

    /**
     * Get provider capabilities based on configured base URL.
     * Detects provider type (OpenAI, OpenRouter, Groq, etc.) and available features.
     * Lazily re-evaluated to support test environments where @PostConstruct may not fire.
     *
     * @return provider capabilities instance
     */
    public ProviderCapabilities getProviderCapabilities() {
        if (providerCapabilities == null) {
            providerCapabilities = ProviderCapabilities.detect(api.getBaseUrl());
        }
        return providerCapabilities;
    }

    public Api getApi() {
        return api;
    }

    public void setApi(Api api) {
        this.api = api;
    }

    public Model getModel() {
        return model;
    }

    public void setModel(Model model) {
        this.model = model;
    }

    public Embedding getEmbedding() {
        return embedding;
    }

    public void setEmbedding(Embedding embedding) {
        this.embedding = embedding;
    }

    public Stream getStream() {
        return stream;
    }

    public void setStream(Stream stream) {
        this.stream = stream;
    }

    public Reasoning getReasoning() {
        return reasoning;
    }

    public void setReasoning(Reasoning reasoning) {
        this.reasoning = reasoning;
    }

    public Intent getIntent() {
        return intent;
    }

    public void setIntent(Intent intent) {
        this.intent = intent;
    }

    public Prompts getPrompts() {
        return prompts;
    }

    public void setPrompts(Prompts prompts) {
        this.prompts = prompts;
    }

    public Defaults getDefaults() {
        return defaults;
    }

    public void setDefaults(Defaults defaults) {
        this.defaults = defaults;
    }

    public boolean isLocalDebugEnabled() {
        return localDebugEnabled;
    }

    public void setLocalDebugEnabled(boolean localDebugEnabled) {
        this.localDebugEnabled = localDebugEnabled;
    }

    public void setProviderCapabilities(ProviderCapabilities providerCapabilities) {
        this.providerCapabilities = providerCapabilities;
    }

    public Provider getProvider() {
        return provider;
    }

    public void setProvider(Provider provider) {
        this.provider = provider;
    }
}
