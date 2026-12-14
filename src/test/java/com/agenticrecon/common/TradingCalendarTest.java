package com.agenticrecon.common;

import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.config.ReconciliationProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TradingCalendarTest {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalDate CHRISTMAS = LocalDate.of(2026, 12, 25);   // a Friday

    private static TradingCalendar calendarAt(LocalDate today) {
        Clock clock = Clock.fixed(ZonedDateTime.of(today.atTime(12, 0), NEW_YORK).toInstant(), NEW_YORK);
        return new TradingCalendar(clock, new ReconciliationProperties(
                new BigDecimal("0.005"), new BigDecimal("0.10"), true, NEW_YORK, List.of(CHRISTMAS)));
    }

    private final TradingCalendar calendar = calendarAt(LocalDate.of(2026, 12, 9));

    @Test
    void midweekTradeSettlesNextDay() {
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 12, 9))).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void fridayTradeSettlesMonday() {
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 12, 11))).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void holidayIsSkipped() {
        // Thursday 24 Dec: Friday is Christmas, so settlement is Monday 28 Dec.
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 12, 24))).isEqualTo(LocalDate.of(2026, 12, 28));
    }

    @Test
    void weekendsAndHolidaysAreNotTradeDates() {
        assertThat(calendar.isBusinessDay(LocalDate.of(2026, 12, 12))).isFalse();
        assertThat(calendar.isBusinessDay(CHRISTMAS)).isFalse();
        assertThatThrownBy(() -> calendar.resolveTradeDate(LocalDate.of(2026, 12, 13)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not a business day");
    }

    @Test
    void currentTradeDateRollsBackOnWeekends() {
        assertThat(calendarAt(LocalDate.of(2026, 12, 13)).currentTradeDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(calendarAt(LocalDate.of(2026, 12, 10)).currentTradeDate()).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void omittedTradeDateUsesCurrentTradeDate() {
        assertThat(calendar.resolveTradeDate(null)).isEqualTo(LocalDate.of(2026, 12, 9));
    }

}
