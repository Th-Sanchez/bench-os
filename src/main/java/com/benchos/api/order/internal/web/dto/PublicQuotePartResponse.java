package com.benchos.api.order.internal.web.dto;

import com.benchos.api.order.internal.entity.QuotePartEntry;

import java.math.BigDecimal;

public record PublicQuotePartResponse(
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
    public static PublicQuotePartResponse from(QuotePartEntry entry) {
        return new PublicQuotePartResponse(
                entry.name(),
                entry.quantity(),
                entry.unitPrice(),
                entry.lineTotal()
        );
    }
}
