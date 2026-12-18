package com.agenticrecon.common;

import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.config.ReconciliationProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trading days and T+1 settlement, from the US holiday rules in
 * {@link UsMarketHolidays} plus any one-off closures configured in
 * application.yml.
 *
 * Two calendars, because they differ:
 * <ul>
 *   <li>a <b>trading day</b> is a weekday the exchange is open. Only trading
 *       days can be trade dates;</li>
 *   <li>a <b>settlement day</b> is a weekday banks and DTC settle. A trade
 *       settles on the first settlement day after its trade date.</li>
 * </ul>
 *
 * So a Friday trade settles on Monday, or on Tuesday when Monday is a holiday.
 * On Columbus Day the exchange trades but nothing settles: Friday's trades
 * settle on Tuesday, and so do Monday's.
 */
@Component
public class TradingCalendar {

    private final Clock clock;
    private final Set<LocalDate> extraMarketClosures;
    private final Set<LocalDate> extraSettlementClosures;

    /** Holidays by year, worked out once per year when first needed. */
    private final Map<Integer, Map<LocalDate, String>> exchangeHolidays = new ConcurrentHashMap<>();
    private final Map<Integer, Map<LocalDate, String>> settlementHolidays = new ConcurrentHashMap<>();

    public TradingCalendar(Clock clock, ReconciliationProperties properties) {
        this.clock = clock;
        this.extraMarketClosures = Set.copyOf(properties.extraMarketClosures());
        this.extraSettlementClosures = Set.copyOf(properties.extraSettlementClosures());
    }

    /** A weekday the exchange is open. */
    public boolean isTradingDay(LocalDate date) {
        return !isWeekend(date) && marketHolidayName(date).isEmpty();
    }

    /** A weekday on which trades settle. */
    public boolean isSettlementDay(LocalDate date) {
        return !isWeekend(date) && settlementHolidayName(date).isEmpty();
    }

    /** Why the exchange is closed on this weekday, if it is. */
    public Optional<String> marketHolidayName(LocalDate date) {
        String name = holidaysOf(exchangeHolidays, date.getYear(), true).get(date);
        if (name != null) {
            return Optional.of(name);
        }
        if (extraMarketClosures.contains(date)) {
            return Optional.of("market closure");
        }
        return Optional.empty();
    }

    /** Why nothing settles on this weekday, if so. */
    public Optional<String> settlementHolidayName(LocalDate date) {
        String name = holidaysOf(settlementHolidays, date.getYear(), false).get(date);
        if (name != null) {
            return Optional.of(name);
        }
        if (extraSettlementClosures.contains(date)) {
            return Optional.of("settlement closure");
        }
        return Optional.empty();
    }

    public LocalDate nextTradingDay(LocalDate date) {
        LocalDate candidate = date.plusDays(1);
        while (!isTradingDay(candidate)) {
            candidate = candidate.plusDays(1);
        }
        return candidate;
    }

    public LocalDate previousTradingDay(LocalDate date) {
        LocalDate candidate = date.minusDays(1);
        while (!isTradingDay(candidate)) {
            candidate = candidate.minusDays(1);
        }
        return candidate;
    }

    /** T+1: the first settlement day after {@code tradeDate}, which must be a trading day. */
    public LocalDate settlementDateFor(LocalDate tradeDate) {
        requireTradingDay(tradeDate);
        LocalDate candidate = tradeDate.plusDays(1);
        while (!isSettlementDay(candidate)) {
            candidate = candidate.plusDays(1);
        }
        return candidate;
    }

    /** Today if it is a trading day, otherwise the most recent trading day. */
    public LocalDate currentTradeDate() {
        LocalDate today = LocalDate.now(clock);
        return isTradingDay(today) ? today : previousTradingDay(today);
    }

    /**
     * The trade date an API call should use: the one requested, which must be a
     * trading day, or {@link #currentTradeDate()} when none was given.
     */
    public LocalDate resolveTradeDate(LocalDate requested) {
        if (requested == null) {
            return currentTradeDate();
        }
        requireTradingDay(requested);
        return requested;
    }

    public void requireTradingDay(LocalDate date) {
        if (isWeekend(date)) {
            throw new BadRequestException(date + " is not a trading day (weekend)");
        }
        Optional<String> holiday = marketHolidayName(date);
        if (holiday.isPresent()) {
            throw new BadRequestException(date + " is not a trading day (" + holiday.get() + ")");
        }
    }

    /** Weekdays the exchange is closed, from {@code from} to {@code to} inclusive, in order. */
    public List<LocalDate> marketHolidays(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (!isWeekend(d) && marketHolidayName(d).isPresent()) {
                days.add(d);
            }
        }
        return days;
    }

    /** Weekdays nothing settles, from {@code from} to {@code to} inclusive, in order. */
    public List<LocalDate> settlementHolidays(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (!isWeekend(d) && settlementHolidayName(d).isPresent()) {
                days.add(d);
            }
        }
        return days;
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private Map<LocalDate, String> holidaysOf(Map<Integer, Map<LocalDate, String>> cache, int year,
                                              boolean exchange) {
        Map<LocalDate, String> days = cache.get(year);
        if (days == null) {
            if (exchange) {
                days = UsMarketHolidays.exchangeHolidays(year);
            } else {
                days = UsMarketHolidays.settlementHolidays(year);
            }
            cache.put(year, days);
        }
        return days;
    }

    private static boolean isWeekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

}
