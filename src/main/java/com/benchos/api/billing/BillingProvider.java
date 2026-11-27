package com.benchos.api.billing;

/**
 * Supported billing providers for recurring SaaS subscriptions.
 */
public enum BillingProvider {
    ASAAS,
    MERCADO_PAGO,
    STRIPE,
    MANUAL
}
