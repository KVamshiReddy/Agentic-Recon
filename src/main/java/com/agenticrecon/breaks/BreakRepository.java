package com.agenticrecon.breaks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BreakRepository extends JpaRepository<Break, Long>, JpaSpecificationExecutor<Break> {

    Optional<Break> findByCompanyIdAndBreakId(Long companyId, String breakId);

    List<Break> findByCompanyIdAndRunIdAndCategoryAndStatus(Long companyId, String runId,
                                                         BreakCategory category, BreakStatus status);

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

    long countByCompanyIdAndStatusIn(Long companyId, Collection<BreakStatus> statuses);

    /** A trade date's breaks in the given statuses, oldest first. */
    List<Break> findByCompanyIdAndTradeDateAndStatusInOrderByIdAsc(Long companyId, LocalDate tradeDate,
                                                                   Collection<BreakStatus> statuses);

    /** The symbol's latest breaks before a trade date, newest first: is this a pattern? */
    List<Break> findTop10ByCompanyIdAndSymbolAndTradeDateBeforeOrderByTradeDateDescIdDesc(
            Long companyId, String symbol, LocalDate tradeDate);

}
