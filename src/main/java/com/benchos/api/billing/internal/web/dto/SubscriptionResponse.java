package com.benchos.api.billing.internal.web.dto;

import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.PlanFeature;
import com.benchos.api.billing.SubscriptionSnapshot;
import com.benchos.api.billing.SubscriptionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SubscriptionResponse(
        UUID tenantId,
        PlanCode planCode,
        SubscriptionStatus status,
        boolean billingExempt,
        boolean readOnly,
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
        List<PlanFeature> features
) {

    public static SubscriptionResponse from(SubscriptionSnapshot snapshot) {
        List<PlanFeature> sortedFeatures = snapshot.features().stream()
                .sorted()
                .toList();
        return new SubscriptionResponse(
                snapshot.tenantId(),
                snapshot.planCode(),
                snapshot.status(),
                snapshot.billingExempt(),
                snapshot.readOnly(),
                snapshot.maxActiveUsers(),
                snapshot.activeUsersCount(),
                snapshot.trialEndsAt(),
                snapshot.daysRemainingInTrial(),
                snapshot.currentPeriodStart(),
                snapshot.currentPeriodEnd(),
                snapshot.gracePeriodEndsAt(),
                snapshot.canceledAt(),
                snapshot.gatewayProvider(),
                snapshot.latestInvoiceUrl(),
                sortedFeatures
        );
    }
}
