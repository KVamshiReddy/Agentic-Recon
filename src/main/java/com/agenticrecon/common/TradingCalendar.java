package com.agenticrecon.common;

import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.config.ReconciliationProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Business-day arithmetic for T+1 settlement.
 *
 * A trade executed on business day T settles on the next business day. Weekends
 * and the configured holidays are skipped, so a Friday trade settles on Monday,
 * or on Tuesday if Monday is a holiday.
 */
@Component
public class TradingCalendar {

    private final Clock clock;
    private final Set<LocalDate> holidays;

    public TradingCalendar(Clock clock, ReconciliationProperties properties) {
        this.clock = clock;
        this.holidays = Set.copyOf(properties.holidays());
    }

    public boolean isBusinessDay(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day != DayOfWeek.SATURDAY
                && day != DayOfWeek.SUNDAY
                && !holidays.contains(date);
    }

    public LocalDate nextBusinessDay(LocalDate date) {
        LocalDate candidate = date.plusDays(1);
        while (!isBusinessDay(candidate)) {
            candidate = candidate.plusDays(1);
        }
        return candidate;
    }

    public LocalDate previousBusinessDay(LocalDate date) {
        LocalDate candidate = date.minusDays(1);
        while (!isBusinessDay(candidate)) {
            candidate = candidate.minusDays(1);
        }
        return candidate;
    }

    /** T+1: the date on which trades from {@code tradeDate} settle. */
    public LocalDate settlementDateFor(LocalDate tradeDate) {
        requireBusinessDay(tradeDate);
        return nextBusinessDay(tradeDate);
    }

    /** Today if it is a business day, otherwise the most recent business day. */
    public LocalDate currentTradeDate() {
        LocalDate today = LocalDate.now(clock);
        return isBusinessDay(today) ? today : previousBusinessDay(today);
    }

    /**
     * The trade date an API call should use: the one requested, which must be a
     * business day, or {@link #currentTradeDate()} when none was given.
     */
    public LocalDate resolveTradeDate(LocalDate requested) {
        if (requested == null) {
            return currentTradeDate();
        }
        requireBusinessDay(requested);
        return requested;
    }

    public void requireBusinessDay(LocalDate date) {
        if (!isBusinessDay(date)) {
            throw new BadRequestException(
                    date + " is not a business day (weekend or configured holiday)");
        }
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

}
