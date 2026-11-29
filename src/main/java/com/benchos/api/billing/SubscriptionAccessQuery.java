package com.benchos.api.billing;

import java.util.UUID;

/**
 * Public API of the {@code billing} module consumed by {@code iam} and {@code order}.
 */
public interface SubscriptionAccessQuery {

    void provisionTrialForTenant(UUID tenantId);

    SubscriptionSnapshot getSubscriptionSnapshot(UUID tenantId);

    boolean hasFeature(UUID tenantId, PlanFeature feature);

    void assertFeatureEnabled(UUID tenantId, PlanFeature feature);

    void assertCanActivateAdditionalUser(UUID tenantId, long currentActiveUsers);
}
