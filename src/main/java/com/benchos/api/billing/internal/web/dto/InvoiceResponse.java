package com.benchos.api.billing.internal.web.dto;

import com.benchos.api.billing.internal.gateway.BillingGateway;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvoiceResponse(
        String id,
        String status,
        BigDecimal value,
        String billingType,
        LocalDate dueDate,
        LocalDate paymentDate,
        String invoiceUrl,
        String description
) {
    public static InvoiceResponse from(BillingGateway.GatewayInvoice invoice) {
        return new InvoiceResponse(
                invoice.id(),
                invoice.status(),
                invoice.value(),
                invoice.billingType(),
                invoice.dueDate(),
                invoice.paymentDate(),
                invoice.invoiceUrl(),
                invoice.description()
        );
    }
}
