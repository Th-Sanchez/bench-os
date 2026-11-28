package com.benchos.api.iam;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure date calculator that advances a starting date by a number of workshop working days,
 * skipping days of the week when the shop is closed (e.g. Sunday or weekends) and optionally
 * respecting daily repair capacity limits.
 */
public final class WorkingDaysCalculator {

    private static final int MAX_CAPACITY_SEARCH_STEPS = 365;

    public static final ZoneId DEFAULT_WORKSHOP_ZONE = ZoneId.of("America/Sao_Paulo");

    public static final List<DayOfWeek> DEFAULT_WORKING_DAYS = List.of(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY
    );

    private WorkingDaysCalculator() {
    }

    /**
     * Adds {@code workingDaysToAdd} workshop working days to {@code startDate}.
     * <ul>
     *   <li>If {@code workingDaysToAdd <= 0}, returns {@code startDate} unchanged.</li>
     *   <li>If {@code workingDays} is null or empty, falls back to Monday–Friday so the calculation always terminates.</li>
     * </ul>
     */
    public static LocalDate addWorkingDays(
            LocalDate startDate,
            int workingDaysToAdd,
            Collection<DayOfWeek> workingDays
    ) {
        if (startDate == null) {
            throw new IllegalArgumentException("startDate is required");
        }
        if (workingDaysToAdd <= 0) {
            return startDate;
        }

        Set<DayOfWeek> allowedDays = EnumSet.noneOf(DayOfWeek.class);
        if (workingDays != null) {
            for (DayOfWeek day : workingDays) {
                if (day != null) {
                    allowedDays.add(day);
                }
            }
        }
        if (allowedDays.isEmpty()) {
            allowedDays.addAll(DEFAULT_WORKING_DAYS);
        }

        LocalDate cursor = startDate;
        int remaining = workingDaysToAdd;
        while (remaining > 0) {
            cursor = cursor.plusDays(1);
            if (allowedDays.contains(cursor.getDayOfWeek())) {
                remaining--;
            }
        }
        return cursor;
    }

    /**
     * Finds the earliest working date on or after {@code baseDate} whose scheduled active repair count
     * is strictly below {@code dailyRepairCapacity}. When {@code dailyRepairCapacity} is null or less than 1
     * (unlimited), returns {@code baseDate} unchanged.
     */
    public static LocalDate findNextAvailableWorkingDate(
            LocalDate baseDate,
            Collection<DayOfWeek> workingDays,
            Integer dailyRepairCapacity,
            Map<LocalDate, Long> scheduledCountsByDate
    ) {
        if (baseDate == null) {
            throw new IllegalArgumentException("baseDate is required");
        }
        if (dailyRepairCapacity == null || dailyRepairCapacity < 1) {
            return baseDate;
        }
        Map<LocalDate, Long> counts = scheduledCountsByDate == null ? Map.of() : scheduledCountsByDate;

        LocalDate candidate = baseDate;
        for (int step = 0; step < MAX_CAPACITY_SEARCH_STEPS; step++) {
            long booked = counts.getOrDefault(candidate, 0L);
            if (booked < dailyRepairCapacity) {
                return candidate;
            }
            candidate = addWorkingDays(candidate, 1, workingDays);
        }
        return candidate;
    }
}
