package com.benchos.api.billing;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Public read-only snapshot of a tenant's effective subscription state.
 */
public record SubscriptionSnapshot(
        UUID tenantId,
        PlanCode planCode,
        PlanCode pendingPlanCode,
        SubscriptionStatus status,
        boolean billingExempt,
        boolean readOnly,
        boolean gatewayConfigured,
        int maxActiveUsers,
        long activeUsersCount,
        Instant trialEndsAt,
        Integer daysRemainingInTrial,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        Instant gracePeriodEndsAt,
        Instant canceledAt,
        BillingProvider gatewayProvider,
        String latestInvoiceUrl,
        Set<PlanFeature> features
) {
}
