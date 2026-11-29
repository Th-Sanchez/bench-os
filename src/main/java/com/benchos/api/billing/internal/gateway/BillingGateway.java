package com.benchos.api.billing.internal.gateway;

import com.benchos.api.billing.BillingMethod;
import com.benchos.api.billing.BillingProvider;
import com.benchos.api.billing.PlanCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Decoupled recurring billing gateway port so domain/business logic stays independent of Asaas/Mercado Pago/Stripe.
 */
public interface BillingGateway {

    BillingProvider provider();

    boolean isConfigured();

    String ensureCustomer(CustomerBillingProfile profile, String existingCustomerId);

    GatewaySubscriptionResult createMonthlySubscription(
            String customerId,
            PlanCode planCode,
            BillingMethod billingMethod,
            LocalDate nextDueDate,
            UUID tenantId
    );

    GatewaySubscriptionResult updateSubscriptionPlan(
            String subscriptionId,
            PlanCode newPlanCode,
            BillingMethod billingMethod,
            UUID tenantId
    );

    void cancelSubscription(String subscriptionId);

    List<GatewayInvoice> listSubscriptionInvoices(String subscriptionId);

    record CustomerBillingProfile(
            UUID tenantId,
            String shopName,
            String document,
            String phone,
            String ownerEmail,
            String ownerName
    ) {
    }

    record GatewaySubscriptionResult(
            String subscriptionId,
            String status,
            String latestInvoiceUrl,
            LocalDate nextDueDate
    ) {
    }

    record GatewayInvoice(
            String id,
            String status,
            BigDecimal value,
            String billingType,
            LocalDate dueDate,
            LocalDate paymentDate,
            String invoiceUrl,
            String description
    ) {
    }
}
