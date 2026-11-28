package com.benchos.api.billing.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "benchos.billing")
public class BillingProperties {

    private int trialDays = 14;
    private int gracePeriodDays = 5;
    private boolean enforcementEnabled = true;
    private String expirationCron = "0 15 3 * * *";
    private String expirationZone = "America/Sao_Paulo";
    private String trialReminderCron = "0 0 9 * * *";
    private int trialReminderDaysBefore = 3;
    private String webAppUrl = "https://app.benchos.app.br";
    private AsaasProperties asaas = new AsaasProperties();

    public String getTrialReminderCron() {
        return trialReminderCron;
    }

    public void setTrialReminderCron(String trialReminderCron) {
        this.trialReminderCron = trialReminderCron;
    }

    public int getTrialReminderDaysBefore() {
        return trialReminderDaysBefore;
    }

    public void setTrialReminderDaysBefore(int trialReminderDaysBefore) {
        this.trialReminderDaysBefore = Math.max(1, trialReminderDaysBefore);
    }

    public String getWebAppUrl() {
        return webAppUrl;
    }

    public void setWebAppUrl(String webAppUrl) {
        this.webAppUrl = (webAppUrl != null && !webAppUrl.isBlank())
                ? webAppUrl.trim().replaceAll("/+$", "")
                : "https://app.benchos.app.br";
    }

    public AsaasProperties getAsaas() {
        return asaas;
    }

    public void setAsaas(AsaasProperties asaas) {
        this.asaas = asaas != null ? asaas : new AsaasProperties();
    }

    public static class AsaasProperties {
        private String baseUrl = "https://api-sandbox.asaas.com/v3";
        private String apiKey = "";
        private String webhookToken = "";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey != null ? apiKey.trim() : "";
        }

        public String getWebhookToken() {
            return webhookToken;
        }

        public void setWebhookToken(String webhookToken) {
            this.webhookToken = webhookToken != null ? webhookToken.trim() : "";
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = Math.max(1000, connectTimeoutMs);
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = Math.max(1000, readTimeoutMs);
        }

        public boolean isConfigured() {
            return baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
        }
    }

    public int getTrialDays() {
        return trialDays;
    }

    public void setTrialDays(int trialDays) {
        this.trialDays = Math.max(1, trialDays);
    }

    public int getGracePeriodDays() {
        return gracePeriodDays;
    }

    public void setGracePeriodDays(int gracePeriodDays) {
        this.gracePeriodDays = Math.max(0, gracePeriodDays);
    }

    public boolean isEnforcementEnabled() {
        return enforcementEnabled;
    }

    public void setEnforcementEnabled(boolean enforcementEnabled) {
        this.enforcementEnabled = enforcementEnabled;
    }

    public String getExpirationCron() {
        return expirationCron;
    }

    public void setExpirationCron(String expirationCron) {
        this.expirationCron = expirationCron;
    }

    public String getExpirationZone() {
        return expirationZone;
    }

    public void setExpirationZone(String expirationZone) {
        this.expirationZone = expirationZone;
    }
}
