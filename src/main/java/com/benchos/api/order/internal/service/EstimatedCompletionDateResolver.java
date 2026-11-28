package com.benchos.api.order.internal.service;

import com.benchos.api.iam.TenantSettingsSnapshot;
import com.benchos.api.iam.WorkingDaysCalculator;
import com.benchos.api.order.ItemStatus;
import com.benchos.api.order.internal.repository.ServiceOrderItemRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
class EstimatedCompletionDateResolver {

    static final Set<ItemStatus> CAPACITY_CONSUMING_STATUSES = EnumSet.of(
            ItemStatus.APPROVED,
            ItemStatus.WAITING_PARTS,
            ItemStatus.IN_REPAIR
    );

    private final ServiceOrderItemRepository serviceOrderItemRepository;

    EstimatedCompletionDateResolver(ServiceOrderItemRepository serviceOrderItemRepository) {
        this.serviceOrderItemRepository = serviceOrderItemRepository;
    }

    LocalDate resolveForApproval(TenantSettingsSnapshot settings, UUID tenantId, UUID itemId) {
        LocalDate today = LocalDate.now(WorkingDaysCalculator.DEFAULT_WORKSHOP_ZONE);
        LocalDate baseDate = settings.calculateEstimatedCompletionDate(today);
        Integer capacity = settings.dailyRepairCapacity();
        if (capacity == null || capacity < 1) {
            return baseDate;
        }

        List<Object[]> rows = serviceOrderItemRepository.countScheduledItemsByDate(
                tenantId,
                CAPACITY_CONSUMING_STATUSES,
                baseDate,
                itemId
        );
        Map<LocalDate, Long> countsByDate = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            LocalDate date = (LocalDate) row[0];
            Long count = ((Number) row[1]).longValue();
            if (date != null) {
                countsByDate.put(date, count);
            }
        }

        return WorkingDaysCalculator.findNextAvailableWorkingDate(
                baseDate,
                settings.workingDays(),
                capacity,
                countsByDate
        );
    }
}
