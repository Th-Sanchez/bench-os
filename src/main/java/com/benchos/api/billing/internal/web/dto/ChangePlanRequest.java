package com.benchos.api.billing.internal.web.dto;

import com.benchos.api.billing.BillingMethod;
import com.benchos.api.billing.PlanCode;
import jakarta.validation.constraints.NotNull;

public record ChangePlanRequest(
        @NotNull(message = "planCode is required")
        PlanCode planCode,
        BillingMethod billingMethod
) {
}
