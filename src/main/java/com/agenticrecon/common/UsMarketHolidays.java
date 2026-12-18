package com.agenticrecon.common;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import java.util.TreeMap;

/**
 * The two US holiday calendars a T+1 equity trade depends on, worked out from
 * their rules for any year, so they never run out.
 *
 * <ul>
 *   <li><b>Exchange holidays</b> (NYSE and Nasdaq): no trading. A holiday on a
 *       Saturday is observed the Friday before, one on a Sunday the Monday
 *       after; New Year's Day on a Saturday is not observed at all (the
 *       exchange stays open on 31 December).</li>
 *   <li><b>Bank holidays</b> (Federal Reserve): no settlement, because money
 *       moves through the Federal Reserve. These add Columbus Day and Veterans
 *       Day, when the exchange trades but nothing settles. A holiday on a
 *       Sunday is observed the Monday after; one on a Saturday is not moved.</li>
 * </ul>
 *
 * Good Friday is an exchange holiday but not a bank holiday; DTC runs no
 * settlement that day either, so {@link #settlementHolidays} includes it.
 *
 * One-off closures (a national day of mourning, a hurricane) can't be
 * predicted: they are added in application.yml.
 */
public final class UsMarketHolidays {

    /** First year the exchange closed for Juneteenth; the Federal Reserve closed from 2021. */
    private static final int JUNETEENTH_EXCHANGE_FROM = 2022;
    private static final int JUNETEENTH_BANK_FROM = 2021;

    private UsMarketHolidays() {
    }

    /** Days the exchange is closed in this year, with the holiday's name. */
    public static Map<LocalDate, String> exchangeHolidays(int year) {
        Map<LocalDate, String> days = new TreeMap<>();

        LocalDate newYear = LocalDate.of(year, Month.JANUARY, 1);
        if (newYear.getDayOfWeek() != DayOfWeek.SATURDAY) {
            days.put(exchangeObserved(newYear), "New Year's Day");
        }
        days.put(nthWeekday(year, Month.JANUARY, DayOfWeek.MONDAY, 3), "Martin Luther King Jr. Day");
        days.put(nthWeekday(year, Month.FEBRUARY, DayOfWeek.MONDAY, 3), "Washington's Birthday");
        days.put(easterSunday(year).minusDays(2), "Good Friday");
        days.put(lastWeekday(year, Month.MAY, DayOfWeek.MONDAY), "Memorial Day");
        if (year >= JUNETEENTH_EXCHANGE_FROM) {
            days.put(exchangeObserved(LocalDate.of(year, Month.JUNE, 19)), "Juneteenth");
        }
        days.put(exchangeObserved(LocalDate.of(year, Month.JULY, 4)), "Independence Day");
        days.put(nthWeekday(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1), "Labor Day");
        days.put(nthWeekday(year, Month.NOVEMBER, DayOfWeek.THURSDAY, 4), "Thanksgiving Day");
        days.put(exchangeObserved(LocalDate.of(year, Month.DECEMBER, 25)), "Christmas Day");
        return days;
    }

    /** Days on which nothing settles in this year: bank holidays and Good Friday, with the name. */
    public static Map<LocalDate, String> settlementHolidays(int year) {
        Map<LocalDate, String> days = new TreeMap<>();

        putIfWeekday(days, bankObserved(LocalDate.of(year, Month.JANUARY, 1)), "New Year's Day");
        days.put(nthWeekday(year, Month.JANUARY, DayOfWeek.MONDAY, 3), "Martin Luther King Jr. Day");
        days.put(nthWeekday(year, Month.FEBRUARY, DayOfWeek.MONDAY, 3), "Washington's Birthday");
        days.put(easterSunday(year).minusDays(2), "Good Friday");
        days.put(lastWeekday(year, Month.MAY, DayOfWeek.MONDAY), "Memorial Day");
        if (year >= JUNETEENTH_BANK_FROM) {
            putIfWeekday(days, bankObserved(LocalDate.of(year, Month.JUNE, 19)), "Juneteenth");
        }
        putIfWeekday(days, bankObserved(LocalDate.of(year, Month.JULY, 4)), "Independence Day");
        days.put(nthWeekday(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1), "Labor Day");
        days.put(nthWeekday(year, Month.OCTOBER, DayOfWeek.MONDAY, 2), "Columbus Day");
        putIfWeekday(days, bankObserved(LocalDate.of(year, Month.NOVEMBER, 11)), "Veterans Day");
        days.put(nthWeekday(year, Month.NOVEMBER, DayOfWeek.THURSDAY, 4), "Thanksgiving Day");
        putIfWeekday(days, bankObserved(LocalDate.of(year, Month.DECEMBER, 25)), "Christmas Day");
        return days;
    }

    /** Easter Sunday in the Gregorian calendar (the anonymous Gregorian algorithm). */
    static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    /** Saturday moves to the Friday before, Sunday to the Monday after. */
    private static LocalDate exchangeObserved(LocalDate date) {
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            return date.minusDays(1);
        }
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return date.plusDays(1);
        }
        return date;
    }

    /**
     * Sunday moves to the Monday after; Saturday stays (and so closes nothing).
     *
     * TODO(verify with DTC): when a holiday falls on a Saturday, the exchange
     * closes the Friday before (e.g. Fri 3 Jul 2026, Fri 24 Dec 2027) but the
     * banks stay open, so this treats that Friday as a settlement day: the
     * Thursday's trades settle on it. No DTC notice confirming or denying this
     * was found. If DTC doesn't settle on those Fridays, add a rule here (or,
     * for one year, the date to reconciliation.extra-settlement-closures).
     */
    private static LocalDate bankObserved(LocalDate date) {
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return date.plusDays(1);
        }
        return date;
    }

    private static void putIfWeekday(Map<LocalDate, String> days, LocalDate date, String name) {
        if (date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY) {
            days.put(date, name);
        }
    }

    private static LocalDate nthWeekday(int year, Month month, DayOfWeek day, int n) {
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, day));
    }

    private static LocalDate lastWeekday(int year, Month month, DayOfWeek day) {
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.lastInMonth(day));
    }

}
