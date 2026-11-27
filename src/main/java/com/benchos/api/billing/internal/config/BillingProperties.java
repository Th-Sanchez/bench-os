package com.benchos.api.billing.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "benchos.billing")
public class BillingProperties {

    private int trialDays = 14;
    private int gracePeriodDays = 5;
    private boolean enforcementEnabled = true;
    private String expirationCron = "0 15 3 * * *";
    private String expirationZone = "America/Sao_Paulo";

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
