package com.benchos.api.billing;

/**
 * Lifecycle status of a workshop subscription.
 */
public enum SubscriptionStatus {
    TRIALING,
    ACTIVE,
    PAST_DUE,
    CANCELED,
    EXPIRED
}
