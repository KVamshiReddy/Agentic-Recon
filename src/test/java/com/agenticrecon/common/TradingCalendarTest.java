package com.agenticrecon.common;

import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.config.ReconciliationProperties;
import org.junit.jupiter.api.Test;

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
        return calendarAt(today, List.of(), List.of());
    }

    private static TradingCalendar calendarAt(LocalDate today, List<LocalDate> marketClosures,
                                              List<LocalDate> settlementClosures) {
        Clock clock = Clock.fixed(ZonedDateTime.of(today.atTime(12, 0), NEW_YORK).toInstant(), NEW_YORK);
        return new TradingCalendar(clock, new ReconciliationProperties(NEW_YORK, marketClosures, settlementClosures));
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
    void columbusDayTradesButDoesNotSettle() {
        LocalDate columbusDay = LocalDate.of(2026, 10, 12);
        assertThat(calendar.isTradingDay(columbusDay)).isTrue();
        assertThat(calendar.isSettlementDay(columbusDay)).isFalse();
        // Friday's trades and Monday's both settle on Tuesday.
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 10, 9))).isEqualTo(LocalDate.of(2026, 10, 13));
        assertThat(calendar.settlementDateFor(columbusDay)).isEqualTo(LocalDate.of(2026, 10, 13));
    }

    @Test
    void veteransDayDelaysSettlementByADay() {
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 11, 10))).isEqualTo(LocalDate.of(2026, 11, 12));
    }

    @Test
    void goodFridayNeitherTradesNorSettles() {
        LocalDate goodFriday = LocalDate.of(2027, 3, 26);
        assertThat(calendar.isTradingDay(goodFriday)).isFalse();
        assertThat(calendar.settlementDateFor(LocalDate.of(2027, 3, 25))).isEqualTo(LocalDate.of(2027, 3, 29));
        assertThatThrownBy(() -> calendar.requireTradingDay(goodFriday))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("2027-03-26 is not a trading day (Good Friday)");
    }

    @Test
    void nothingSettlesOnTheFridayBeforeASaturdayHoliday() {
        // Independence Day 2026 is a Saturday, observed on Friday 3 July.
        assertThat(calendar.settlementDateFor(LocalDate.of(2026, 7, 2))).isEqualTo(LocalDate.of(2026, 7, 6));
    }

    @Test
    void theCalendarDoesNotRunOut() {
        // Thanksgiving 2035: Thursday 22 November.
        assertThat(calendar.isTradingDay(LocalDate.of(2035, 11, 22))).isFalse();
        assertThat(calendar.settlementDateFor(LocalDate.of(2035, 11, 21))).isEqualTo(LocalDate.of(2035, 11, 23));
    }

    @Test
    void configuredClosuresAreAddedToTheRules() {
        LocalDate mourning = LocalDate.of(2027, 2, 3);
        LocalDate noSettlement = LocalDate.of(2027, 2, 9);
        TradingCalendar withClosures = calendarAt(LocalDate.of(2027, 2, 1), List.of(mourning), List.of(noSettlement));

        assertThat(withClosures.isTradingDay(mourning)).isFalse();
        assertThat(withClosures.isTradingDay(noSettlement)).isTrue();
        assertThat(withClosures.settlementDateFor(LocalDate.of(2027, 2, 8))).isEqualTo(LocalDate.of(2027, 2, 10));
    }

    @Test
    void weekendsAndHolidaysAreNotTradeDates() {
        assertThat(calendar.isTradingDay(LocalDate.of(2026, 12, 12))).isFalse();
        assertThat(calendar.isTradingDay(CHRISTMAS)).isFalse();
        assertThatThrownBy(() -> calendar.resolveTradeDate(LocalDate.of(2026, 12, 13)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("2026-12-13 is not a trading day (weekend)");
    }

    @Test
    void currentTradeDateRollsBackOnWeekendsAndHolidays() {
        assertThat(calendarAt(LocalDate.of(2026, 12, 13)).currentTradeDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(calendarAt(LocalDate.of(2026, 12, 10)).currentTradeDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        // Monday 18 January 2027 is Martin Luther King Jr. Day.
        assertThat(calendarAt(LocalDate.of(2027, 1, 18)).currentTradeDate()).isEqualTo(LocalDate.of(2027, 1, 15));
    }

    @Test
    void omittedTradeDateUsesCurrentTradeDate() {
        assertThat(calendar.resolveTradeDate(null)).isEqualTo(LocalDate.of(2026, 12, 9));
    }

    @Test
    void holidayListsForTheUi() {
        LocalDate from = LocalDate.of(2026, 10, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);
        assertThat(calendar.marketHolidays(from, to))
                .containsExactly(LocalDate.of(2026, 11, 26), CHRISTMAS);
        assertThat(calendar.settlementHolidays(from, to))
                .containsExactly(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 26),
                        CHRISTMAS);
    }

}
