package com.composerai.api.dto;

import com.composerai.api.util.StringUtils;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.List;

public class ChatResponse {

    private String response;
    private String sanitizedHtml;
    private String conversationId;
    private List<EmailContext> emailContext;
    private LocalDateTime timestamp;
    private String intent;
    private String userMessageId;
    private String assistantMessageId;

    public ChatResponse() {}

    // Custom constructors for initialization with timestamp and sanitized HTML
    public ChatResponse(
            String response,
            String conversationId,
            List<EmailContext> emailContext,
            String intent,
            String sanitizedHtml) {
        this.timestamp = LocalDateTime.now();
        this.response = response;
        this.conversationId = conversationId;
        this.emailContext = emailContext;
        this.intent = intent;
        this.sanitizedHtml = StringUtils.safe(sanitizedHtml);
    }

    public ChatResponse(String response, String conversationId, List<EmailContext> emailContext, String intent) {
        this(response, conversationId, emailContext, intent, null);
    }

    public ChatResponse(
            String response,
            String conversationId,
            List<EmailContext> emailContext,
            String intent,
            String sanitizedHtml,
            String userMessageId,
            String assistantMessageId) {
        this.timestamp = LocalDateTime.now();
        this.response = response;
        this.conversationId = conversationId;
        this.emailContext = emailContext;
        this.intent = intent;
        this.sanitizedHtml = StringUtils.safe(sanitizedHtml);
        this.userMessageId = userMessageId;
        this.assistantMessageId = assistantMessageId;
    }

    @JsonProperty("sanitizedHtml")
    public String getSanitizedHtml() {
        return StringUtils.safe(sanitizedHtml);
    }

    @JsonProperty("sanitizedHtml")
    @JsonAlias("renderedHtml")
    public void setSanitizedHtml(String sanitizedHtml) {
        this.sanitizedHtml = StringUtils.safe(sanitizedHtml);
    }

    // Backwards-compatible alias for renderedHtml
    @JsonProperty("renderedHtml")
    public String getRenderedHtml() {
        return getSanitizedHtml();
    }

    public String getResponse() {
        return response;
    }

    public void setResponse(String response) {
        this.response = response;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public List<EmailContext> getEmailContext() {
        return emailContext;
    }

    public void setEmailContext(List<EmailContext> emailContext) {
        this.emailContext = emailContext;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }

    public String getIntent() {
        return intent;
    }

    public void setIntent(String intent) {
        this.intent = intent;
    }

    public String getUserMessageId() {
        return userMessageId;
    }

    public void setUserMessageId(String userMessageId) {
        this.userMessageId = userMessageId;
    }

    public String getAssistantMessageId() {
        return assistantMessageId;
    }

    public void setAssistantMessageId(String assistantMessageId) {
        this.assistantMessageId = assistantMessageId;
    }

    public record EmailContext(
            String emailId,
            String subject,
            String sender,
            String snippet,
            double relevanceScore,
            LocalDateTime emailDate) {}
}
