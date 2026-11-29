package com.benchos.api.customer.internal.web.dto;

public record GeocodeMissingResultResponse(
        int geocodedCount,
        int remainingCount
) {
}
