package com.agenticrecon.breaks;

/**
 * @param candidates   ROUNDING breaks still DETECTED when resolution ran
 * @param autoResolved those found within the current rounding tolerance and resolved
 */
public record AutoResolutionResult(String runId, int candidates, int autoResolved) {
}
