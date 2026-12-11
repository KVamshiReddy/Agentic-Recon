package com.agenticrecon.breaks;

import com.agenticrecon.constants.Constants;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BreakRepository extends JpaRepository<Break, Long> {

    List<Break> findByRunId(String runId);

    List<Break> findBySymbol(String symbol);

    List<Break> findByStatus(Constants.BreakStatus status);

    List<Break> findByCategory(Constants.BreakCategory category);

    Optional<Break> findByBreakId(String breakId);

    List<Break> findByStatusIn(List<Constants.BreakStatus> statuses);

    List<Break> findByRunIdAndCategoryAndStatus(
            String runId,
            Constants.BreakCategory category,
            Constants.BreakStatus status
    );

    long countByRunIdAndCategory(String runId, Constants.BreakCategory category);

    long countByRunIdAndStatus(String runId, Constants.BreakStatus status);

}
