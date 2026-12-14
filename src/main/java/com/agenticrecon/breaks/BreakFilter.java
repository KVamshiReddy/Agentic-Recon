package com.agenticrecon.breaks;

import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Optional search criteria for breaks; null or empty fields are ignored.
 *
 * @param statuses match any of these; {@code open=true} on the API expands to {@link BreakStatus#OPEN}
 */
public record BreakFilter(
        Set<BreakStatus> statuses,
        BreakCategory category,
        String symbol,
        String runId,
        LocalDate tradeDate
) {

    public Specification<Break> toSpecification() {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (symbol != null && !symbol.isBlank()) {
                predicates.add(cb.equal(root.get("symbol"), symbol));
            }
            if (runId != null && !runId.isBlank()) {
                predicates.add(cb.equal(root.get("runId"), runId));
            }
            if (tradeDate != null) {
                predicates.add(cb.equal(root.get("tradeDate"), tradeDate));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

}
