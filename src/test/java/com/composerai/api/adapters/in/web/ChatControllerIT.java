package com.composerai.api.adapters.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import com.composerai.api.ai.AiFunctionCatalogHelper;
import com.composerai.api.application.dto.ChatRequest;
import com.composerai.api.application.usecase.chat.ChatStreamCallbacks;
import com.composerai.api.application.usecase.chat.ExecuteChatUseCase;
import com.composerai.api.application.usecase.chat.StreamChatUseCase;
import com.composerai.api.config.AiFunctionCatalogProperties;
import com.composerai.api.controller.SystemController;
import com.composerai.api.domain.model.ReasoningEffortLevel;
import com.composerai.api.dto.ChatResponse;
import com.composerai.api.testsupport.LogCapture;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest({ChatController.class, SystemController.class})
@Import(ChatControllerIT.TestConfig.class)
class ChatControllerIT {

    private static final String BASE_API_PATH = "/api";
    private static final String CHAT_ENDPOINT = BASE_API_PATH + "/chat";
    private static final String HEALTH_ENDPOINT = BASE_API_PATH + "/health";

    /** Matches @Size(max = 20000) on ChatRequest.emailContext. */
    private static final int EMAIL_CONTEXT_MAX_CHARS = 20_000;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper objectMapper;

    @MockitoBean
    private ExecuteChatUseCase executeChatUseCase;

    @MockitoBean
    private StreamChatUseCase streamChatUseCase;

    @MockitoBean(name = "chatStreamExecutor")
    private Executor chatStreamExecutor;

    @MockitoBean(name = "sseHeartbeatExecutor")
    private ScheduledExecutorService sseHeartbeatExecutor;

    @MockitoBean
    private com.composerai.api.config.OpenAiProperties openAiProperties;

    @MockitoBean
    private com.composerai.api.config.ErrorMessagesProperties errorMessagesProperties;

    @Test
    void healthEndpoint_ShouldReturnOk() throws Exception {
        mockMvc.perform(get(HEALTH_ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status")
                        .value("ok"));
    }

    @Test
    void chatEndpoint_WithEmptyMessage_ShouldReturnBadRequest() throws Exception {
        ChatRequest request = new ChatRequest("", null, 5);

        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void chatEndpoint_WithEmailContextOnly_ShouldSucceed() throws Exception {
        ChatRequest request = new ChatRequest("Hi", null, 5);
        request.setEmailContext("markdown context");

        ChatResponse chatResponse = new ChatResponse("Hi", "conv-1", java.util.List.of(), "answer", "<p>Hi</p>");
        Mockito.when(executeChatUseCase.execute(any())).thenReturn(chatResponse);

        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.response")
                        .value("Hi"));
    }

    @Test
    void chatEndpoint_WithOversizedEmailContext_ShouldReturnBadRequest() throws Exception {
        ChatRequest request = new ChatRequest("Hi", null, 5);
        request.setContextId("ctx-123");
        request.setEmailContext("A".repeat(EMAIL_CONTEXT_MAX_CHARS + 1));

        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @EnumSource(ReasoningEffortLevel.class)
    void chatEndpointAcceptsEveryCanonicalReasoningEffort(ReasoningEffortLevel reasoningEffort) throws Exception {
        ChatResponse chatResponse = new ChatResponse("Hi", "conv-1", java.util.List.of(), "answer", "<p>Hi</p>");
        Mockito.when(executeChatUseCase.execute(any())).thenReturn(chatResponse);

        ChatRequest request = new ChatRequest("Hi", null, 5);
        request.setThinkingEnabled(true);
        request.setThinkingLevel(reasoningEffort);

        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    void chatEndpointRejectsInvalidNonblankReasoningEffort() throws Exception {
        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"message":"Hi","maxResults":5,"thinkingLevel":"turbo"}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("malformed_request")));

        verifyNoInteractions(executeChatUseCase);
    }

    @Test
    void chatEndpoint_ShouldReturnSanitizedHtmlField() throws Exception {
        ChatResponse chatResponse =
                new ChatResponse("**Hi**", "conv-1", java.util.List.of(), "answer", "<p><strong>Hi</strong></p>");
        Mockito.when(executeChatUseCase.execute(any())).thenReturn(chatResponse);

        ChatRequest request = new ChatRequest("Hi", null, 5);

        mockMvc.perform(post(CHAT_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.sanitizedHtml")
                        .value("<p><strong>Hi</strong></p>"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.renderedHtml")
                        .value("<p><strong>Hi</strong></p>"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.response")
                        .value("**Hi**"));
    }

    @Test
    void streamEndpoint_ShouldEmitSanitizedHtmlChunks() throws Exception {
        // Configure openAiProperties mock
        var streamConfig = new com.composerai.api.config.OpenAiProperties.Stream();
        streamConfig.setTimeoutSeconds(120);
        Mockito.when(openAiProperties.getStream()).thenReturn(streamConfig);

        // Mock the heartbeat executor to return a mock ScheduledFuture
        java.util.concurrent.ScheduledFuture<?> mockFuture = Mockito.mock(java.util.concurrent.ScheduledFuture.class);
        Mockito.<java.util.concurrent.ScheduledFuture<?>>when(sseHeartbeatExecutor.scheduleAtFixedRate(
                        any(Runnable.class),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        any(java.util.concurrent.TimeUnit.class)))
                .thenReturn(mockFuture);

        doAnswer(invocation -> {
                    Runnable runnable = invocation.getArgument(0);
                    runnable.run();
                    return null;
                })
                .when(chatStreamExecutor)
                .execute(any(Runnable.class));

        doAnswer(invocation -> {
                    ChatStreamCallbacks callbacks = invocation.getArgument(3);
                    callbacks.onHtmlChunk().accept("<p>Hello <strong>World</strong></p>");
                    callbacks.onReasoning().accept(null);
                    callbacks.onComplete().run();
                    return null;
                })
                .when(streamChatUseCase)
                .execute(
                        any(ChatRequest.class),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        any(ChatStreamCallbacks.class));

        ChatRequest request = new ChatRequest("Summarize", null, 5);

        mockMvc.perform(post(CHAT_ENDPOINT + "/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:rendered_html")))
                .andExpect(content().string(containsString("<strong>World</strong>")))
                .andExpect(content().string(not(containsString("<script>"))));

        Mockito.verify(streamChatUseCase)
                .execute(
                        any(ChatRequest.class),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        any(ChatStreamCallbacks.class));
    }

    @Test
    void streamEndpoint_ShouldSurfaceUnpreservableReasoningIntent() throws Exception {
        var streamConfig = new com.composerai.api.config.OpenAiProperties.Stream();
        streamConfig.setTimeoutSeconds(120);
        Mockito.when(openAiProperties.getStream()).thenReturn(streamConfig);
        Mockito.when(errorMessagesProperties.getStream())
                .thenReturn(new com.composerai.api.config.ErrorMessagesProperties.Stream());

        java.util.concurrent.ScheduledFuture<?> mockFuture = Mockito.mock(java.util.concurrent.ScheduledFuture.class);
        Mockito.<java.util.concurrent.ScheduledFuture<?>>when(sseHeartbeatExecutor.scheduleAtFixedRate(
                        any(Runnable.class),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        any(java.util.concurrent.TimeUnit.class)))
                .thenReturn(mockFuture);

        doAnswer(invocation -> {
                    Runnable runnable = invocation.getArgument(0);
                    runnable.run();
                    return null;
                })
                .when(chatStreamExecutor)
                .execute(any(Runnable.class));

        com.openai.errors.UnprocessableEntityException upstream =
                com.openai.errors.UnprocessableEntityException.builder()
                        .headers(com.openai.core.http.Headers.builder().build())
                        .error(com.openai.models.ErrorObject.builder()
                                .message("no candidate provider can preserve the requested reasoning effort")
                                .code("unpreservable_reasoning_intent")
                                .param(java.util.Optional.empty())
                                .type("invalid_request_error")
                                .build())
                        .build();
        doAnswer(invocation -> {
                    ChatStreamCallbacks callbacks = invocation.getArgument(3);
                    callbacks.onError().accept(new RuntimeException(upstream.getMessage(), upstream));
                    return null;
                })
                .when(streamChatUseCase)
                .execute(
                        any(ChatRequest.class),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        any(ChatStreamCallbacks.class));

        ChatRequest request = new ChatRequest("Summarize", null, 5);

        try (LogCapture controllerLog = LogCapture.of(ChatController.class)) {
            mockMvc.perform(post(CHAT_ENDPOINT + "/stream")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("event:error")))
                    .andExpect(content().string(containsString("reasoning effort is not supported")));

            assertEquals(1, controllerLog.events(Level.WARN).size());
        }
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        AiFunctionCatalogProperties aiFunctionCatalogProperties() {
            return new AiFunctionCatalogProperties();
        }

        @Bean
        AiFunctionCatalogHelper aiFunctionCatalogHelper(AiFunctionCatalogProperties properties) {
            return new AiFunctionCatalogHelper(properties);
        }

        @Bean
        com.composerai.api.config.AppProperties appProperties() {
            return new com.composerai.api.config.AppProperties();
        }
    }
}
