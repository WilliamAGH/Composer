package com.composerai.api.application.dto;

import com.composerai.api.application.validation.AiCommandValid;
import com.composerai.api.domain.model.ReasoningEffortLevel;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Canonical chat payload shared by both free-form chat and catalog-driven AI commands.
 * Unknown JSON properties are tolerated so the frontend can attach telemetry fields
 * without breaking server-side validation on older builds.
 */
@AiCommandValid
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatRequest {

    @NotBlank(message = "Message cannot be blank")
    @Size(max = 4000, message = "Message cannot exceed 4000 characters")
    private String message;

    private String conversationId;

    @Min(value = 1, message = "maxResults must be at least 1")
    @Max(value = 20, message = "maxResults cannot exceed 20")
    private int maxResults = 5;

    // Optional: raw email context provided by the client (e.g., parsed markdown)
    @Size(max = 20000, message = "emailContext cannot exceed 20000 characters")
    private String emailContext;

    @Size(max = 200, message = "contextId cannot exceed 200 characters")
    private String contextId;

    // Optional legacy switch. Null means unspecified; explicit false means reasoning effort "none".
    private Boolean thinkingEnabled;

    // Optional: standard gateway thinking/reasoning effort
    private ReasoningEffortLevel thinkingLevel;

    // Optional: Request JSON output instead of rendered HTML
    private boolean jsonOutput = false;

    // Optional: Structured AI command (e.g., compose, summarize, translate, tone, draft)
    @Size(max = 64, message = "aiCommand cannot exceed 64 characters")
    private String aiCommand;

    // Optional: Specific variant (e.g., language code for translate)
    @Size(max = 64, message = "commandVariant cannot exceed 64 characters")
    private String commandVariant;

    // Optional: Structured arguments (tone=formal, targetLanguage=Spanish, etc.)
    private Map<String, String> commandArgs = new LinkedHashMap<>();

    // Optional: Email subject for compose/draft commands
    @Size(max = 500, message = "subject cannot exceed 500 characters")
    private String subject;

    // Optional: Journey metadata for client-side loading overlays
    @Size(max = 64, message = "journeyScope cannot exceed 64 characters")
    private String journeyScope;

    @Size(max = 128, message = "journeyScopeTarget cannot exceed 128 characters")
    private String journeyScopeTarget;

    @Size(max = 320, message = "recipientName cannot exceed 320 characters")
    private String recipientName;

    @Size(max = 320, message = "recipientEmail cannot exceed 320 characters")
    private String recipientEmail;

    public ChatRequest() {}

    // Custom constructor for common test case: message, conversationId, maxResults
    public ChatRequest(String message, String conversationId, int maxResults) {
        this.message = message;
        this.conversationId = conversationId;
        this.maxResults = maxResults;
        this.commandArgs = new LinkedHashMap<>();
    }

    public void setCommandArgs(Map<String, String> commandArgs) {
        this.commandArgs = commandArgs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(commandArgs);
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public int getMaxResults() {
        return maxResults;
    }

    public void setMaxResults(int maxResults) {
        this.maxResults = maxResults;
    }

    public String getEmailContext() {
        return emailContext;
    }

    public void setEmailContext(String emailContext) {
        this.emailContext = emailContext;
    }

    public String getContextId() {
        return contextId;
    }

    public void setContextId(String contextId) {
        this.contextId = contextId;
    }

    public Boolean getThinkingEnabled() {
        return thinkingEnabled;
    }

    public void setThinkingEnabled(Boolean thinkingEnabled) {
        this.thinkingEnabled = thinkingEnabled;
    }

    public ReasoningEffortLevel getThinkingLevel() {
        return thinkingLevel;
    }

    public void setThinkingLevel(ReasoningEffortLevel thinkingLevel) {
        this.thinkingLevel = thinkingLevel;
    }

    public boolean isJsonOutput() {
        return jsonOutput;
    }

    public void setJsonOutput(boolean jsonOutput) {
        this.jsonOutput = jsonOutput;
    }

    public String getAiCommand() {
        return aiCommand;
    }

    public void setAiCommand(String aiCommand) {
        this.aiCommand = aiCommand;
    }

    public String getCommandVariant() {
        return commandVariant;
    }

    public void setCommandVariant(String commandVariant) {
        this.commandVariant = commandVariant;
    }

    public Map<String, String> getCommandArgs() {
        return commandArgs;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getJourneyScope() {
        return journeyScope;
    }

    public void setJourneyScope(String journeyScope) {
        this.journeyScope = journeyScope;
    }

    public String getJourneyScopeTarget() {
        return journeyScopeTarget;
    }

    public void setJourneyScopeTarget(String journeyScopeTarget) {
        this.journeyScopeTarget = journeyScopeTarget;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public void setRecipientName(String recipientName) {
        this.recipientName = recipientName;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public void setRecipientEmail(String recipientEmail) {
        this.recipientEmail = recipientEmail;
    }
}
