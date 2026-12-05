package com.composerai.api.config;

import com.composerai.api.util.StringUtils;
import jakarta.annotation.PostConstruct;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Hsts hsts = new Hsts();

    @NestedConfigurationProperty
    private Cors cors = new Cors();

    @NestedConfigurationProperty
    private EmailRendering emailRendering = new EmailRendering();

    @NestedConfigurationProperty
    private Ledger ledger = new Ledger();

    @NestedConfigurationProperty
    private Security security = new Security();

    @PostConstruct
    void hydrateFromEnvironment() {
        String configured = System.getenv("RENDER_EMAILS_WITH");
        if (!StringUtils.isBlank(configured)) {
            emailRendering.setMode(configured);
        }
    }

    public static class Hsts {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static class Cors {
        private static final String DEFAULT_ALLOWED_ORIGINS =
                "http://localhost:8090,http://localhost:5183,https://composer.email,https://dev.composer.email";

        /**
         * Comma-separated list of allowed origins. Example:
         * https://composer.email,https://dev.composer.email
         */
        private String allowedOrigins = DEFAULT_ALLOWED_ORIGINS;

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class EmailRendering {
        private EmailRenderMode mode = EmailRenderMode.HTML;

        public void setMode(EmailRenderMode mode) {
            this.mode = mode == null ? EmailRenderMode.HTML : mode;
        }

        public void setMode(String mode) {
            this.mode = EmailRenderMode.from(mode);
        }

        public EmailRenderMode getMode() {
            return mode;
        }
    }

    public enum EmailRenderMode {
        HTML,
        MARKDOWN,
        PLAINTEXT;

        public static EmailRenderMode from(String value) {
            if (value == null) {
                return HTML;
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty()) {
                return HTML;
            }
            String normalized = trimmed.replace('-', '_').replace(' ', '_').toUpperCase(Locale.ROOT);
            return switch (normalized) {
                case "HTML" -> HTML;
                case "MARKDOWN", "MD" -> MARKDOWN;
                case "PLAINTEXT", "PLAIN_TEXT", "PLAIN" -> PLAINTEXT;
                default -> HTML;
            };
        }
    }

    public static class Ledger {
        /** Whether the conversation ledger should be persisted. */
        private boolean enabled = false;
        /** Directory where JSON envelopes are written when enabled. */
        private String directory = "data/ledger";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getDirectory() {
            return directory;
        }

        public void setDirectory(String directory) {
            this.directory = directory;
        }
    }

    public static class Security {
        /**
         * When true, disables strict UI nonce checks and relaxes certain security headers
         * to allow local development (e.g. Vite dev server).
         * NEVER enable in production.
         */
        private boolean devMode = false;

        public boolean isDevMode() {
            return devMode;
        }

        public void setDevMode(boolean devMode) {
            this.devMode = devMode;
        }
    }

    public Hsts getHsts() {
        return hsts;
    }

    public void setHsts(Hsts hsts) {
        this.hsts = hsts;
    }

    public Cors getCors() {
        return cors;
    }

    public void setCors(Cors cors) {
        this.cors = cors;
    }

    public EmailRendering getEmailRendering() {
        return emailRendering;
    }

    public void setEmailRendering(EmailRendering emailRendering) {
        this.emailRendering = emailRendering;
    }

    public Ledger getLedger() {
        return ledger;
    }

    public void setLedger(Ledger ledger) {
        this.ledger = ledger;
    }

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }
}
