package com.agenticrecon.breaks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BreakRepository extends JpaRepository<Break, Long>, JpaSpecificationExecutor<Break> {

    Optional<Break> findByCompanyIdAndBreakId(Long companyId, String breakId);

    List<Break> findByCompanyIdAndRunIdAndCategoryAndStatus(Long companyId, String runId,
                                                         BreakCategory category, BreakStatus status);

    List<Break> findByCompanyIdAndRunIdAndStatus(Long companyId, String runId, BreakStatus status);

    List<Break> findByCompanyIdAndTradeDateAndStatusInAndRunIdNot(Long companyId,
                                                                  LocalDate tradeDate,
                                                                  Collection<BreakStatus> statuses,
                                                                  String runId);

    @Query("SELECT new com.agenticrecon.breaks.CategoryCount(b.category, COUNT(b)) FROM Break b "
            + "WHERE b.companyId = :companyId AND b.tradeDate = :tradeDate AND b.status IN :statuses "
            + "GROUP BY b.category")
    List<CategoryCount> countByCategory(@Param("companyId") Long companyId,
                                        @Param("tradeDate") LocalDate tradeDate,
                                        @Param("statuses") Collection<BreakStatus> statuses);

    /** Across every company: for the monitoring gauges. */
    @Query("SELECT new com.agenticrecon.breaks.CompanyCategoryCount(b.companyId, b.category, COUNT(b)) "
            + "FROM Break b WHERE b.status IN :statuses GROUP BY b.companyId, b.category")
    List<CompanyCategoryCount> countByCompanyAndCategory(@Param("statuses") Collection<BreakStatus> statuses);

    /** Across every company: breaks in these statuses from before a trade date, oldest first. */
    List<Break> findByStatusInAndTradeDateBeforeOrderByCompanyIdAscTradeDateAscIdAsc(
            Collection<BreakStatus> statuses, LocalDate tradeDate);

    /** Remembers that these breaks were reported as ageing. Not a change to the break itself, so no new version. */
    @Transactional
    @Modifying
    @Query("UPDATE Break b SET b.ageingReportedAt = :at WHERE b.id IN :ids")
    void markAgeingReported(@Param("ids") Collection<Long> ids, @Param("at") LocalDateTime at);

    /** Across every company: breaks of these kinds that the operations check has not reported yet. */
    List<Break> findByStatusInAndCategoryInAndSeriousReportedAtIsNullOrderByIdAsc(
            Collection<BreakStatus> statuses, Collection<BreakCategory> categories);

    /** Remembers that these serious breaks were reported. Like {@link #markAgeingReported}, no new version. */
    @Transactional
    @Modifying
    @Query("UPDATE Break b SET b.seriousReportedAt = :at WHERE b.id IN :ids")
    void markSeriousReported(@Param("ids") Collection<Long> ids, @Param("at") LocalDateTime at);

    long countByCompanyIdAndStatusIn(Long companyId, Collection<BreakStatus> statuses);

    /** A trade date's breaks in the given statuses, oldest first. */
    List<Break> findByCompanyIdAndTradeDateAndStatusInOrderByIdAsc(Long companyId, LocalDate tradeDate,
                                                                   Collection<BreakStatus> statuses);

    /** The symbol's breaks in these statuses on trade dates from {@code from} to {@code to} inclusive. */
    List<Break> findByCompanyIdAndSymbolAndStatusInAndTradeDateBetweenOrderByIdAsc(
            Long companyId, String symbol, Collection<BreakStatus> statuses, LocalDate from, LocalDate to);

    /** The symbol's latest breaks before a trade date, newest first: is this a pattern? */
    List<Break> findTop10ByCompanyIdAndSymbolAndTradeDateBeforeOrderByTradeDateDescIdDesc(
            Long companyId, String symbol, LocalDate tradeDate);

}
