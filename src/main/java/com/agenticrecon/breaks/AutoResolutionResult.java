package com.agenticrecon.breaks;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AutoResolutionResult {

    private String runId;
    private int candidates;
    private int autoResolved;
    private boolean enabled;

}
