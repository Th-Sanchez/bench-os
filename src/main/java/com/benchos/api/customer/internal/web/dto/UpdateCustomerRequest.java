package com.benchos.api.customer.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateCustomerRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 30) String phone,
        @Size(max = 30) String document,
        @Size(max = 2000) String notes,
        @Size(max = 12) String zipCode,
        @Size(max = 160) String street,
        @Size(max = 24) String streetNumber,
        @Size(max = 120) String addressComplement,
        @Size(max = 100) String neighborhood,
        @Size(max = 100) String city,
        @Size(max = 2) String state,
        Double latitude,
        Double longitude
) {
}
