package com.benchos.api.customer.internal.web.dto;

import com.benchos.api.customer.internal.entity.Customer;

import java.time.Instant;
import java.util.UUID;

public record CustomerResponse(
        UUID id,
        UUID tenantId,
        String name,
        String phone,
        String document,
        String notes,
        String zipCode,
        String street,
        String streetNumber,
        String addressComplement,
        String neighborhood,
        String city,
        String state,
        Double latitude,
        Double longitude,
        Instant createdAt
) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getTenantId(),
                customer.getName(),
                customer.getPhone(),
                customer.getDocument(),
                customer.getNotes(),
                customer.getZipCode(),
                customer.getStreet(),
                customer.getStreetNumber(),
                customer.getAddressComplement(),
                customer.getNeighborhood(),
                customer.getCity(),
                customer.getState(),
                customer.getLatitude(),
                customer.getLongitude(),
                customer.getCreatedAt()
        );
    }
}
