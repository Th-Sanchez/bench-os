package com.benchos.api.customer.internal.web.dto;

import java.util.List;
import java.util.UUID;

public record CustomerOriginsResponse(
        int totalCustomers,
        int customersWithAddress,
        int mappedCustomers,
        int unmappedWithAddress,
        WorkshopLocation workshop,
        List<NeighborhoodSummary> neighborhoods,
        List<CitySummary> cities,
        List<CustomerGeoPoint> points
) {
    public record WorkshopLocation(
            String name,
            String address,
            Double latitude,
            Double longitude
    ) {
    }

    public record NeighborhoodSummary(
            String neighborhood,
            String city,
            String state,
            int customerCount,
            double sharePercent,
            Double centerLat,
            Double centerLng
    ) {
    }

    public record CitySummary(
            String city,
            String state,
            int customerCount,
            double sharePercent
    ) {
    }

    public record CustomerGeoPoint(
            UUID customerId,
            String customerName,
            String phone,
            String neighborhood,
            String city,
            String state,
            String formattedAddress,
            double latitude,
            double longitude
    ) {
    }
}
