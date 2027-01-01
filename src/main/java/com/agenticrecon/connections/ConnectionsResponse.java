package com.agenticrecon.connections;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * What a company is connected to. The Slack address itself is never in here.
 *
 * @param aiOnServer     the server has an AI model set up
 * @param aiAllowed      the company lets the AI read its breaks
 * @param slackAvailable the server can store a Slack address safely
 * @param slackProblem   why the last message didn't arrive, or null
 * @param server         for the platform admin only, otherwise null
 */
public record ConnectionsResponse(
        boolean aiOnServer,
        boolean aiAllowed,
        boolean slackAvailable,
        boolean slackConnected,
        @Schema(nullable = true) LocalDateTime slackSetAt,
        @Schema(nullable = true) String slackSetBy,
        @Schema(nullable = true) String slackProblem,
        ServerSetup server
) {

    /** Names of the settings the server is missing, never their values. An empty list: it's set up. */
    public record ServerSetup(
            List<String> missingForAi,
            List<String> missingForEmail,
            List<String> missingForSlack
    ) {
    }

}
