package com.benchos.api.order.internal.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

public record QuotePartEntry(
        UUID partCatalogId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal unitCost
) {
    public BigDecimal lineTotal() {
        BigDecimal price = unitPrice != null ? unitPrice : BigDecimal.ZERO;
        return price.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal lineCost() {
        BigDecimal cost = unitCost != null ? unitCost : BigDecimal.ZERO;
        return cost.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }
}
