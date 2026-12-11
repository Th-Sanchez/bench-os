package com.benchos.api.order.internal.web.dto;

import com.benchos.api.order.internal.entity.QuotePartEntry;

import java.math.BigDecimal;
import java.util.UUID;

public record QuotePartResponse(
        UUID partCatalogId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal unitCost,
        BigDecimal lineTotal,
        BigDecimal lineCost
) {
    public static QuotePartResponse from(QuotePartEntry entry) {
        return new QuotePartResponse(
                entry.partCatalogId(),
                entry.name(),
                entry.quantity(),
                entry.unitPrice(),
                entry.unitCost(),
                entry.lineTotal(),
                entry.lineCost()
        );
    }
}
