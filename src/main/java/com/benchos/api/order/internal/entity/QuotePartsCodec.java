package com.benchos.api.order.internal.entity;

import com.benchos.api.shared.exception.BusinessRuleException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Normalizes, validates and serializes an item's itemized quote parts snapshot.
 */
public final class QuotePartsCodec {

    public static final int MAX_ENTRIES = 30;
    public static final int MAX_NAME_LENGTH = 120;
    public static final int MAX_QUANTITY = 999;

    private static final BigDecimal ZERO_AMOUNT = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<QuotePartEntry>> LIST_TYPE = new TypeReference<>() {};

    private QuotePartsCodec() {
    }

    public static List<QuotePartEntry> normalizeAndValidate(List<QuotePartEntry> rawEntries) {
        if (rawEntries == null || rawEntries.isEmpty()) {
            return List.of();
        }
        if (rawEntries.size() > MAX_ENTRIES) {
            throw new BusinessRuleException("At most " + MAX_ENTRIES + " quote parts are allowed");
        }

        List<QuotePartEntry> normalized = new ArrayList<>(rawEntries.size());
        for (QuotePartEntry entry : rawEntries) {
            if (entry == null || entry.name() == null || entry.name().trim().isEmpty()) {
                throw new BusinessRuleException("Quote part name is required");
            }
            String name = entry.name().trim();
            if (name.length() > MAX_NAME_LENGTH) {
                throw new BusinessRuleException(
                        "Quote part name must be at most " + MAX_NAME_LENGTH + " characters"
                );
            }
            if (entry.quantity() < 1 || entry.quantity() > MAX_QUANTITY) {
                throw new BusinessRuleException(
                        "Quote part quantity must be between 1 and " + MAX_QUANTITY
                );
            }
            if (entry.unitPrice() == null || entry.unitPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessRuleException("Quote part unit price must be greater than or equal to zero");
            }
            BigDecimal scaledPrice = entry.unitPrice().setScale(2, RoundingMode.HALF_UP);

            BigDecimal rawCost = entry.unitCost();
            if (rawCost != null && rawCost.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessRuleException("Quote part unit cost must be greater than or equal to zero");
            }
            BigDecimal scaledCost = rawCost != null
                    ? rawCost.setScale(2, RoundingMode.HALF_UP)
                    : ZERO_AMOUNT;

            normalized.add(new QuotePartEntry(
                    entry.partCatalogId(),
                    name,
                    entry.quantity(),
                    scaledPrice,
                    scaledCost
            ));
        }

        return List.copyOf(normalized);
    }

    public static String encode(List<QuotePartEntry> normalizedEntries) {
        if (normalizedEntries == null || normalizedEntries.isEmpty()) {
            return null;
        }
        return JSON_MAPPER.writeValueAsString(normalizedEntries);
    }

    public static List<QuotePartEntry> decode(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            List<QuotePartEntry> parsed = JSON_MAPPER.readValue(rawJson, LIST_TYPE);
            return parsed == null ? List.of() : List.copyOf(parsed);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }
}
