package com.agenticrecon.breaks;

/** How many breaks one company has in one category. */
public record CompanyCategoryCount(Long companyId, BreakCategory category, long count) {
}
