package com.agenticrecon.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The rules against the calendar NYSE published for 2026, 2027 and 2028
 * (NYSE Group press release, 23 December 2025), and against the Federal
 * Reserve's rule for bank holidays.
 */
class UsMarketHolidaysTest {

    @Test
    void exchangeHolidays2026() {
        assertThat(exchange(2026)).containsExactly(
                "2026-01-01", "2026-01-19", "2026-02-16", "2026-04-03", "2026-05-25", "2026-06-19",
                "2026-07-03", "2026-09-07", "2026-11-26", "2026-12-25");
    }

    @Test
    void exchangeHolidays2027() {
        // Juneteenth and Christmas fall on Saturdays: observed the Friday before.
        // Independence Day falls on a Sunday: observed the Monday after.
        assertThat(exchange(2027)).containsExactly(
                "2027-01-01", "2027-01-18", "2027-02-15", "2027-03-26", "2027-05-31", "2027-06-18",
                "2027-07-05", "2027-09-06", "2027-11-25", "2027-12-24");
    }

    @Test
    void exchangeHolidays2028() {
        // New Year's Day 2028 is a Saturday and is not observed: 31 Dec 2027 is a trading day.
        assertThat(exchange(2028)).containsExactly(
                "2028-01-17", "2028-02-21", "2028-04-14", "2028-05-29", "2028-06-19", "2028-07-04",
                "2028-09-04", "2028-11-23", "2028-12-25");
    }

    @Test
    void settlementHolidaysAddColumbusAndVeteransDay() {
        assertThat(UsMarketHolidays.settlementHolidays(2026))
                .containsEntry(LocalDate.of(2026, 10, 12), "Columbus Day")
                .containsEntry(LocalDate.of(2026, 11, 11), "Veterans Day")
                .containsEntry(LocalDate.of(2026, 4, 3), "Good Friday");
    }

    @Test
    void nothingSettlesOnTheFridayBeforeASaturdayHoliday() {
        // The banks are open on these Fridays, but NSCC settles nothing (NSCC notice A# 9778
        // for 2026, DTC's notice for 24 December 2021).
        assertThat(UsMarketHolidays.settlementHolidays(2026)).containsKey(LocalDate.of(2026, 7, 3));
        assertThat(UsMarketHolidays.settlementHolidays(2021)).containsKey(LocalDate.of(2021, 12, 24));
        assertThat(UsMarketHolidays.settlementHolidays(2027)).containsKey(LocalDate.of(2027, 12, 24));
        // New Year's Day on a Saturday closes nothing: 31 December 2027 settles as usual.
        assertThat(UsMarketHolidays.settlementHolidays(2027)).doesNotContainKey(LocalDate.of(2027, 12, 31));
    }

    @Test
    void veteransDayMovesFromSundayButNotFromSaturday() {
        // 11 November 2028 is a Saturday: the exchange and the banks are open on Friday.
        assertThat(UsMarketHolidays.settlementHolidays(2028)).doesNotContainValue("Veterans Day");
        // 11 November 2029 is a Sunday: banks close on Monday 12 November.
        assertThat(UsMarketHolidays.settlementHolidays(2029)).containsKey(LocalDate.of(2029, 11, 12));
    }

    @Test
    void easterIsRightAcrossCenturies() {
        assertThat(UsMarketHolidays.easterSunday(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(UsMarketHolidays.easterSunday(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(UsMarketHolidays.easterSunday(2038)).isEqualTo(LocalDate.of(2038, 4, 25));
        assertThat(UsMarketHolidays.easterSunday(2285)).isEqualTo(LocalDate.of(2285, 3, 22));
    }

    @Test
    void juneteenthOnlyFromWhenItBecameAHoliday() {
        assertThat(UsMarketHolidays.exchangeHolidays(2021)).doesNotContainValue("Juneteenth");
        assertThat(UsMarketHolidays.exchangeHolidays(2022)).containsValue("Juneteenth");
    }

    private static List<String> exchange(int year) {
        List<String> days = new ArrayList<>();
        for (LocalDate day : UsMarketHolidays.exchangeHolidays(year).keySet()) {
            days.add(day.toString());
        }
        return days;
    }

}
