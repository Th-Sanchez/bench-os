package com.benchos.api.iam;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkingDaysCalculatorTest {

    private static final List<DayOfWeek> MON_TO_FRI = List.of(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY
    );

    private static final List<DayOfWeek> MON_TO_SAT = List.of(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY
    );

    @Test
    void skipsSaturdayAndSundayForMonToFriShop() {
        // 2026-11-27 is a Friday
        LocalDate friday = LocalDate.of(2026, 11, 27);
        LocalDate result = WorkingDaysCalculator.addWorkingDays(friday, 3, MON_TO_FRI);
        // Mon (30) = 1, Tue (1) = 2, Wed (2) = 3
        assertThat(result).isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    void approvalOnSaturdaySkipsSundayForMonToSatShop() {
        // 2026-11-28 is a Saturday
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        LocalDate result = WorkingDaysCalculator.addWorkingDays(saturday, 2, MON_TO_SAT);
        // Sun (29) skipped, Mon (30) = 1, Tue (1) = 2 -> Tuesday (avoids landing on Monday)
        assertThat(result).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void countsSaturdayAsWorkingDayWhenShopWorksOnSaturdays() {
        // 2026-11-27 is a Friday
        LocalDate friday = LocalDate.of(2026, 11, 27);
        LocalDate result = WorkingDaysCalculator.addWorkingDays(friday, 2, MON_TO_SAT);
        // Sat (28) = 1, Sun (29) skipped, Mon (30) = 2
        assertThat(result).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void zeroDaysReturnsSameDate() {
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        assertThat(WorkingDaysCalculator.addWorkingDays(saturday, 0, MON_TO_FRI)).isEqualTo(saturday);
    }

    @Test
    void emptyWorkingDaysFallsBackToMonToFri() {
        LocalDate friday = LocalDate.of(2026, 11, 27);
        assertThat(WorkingDaysCalculator.addWorkingDays(friday, 1, List.of()))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(WorkingDaysCalculator.addWorkingDays(friday, 1, null))
                .isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void allSevenDaysMatchesCalendarDays() {
        LocalDate friday = LocalDate.of(2026, 11, 27);
        assertThat(WorkingDaysCalculator.addWorkingDays(friday, 3, List.of(DayOfWeek.values())))
                .isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void rollsOverToNextAvailableWorkingDayWhenDailyCapacityIsFull() {
        // 2026-11-27 is Friday; Mon-Fri shop with capacity = 2
        LocalDate friday = LocalDate.of(2026, 11, 27);
        LocalDate monday = LocalDate.of(2026, 11, 30);
        LocalDate tuesday = LocalDate.of(2026, 12, 1);

        Map<LocalDate, Long> booked = Map.of(
                friday, 2L,
                monday, 2L,
                tuesday, 1L
        );

        // Friday full (2/2), Sat & Sun skipped, Monday full (2/2) -> lands on Tuesday (1/2)
        LocalDate result = WorkingDaysCalculator.findNextAvailableWorkingDate(friday, MON_TO_FRI, 2, booked);
        assertThat(result).isEqualTo(tuesday);
    }

    @Test
    void returnsBaseDateUnchangedWhenDailyCapacityIsNull() {
        LocalDate friday = LocalDate.of(2026, 11, 27);
        LocalDate result = WorkingDaysCalculator.findNextAvailableWorkingDate(
                friday,
                MON_TO_FRI,
                null,
                Map.of(friday, 99L)
        );
        assertThat(result).isEqualTo(friday);
    }
}
