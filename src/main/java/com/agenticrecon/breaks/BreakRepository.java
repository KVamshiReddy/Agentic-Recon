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

    Optional<Break> findByBreakId(String breakId);

    List<Break> findByRunIdAndCategoryAndStatus(String runId, BreakCategory category, BreakStatus status);

    List<Break> findByTradeDateAndStatusInAndRunIdNot(LocalDate tradeDate,
                                                      Collection<BreakStatus> statuses,
                                                      String runId);

    @Query("SELECT new com.agenticrecon.breaks.CategoryCount(b.category, COUNT(b)) FROM Break b "
            + "WHERE b.tradeDate = :tradeDate AND b.status IN :statuses GROUP BY b.category")
    List<CategoryCount> countByCategory(@Param("tradeDate") LocalDate tradeDate,
                                        @Param("statuses") Collection<BreakStatus> statuses);

    long countByStatusIn(Collection<BreakStatus> statuses);

}
