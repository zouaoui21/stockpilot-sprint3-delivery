package com.stockpilot.report;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ReportPeriodTest {

    @Test
    void aValidPeriodIncludesItsLastDay() {
        ReportPeriod period = new ReportPeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertEquals(LocalDate.of(2026, 12, 1), period.startInclusive());
        assertEquals(LocalDate.of(2027, 1, 1), period.endExclusive());
    }

    @Test
    void aSingleDayIsAllowed() {
        LocalDate day = LocalDate.of(2026, 12, 22);
        assertEquals(day.plusDays(1), new ReportPeriod(day, day).endExclusive());
    }

    @Test
    void bothDatesAreRequired() {
        assertThrows(IllegalArgumentException.class, () -> new ReportPeriod(null, LocalDate.now()));
        assertThrows(IllegalArgumentException.class, () -> new ReportPeriod(LocalDate.now(), null));
    }

    @Test
    void theEndCannotBeBeforeTheStart() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new ReportPeriod(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)));
        assertTrue(error.getMessage().contains("end date"));
    }

    @Test
    void aPeriodLongerThanFiveYearsIsRejected() {
        LocalDate start = LocalDate.of(2020, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> new ReportPeriod(start, start.plusYears(6)));
        assertDoesNotThrow(() -> new ReportPeriod(start, start.plusYears(5)));
    }
}
