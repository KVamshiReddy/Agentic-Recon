package com.agenticrecon.breaks;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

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

}
