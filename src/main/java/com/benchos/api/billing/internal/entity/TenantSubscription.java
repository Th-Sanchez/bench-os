package com.benchos.api.billing.internal.entity;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.PlanFeature;
import com.benchos.api.billing.SubscriptionStatus;
import com.benchos.api.shared.id.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "tenant_subscriptions")
public class TenantSubscription {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false, unique = true)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_code", nullable = false, length = 32)
    private PlanCode planCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "pending_plan_code", length = 32)
    private PlanCode pendingPlanCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SubscriptionStatus status;

    @Column(name = "billing_exempt", nullable = false)
    private boolean billingExempt;

    @Column(name = "max_active_users", nullable = false)
    private int maxActiveUsers;

    @Column(name = "trial_ends_at")
    private Instant trialEndsAt;

    @Column(name = "trial_reminder_sent_at")
    private Instant trialReminderSentAt;

    @Column(name = "current_period_start")
    private Instant currentPeriodStart;

    @Column(name = "current_period_end")
    private Instant currentPeriodEnd;

    @Column(name = "grace_period_ends_at")
    private Instant gracePeriodEndsAt;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "gateway_provider", nullable = false, length = 32)
    private BillingProvider gatewayProvider;

    @Column(name = "gateway_customer_id", length = 120)
    private String gatewayCustomerId;

    @Column(name = "gateway_subscription_id", length = 120)
    private String gatewaySubscriptionId;

    @Column(name = "latest_invoice_url", length = 500)
    private String latestInvoiceUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenantSubscription() {
    }

    private TenantSubscription(UUID tenantId, Instant now, int trialDays) {
        this.id = UuidV7Generator.next();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId is required");
        this.planCode = PlanCode.TRIAL;
        this.status = SubscriptionStatus.TRIALING;
        this.billingExempt = false;
        this.maxActiveUsers = PlanCode.TRIAL.defaultMaxActiveUsers();
        this.trialEndsAt = now.plus(Duration.ofDays(Math.max(1, trialDays)));
        this.gatewayProvider = BillingProvider.MANUAL;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static TenantSubscription newTrial(UUID tenantId, Instant now, int trialDays) {
        return new TenantSubscription(tenantId, now, trialDays);
    }

    public SubscriptionStatus effectiveStatus(Instant now) {
        if (billingExempt) {
            return SubscriptionStatus.ACTIVE;
        }
        return switch (status) {
            case TRIALING -> (trialEndsAt != null && !now.isBefore(trialEndsAt))
                    ? SubscriptionStatus.EXPIRED
                    : SubscriptionStatus.TRIALING;
            case PAST_DUE -> (gracePeriodEndsAt != null && !now.isBefore(gracePeriodEndsAt))
                    ? SubscriptionStatus.EXPIRED
                    : SubscriptionStatus.PAST_DUE;
            case CANCELED -> (currentPeriodEnd == null || !now.isBefore(currentPeriodEnd))
                    ? SubscriptionStatus.EXPIRED
                    : SubscriptionStatus.CANCELED;
            case ACTIVE, EXPIRED -> status;
        };
    }

    public boolean isReadOnly(Instant now) {
        return !billingExempt && effectiveStatus(now) == SubscriptionStatus.EXPIRED;
    }

    public Set<PlanFeature> effectiveFeatures(Instant now) {
        if (billingExempt) {
            return Set.copyOf(EnumSet.allOf(PlanFeature.class));
        }
        return planCode.includedFeatures();
    }

    public boolean hasFeature(PlanFeature feature, Instant now) {
        if (billingExempt) {
            return true;
        }
        if (isReadOnly(now)) {
            return false;
        }
        return planCode.includes(feature);
    }

    public Integer daysRemainingInTrial(Instant now) {
        if (billingExempt || effectiveStatus(now) != SubscriptionStatus.TRIALING || trialEndsAt == null) {
            return null;
        }
        long seconds = Duration.between(now, trialEndsAt).toSeconds();
        if (seconds <= 0) {
            return 0;
        }
        return (int) Math.ceil(seconds / 86_400.0);
    }

    public void activatePlan(
            PlanCode newPlan,
            Instant periodStart,
            Instant periodEnd,
            BillingProvider provider,
            String customerId,
            String subscriptionId,
            String invoiceUrl,
            Instant now
    ) {
        this.planCode = Objects.requireNonNull(newPlan, "planCode is required");
        this.pendingPlanCode = null;
        this.status = SubscriptionStatus.ACTIVE;
        this.maxActiveUsers = newPlan.defaultMaxActiveUsers();
        this.currentPeriodStart = periodStart;
        this.currentPeriodEnd = periodEnd;
        this.gracePeriodEndsAt = null;
        this.canceledAt = null;
        if (provider != null) {
            this.gatewayProvider = provider;
        }
        if (customerId != null) {
            this.gatewayCustomerId = customerId;
        }
        if (subscriptionId != null) {
            this.gatewaySubscriptionId = subscriptionId;
        }
        if (invoiceUrl != null) {
            this.latestInvoiceUrl = invoiceUrl;
        }
        this.updatedAt = now;
    }

    public void attachGatewayCheckout(
            BillingProvider provider,
            String customerId,
            String subscriptionId,
            PlanCode requestedPlan,
            String invoiceUrl,
            Instant now
    ) {
        this.gatewayProvider = Objects.requireNonNull(provider, "provider is required");
        this.gatewayCustomerId = customerId;
        this.gatewaySubscriptionId = subscriptionId;
        this.pendingPlanCode = requestedPlan;
        if (invoiceUrl != null && !invoiceUrl.isBlank()) {
            this.latestInvoiceUrl = invoiceUrl;
        }
        this.updatedAt = now;
    }

    public void changeActivePlan(PlanCode newPlan, String invoiceUrl, Instant now) {
        this.planCode = Objects.requireNonNull(newPlan, "planCode is required");
        this.pendingPlanCode = null;
        this.maxActiveUsers = newPlan.defaultMaxActiveUsers();
        if (invoiceUrl != null && !invoiceUrl.isBlank()) {
            this.latestInvoiceUrl = invoiceUrl;
        }
        this.updatedAt = now;
    }

    public void updateLatestInvoiceUrl(String invoiceUrl, Instant now) {
        if (invoiceUrl != null && !invoiceUrl.isBlank()) {
            this.latestInvoiceUrl = invoiceUrl;
            this.updatedAt = now;
        }
    }

    public PlanCode getPendingPlanCode() {
        return pendingPlanCode;
    }

    public void markPastDue(Instant graceEndsAt, String invoiceUrl, Instant now) {
        this.status = SubscriptionStatus.PAST_DUE;
        this.gracePeriodEndsAt = graceEndsAt;
        if (invoiceUrl != null) {
            this.latestInvoiceUrl = invoiceUrl;
        }
        this.updatedAt = now;
    }

    public void markCanceled(Instant now) {
        this.status = SubscriptionStatus.CANCELED;
        this.canceledAt = now;
        this.updatedAt = now;
    }

    public void markExpired(Instant now) {
        if (billingExempt) {
            return;
        }
        this.status = SubscriptionStatus.EXPIRED;
        this.updatedAt = now;
    }

    public void setBillingExempt(boolean billingExempt, Instant now) {
        this.billingExempt = billingExempt;
        if (billingExempt) {
            this.maxActiveUsers = Math.max(this.maxActiveUsers, PlanCode.TEAM.defaultMaxActiveUsers());
        }
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public PlanCode getPlanCode() {
        return planCode;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public boolean isBillingExempt() {
        return billingExempt;
    }

    public int getMaxActiveUsers() {
        return maxActiveUsers;
    }

    public void markTrialReminderSent(Instant now) {
        this.trialReminderSentAt = now;
        this.updatedAt = now;
    }

    public Instant getTrialReminderSentAt() {
        return trialReminderSentAt;
    }

    public Instant getTrialEndsAt() {
        return trialEndsAt;
    }

    public Instant getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public Instant getGracePeriodEndsAt() {
        return gracePeriodEndsAt;
    }

    public Instant getCanceledAt() {
        return canceledAt;
    }

    public BillingProvider getGatewayProvider() {
        return gatewayProvider;
    }

    public String getGatewayCustomerId() {
        return gatewayCustomerId;
    }

    public String getGatewaySubscriptionId() {
        return gatewaySubscriptionId;
    }

    public String getLatestInvoiceUrl() {
        return latestInvoiceUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
