package com.agenticrecon.overview;

import java.time.LocalDate;
import java.util.List;

/**
 * @param currentTradeDate today in the market zone, or the last business day
 * @param holidays         configured non-weekend closures, sorted
 */
public record CalendarResponse(LocalDate currentTradeDate, String zone, List<LocalDate> holidays) {
}
