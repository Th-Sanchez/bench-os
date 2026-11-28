package com.benchos.api.order.internal.web.dto;

import java.time.LocalDate;

public record UpdateEstimatedCompletionDateRequest(
        LocalDate estimatedCompletionDate
) {
}
