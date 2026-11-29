package com.benchos.api.billing;

/**
 * Payment method preference sent to the recurring billing gateway.
 * {@code UNDEFINED} lets the workshop owner pick Pix, Credit Card or Boleto on the hosted invoice page.
 */
public enum BillingMethod {
    UNDEFINED,
    PIX,
    CREDIT_CARD,
    BOLETO
}
