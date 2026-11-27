package com.benchos.api.billing.internal.web.dto;

public record CheckoutResponse(
        SubscriptionResponse subscription,
        String checkoutUrl
) {
}
