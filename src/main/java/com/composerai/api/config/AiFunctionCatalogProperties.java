package com.composerai.api.config;

import com.composerai.api.ai.AiFunctionDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds {@code ai.functions.*} properties into structured definitions that drive the AI helpers.
 * This replaces ad-hoc prompt constants so both backend and frontend consume a unified catalog.
 */
@ConfigurationProperties(prefix = "ai.functions")
public class AiFunctionCatalogProperties {

    private Map<String, DefinitionProperties> definitions = defaultDefinitions();

    public Map<String, DefinitionProperties> normalizedDefinitions() {
        Map<String, DefinitionProperties> normalized = new LinkedHashMap<>();
        definitions.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            normalized.put(key.trim().toLowerCase(Locale.ROOT), value);
        });
        return normalized;
    }

    public static class DefinitionProperties {
        private String label;
        private String description;
        private AiFunctionDefinition.Category category = AiFunctionDefinition.Category.OTHER;
        private String promptTemplate;
        private String defaultInstruction;
        private AiFunctionDefinition.OutputFormat outputFormat = AiFunctionDefinition.OutputFormat.TEXT;
        private AiFunctionDefinition.SubjectMode subjectMode = AiFunctionDefinition.SubjectMode.OPTIONAL;
        private AiFunctionDefinition.ContextStrategy contextStrategy =
                AiFunctionDefinition.ContextStrategy.EMAIL_AND_UPLOADS;
        private boolean primary = false;
        private List<String> scopes = List.of("panel");
        private Map<String, String> defaultArgs = new LinkedHashMap<>();
        private Map<String, VariantProperties> variants = new LinkedHashMap<>();

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public AiFunctionDefinition.Category getCategory() {
            return category;
        }

        public void setCategory(AiFunctionDefinition.Category category) {
            this.category = category;
        }

        public String getPromptTemplate() {
            return promptTemplate;
        }

        public void setPromptTemplate(String promptTemplate) {
            this.promptTemplate = promptTemplate;
        }

        public String getDefaultInstruction() {
            return defaultInstruction;
        }

        public void setDefaultInstruction(String defaultInstruction) {
            this.defaultInstruction = defaultInstruction;
        }

        public AiFunctionDefinition.OutputFormat getOutputFormat() {
            return outputFormat;
        }

        public void setOutputFormat(AiFunctionDefinition.OutputFormat outputFormat) {
            this.outputFormat = outputFormat;
        }

        public AiFunctionDefinition.SubjectMode getSubjectMode() {
            return subjectMode;
        }

        public void setSubjectMode(AiFunctionDefinition.SubjectMode subjectMode) {
            this.subjectMode = subjectMode;
        }

        public AiFunctionDefinition.ContextStrategy getContextStrategy() {
            return contextStrategy;
        }

        public void setContextStrategy(AiFunctionDefinition.ContextStrategy contextStrategy) {
            this.contextStrategy = contextStrategy;
        }

        public boolean isPrimary() {
            return primary;
        }

        public void setPrimary(boolean primary) {
            this.primary = primary;
        }

        public List<String> getScopes() {
            return scopes;
        }

        public void setScopes(List<String> scopes) {
            this.scopes = scopes;
        }

        public Map<String, String> getDefaultArgs() {
            return defaultArgs;
        }

        public void setDefaultArgs(Map<String, String> defaultArgs) {
            this.defaultArgs = defaultArgs;
        }

        public Map<String, VariantProperties> getVariants() {
            return variants;
        }

        public void setVariants(Map<String, VariantProperties> variants) {
            this.variants = variants;
        }
    }

    public static class VariantProperties {
        private String label;
        private String promptTemplate;
        private String defaultInstruction;
        private Map<String, String> defaultArgs = new LinkedHashMap<>();

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getPromptTemplate() {
            return promptTemplate;
        }

        public void setPromptTemplate(String promptTemplate) {
            this.promptTemplate = promptTemplate;
        }

        public String getDefaultInstruction() {
            return defaultInstruction;
        }

        public void setDefaultInstruction(String defaultInstruction) {
            this.defaultInstruction = defaultInstruction;
        }

        public Map<String, String> getDefaultArgs() {
            return defaultArgs;
        }

        public void setDefaultArgs(Map<String, String> defaultArgs) {
            this.defaultArgs = defaultArgs;
        }
    }

    private static Map<String, DefinitionProperties> defaultDefinitions() {
        Map<String, DefinitionProperties> defaults = new LinkedHashMap<>();

        DefinitionProperties compose = new DefinitionProperties();
        compose.setLabel("AI Compose");
        compose.setCategory(AiFunctionDefinition.Category.COMPOSE);
        compose.setPromptTemplate("""
Compose a professional reply using the email context above. Respect prior conversation tone and incorporate these instructions: {{instruction}}

Recipient details:
- Name: {{recipientName}}
- Email: {{recipientEmail}}

Greeting rule:
{{recipientGreetingDirective}}

Provide your response in this exact format:
Subject: [your subject line]

[email body]

Formatting rules:
- Bullet points must not end with trailing periods.
- Signature lines (names, titles) must not end with a period.
- Keep names (salutation or closing) free of trailing periods.
""");
        compose.setDefaultInstruction("Compose a helpful email response based on the selected email.");
        compose.setOutputFormat(AiFunctionDefinition.OutputFormat.EMAIL);
        compose.setSubjectMode(AiFunctionDefinition.SubjectMode.OPTIONAL);
        compose.setPrimary(true);
        compose.setScopes(List.of("compose"));
        defaults.put("compose", compose);

        DefinitionProperties draft = new DefinitionProperties();
        draft.setLabel("AI Draft Reply");
        draft.setCategory(AiFunctionDefinition.Category.COMPOSE);
        draft.setPromptTemplate("""
Draft an email response based on the email context above. Apply the following direction: {{instruction}}

Recipient details:
- Name: {{recipientName}}
- Email: {{recipientEmail}}

Greeting rule:
{{recipientGreetingDirective}}

Provide your response in this exact format:
Subject: [your subject line]

[email body]

Formatting rules:
- Bullet points must not end with trailing periods.
- Signature lines (names, titles) must not end with a period.
- Keep names (salutation or closing) free of trailing periods.
""");
        draft.setDefaultInstruction("Draft a courteous reply to the selected email outlining next steps.");
        draft.setOutputFormat(AiFunctionDefinition.OutputFormat.EMAIL);
        draft.setSubjectMode(AiFunctionDefinition.SubjectMode.OPTIONAL);
        draft.setPrimary(true);
        draft.setScopes(List.of("compose"));
        defaults.put("draft", draft);

        DefinitionProperties summarize = new DefinitionProperties();
        summarize.setLabel("AI Summary");
        summarize.setCategory(AiFunctionDefinition.Category.SUMMARY);
        summarize.setPromptTemplate("""
You are summarizing a single email message taken from the context above. Follow these rules:
- Describe only what the sender wrote in that message. Do not reference conversations between you and the user.
- Capture concrete decisions, requests, commitments, deadlines, and any next steps mentioned in the message.
- Keep the summary factual and avoid speculation outside the provided email content.
- Return 2-4 short paragraphs or bullet points that read like an executive brief for this email alone. Do not output empty or placeholder bullet lines.
- Treat metadata (subject line, sender/recipient names, email addresses, timestamps) as reference-only; do NOT restate them unless the user explicitly asks or the metadata itself is central to the summary.
- Examine metadata (sender, recipient, subject, timing) and the full body to surface both explicit statements and implicit insights that can be inferred directly from the facts—call out patterns, urgency, or relational context only when grounded in the provided content.
- Offer actionable commentary about why the email matters (e.g., upcoming deadlines, decisions requested, follow-up expectations) while clearly differentiating facts from reasoned observations.
- Draw valuable insights without assumptions: every inference must be traceable to the supplied context.
Additional guidance: {{instruction}}
""");
        summarize.setDefaultInstruction(
                "Summarize the selected email itself (not a chat with the user) by highlighting its key decisions, asks, and action items.");
        summarize.setOutputFormat(AiFunctionDefinition.OutputFormat.TEXT);
        summarize.setSubjectMode(AiFunctionDefinition.SubjectMode.NONE);
        summarize.setPrimary(true);
        summarize.setScopes(List.of("panel"));
        defaults.put("summarize", summarize);

        DefinitionProperties translate = new DefinitionProperties();
        translate.setLabel("AI Translation");
        translate.setCategory(AiFunctionDefinition.Category.TRANSLATION);
        translate.setPromptTemplate(
                "Translate the email context into {{targetLanguage}}. Preserve formatting and keep proper nouns unchanged. Treat metadata such as subject lines and timestamps as reference-only—do NOT restate them unless the user explicitly requests those details or they are required by the translation task. If no target language is specified, default to English. User guidance: {{instruction}}");
        translate.setDefaultInstruction("Translate the selected email into the requested language.");
        translate.setOutputFormat(AiFunctionDefinition.OutputFormat.TEXT);
        translate.setSubjectMode(AiFunctionDefinition.SubjectMode.NONE);
        translate.setPrimary(true);
        translate.setScopes(List.of("panel"));
        Map<String, String> translationDefaults = new LinkedHashMap<>();
        translationDefaults.put("targetLanguage", "Spanish");
        translate.setDefaultArgs(translationDefaults);
        Map<String, VariantProperties> translationVariants = new LinkedHashMap<>();
        translationVariants.put(
                "es", variant("Spanish", "Translate the email into Spanish.", Map.of("targetLanguage", "Spanish")));
        translationVariants.put(
                "pt",
                variant("Portuguese", "Translate the email into Portuguese.", Map.of("targetLanguage", "Portuguese")));
        translationVariants.put(
                "nl", variant("Dutch", "Translate the email into Dutch.", Map.of("targetLanguage", "Dutch")));
        translate.setVariants(translationVariants);
        defaults.put("translate", translate);

        DefinitionProperties actionsMenu = new DefinitionProperties();
        actionsMenu.setLabel("AI Action Ideas");
        actionsMenu.setCategory(AiFunctionDefinition.Category.SUMMARY);
        actionsMenu.setPromptTemplate("""
Analyze the email context above and craft three short follow-up actions tailored to the message. Each action must have a 1-2 word label and map to one of these actionType values: "compose", "summary", or "comingSoon".

Return ONLY valid JSON in this exact structure:
{
  "options": [
    {
      "label": "Call Back",
      "actionType": "compose",
      "commandKey": "compose",
      "commandVariant": null,
      "instruction": "Draft a concise reply proposing a call tomorrow."
    }
  ]
}

Rules:
- labels must be unique, 1-2 words, and title case.
- actionType "compose" or "summary" MUST include commandKey (e.g., "compose", "draft", "summarize") and an instruction describing what to generate.
- actionType "comingSoon" MUST set commandKey and commandVariant to null and omit instructions.
- DO NOT suggest "translate" actions since translation already has a dedicated UI control.
- Never include prose outside the JSON block.
User guidance: {{instruction}}
""");
        actionsMenu.setDefaultInstruction(
                "Suggest three concise action prompts for the user (1-2 word labels) that either draft a reply, summarize next steps, or note a coming soon capability. Tailor suggestions to the email subject and participants.");
        actionsMenu.setOutputFormat(AiFunctionDefinition.OutputFormat.TEXT);
        actionsMenu.setSubjectMode(AiFunctionDefinition.SubjectMode.NONE);
        actionsMenu.setScopes(List.of("panel"));
        defaults.put("actions_menu", actionsMenu);

        DefinitionProperties tone = new DefinitionProperties();
        tone.setLabel("AI Tone Adjustment");
        tone.setCategory(AiFunctionDefinition.Category.TONE);
        tone.setPromptTemplate("""
Rewrite the draft in the email context to match this tone guidance: {{instruction}}.

Recipient details:
- Name: {{recipientName}}
- Email: {{recipientEmail}}

Greeting rule:
{{recipientGreetingDirective}}

Provide your response in this exact format:
Subject: [your subject line]

[email body]

Formatting rules:
- Bullet points must not end with trailing periods.
- Signature lines (names, titles) must not end with a period.
- Keep names (salutation or closing) free of trailing periods.
""");
        tone.setDefaultInstruction("Adjust the email to a friendly but professional tone.");
        tone.setOutputFormat(AiFunctionDefinition.OutputFormat.EMAIL);
        tone.setSubjectMode(AiFunctionDefinition.SubjectMode.OPTIONAL);
        tone.setPrimary(true);
        tone.setScopes(List.of("compose"));
        defaults.put("tone", tone);

        return defaults;
    }

    private static VariantProperties variant(String label, String defaultInstruction, Map<String, String> defaultArgs) {
        VariantProperties properties = new VariantProperties();
        properties.setLabel(label);
        properties.setDefaultInstruction(defaultInstruction);
        properties.setDefaultArgs(defaultArgs);
        return properties;
    }

    public Map<String, DefinitionProperties> getDefinitions() {
        return definitions;
    }

    public void setDefinitions(Map<String, DefinitionProperties> definitions) {
        this.definitions = definitions;
    }
}
