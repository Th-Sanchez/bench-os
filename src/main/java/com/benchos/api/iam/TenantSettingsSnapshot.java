package com.benchos.api.iam;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Public read-only view of a tenant's operational settings exposed to other application modules.
 */
public record TenantSettingsSnapshot(
        UUID tenantId,
        BigDecimal defaultLaborCost,
        int defaultEstimatedDays,
        List<DayOfWeek> workingDays,
        Integer dailyRepairCapacity,
        int abandonmentDays,
        String whatsappIntakeTemplate,
        String whatsappQuoteTemplate,
        String whatsappReadyTemplate,
        List<String> customApplianceTypes,
        String googleReviewUrl,
        boolean deliverySignatureEnabled,
        Map<String, List<String>> intakeChecklistTemplates,
        String pixKey,
        String pixReceiverName,
        String pixReceiverCity,
        String shopLogoDataUrl,
        String shopAddress,
        String businessHours,
        String warrantyTerms,
        Map<String, List<String>> careTipsTemplates,
        boolean technicianAssignmentEnabled,
        CommissionBasis commissionBasis
) {
    public LocalDate calculateEstimatedCompletionDate(LocalDate startDate) {
        return WorkingDaysCalculator.addWorkingDays(startDate, defaultEstimatedDays, workingDays);
    }
}
